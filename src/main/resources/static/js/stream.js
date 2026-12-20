// The SSE connection and event dispatch to the panels.
import { addOps, resetOps } from './agents.js';
import { addAirlineMessage, addCaseworkerMessage, addPassengerMessage, applySnapshotChat,
  initPhone, resetPhone, setDemo } from './phone.js';
import { renderPlan, resetPlan } from './plan.js';
import { initReply } from './reply.js';
import { showCapNotice } from './cap.js';
import { applyScoreboardSnapshot, applyStateChanges, initScoreboard, resetScoreboard,
  setOthersTold } from './scoreboard.js';
import { copyTime, setCopyTime, showCopyHealthy, showCopyTakeover } from './copy.js';
import { initFlights, resetFlights, setFlightsClock, setGroundedFlights } from './flights.js';
import { advanceClock, addTimelineMark, resetTimeline } from './timeline.js';
import { initStart, setRunning } from './start.js';

function time(isoDateTime) {
  return isoDateTime ? isoDateTime.slice(11, 16) : '';
}

function factsDetail(data) {
  return 'grounded ' + (data.groundedFlights || []).join(', ') +
    '; expected ' + data.expectedLengthMinutes + ' min (' + data.lengthConfidence +
    '); other airlines hit: ' + data.otherAirlinesHit +
    '; own systems working: ' + data.ownSystemsWorking +
    '; airline at fault: ' + data.airlineAtFault;
}

function handleSnapshot(snapshot) {
  resetTimeline();
  resetOps();
  resetPhone();
  resetPlan();
  resetScoreboard();
  setCopyTime(snapshot.copyTakenAt);
  if (snapshot.facts) showCopyTakeover();
  else showCopyHealthy();
  if (snapshot.running) setRunning(true);
  else if (snapshot.demo || snapshot.facts) setRunning(false);
  resetFlights();
  if (snapshot.facts) setGroundedFlights(snapshot.facts.groundedFlights);
  if (snapshot.at) {
    advanceClock(snapshot.at);
    setFlightsClock(snapshot.at);
  }
  if (snapshot.capReached) showCapNotice(snapshot.dailyCap, snapshot.capKind);
  if (snapshot.facts) addOps(time(snapshot.at), 'Facts updated', factsDetail(snapshot.facts));
  if (snapshot.demo) setDemo(snapshot.demo);
  applySnapshotChat(snapshot.chat);
  renderPlan(snapshot.plan);
  applyScoreboardSnapshot(snapshot);
}

function handleEvent(event) {
  const data = event.data || {};
  const stamp = time(event.at);
  if (event.type === 'run.started') {
    resetTimeline();
    resetOps();
    resetPhone();
    resetPlan();
    resetScoreboard();
    showCopyHealthy();
    resetFlights();
    setRunning(true);
  }
  advanceClock(event.at);
  setFlightsClock(event.at);
  switch (event.type) {
    case 'replay.update':
      addTimelineMark(event.at, 'Update ' + data.id + ' at ' + stamp);
      addOps(stamp, 'Update ' + data.id, data.text, null, 'update');
      break;
    case 'alarm.opened':
      addOps(stamp, 'Alarm opened', 'booking system breaker is ' + data.breaker, null, 'alarm');
      break;
    case 'alarm.takeover':
      showCopyTakeover();
      addOps(stamp, 'Lifeboat takes over', 'The booking system is not answering. Working from its own copy of ' +
        'today\'s flights and passengers, taken at ' + copyTime() + '.', null, 'alarm');
      break;
    case 'investigator.step':
      addOps(stamp, 'Investigator step ' + data.number + ' · ' + data.tool, data.result,
        data.model || 'unknown', 'step');
      break;
    case 'facts.updated':
      setGroundedFlights(data.groundedFlights);
      addOps(stamp, 'Facts updated', factsDetail(data));
      break;
    case 'demo.passenger':
      setDemo(data);
      addOps(stamp, 'Demo passenger', data.name + ' on ' + data.flightNumber);
      break;
    case 'seat.held':
      addOps(stamp, 'Seat held', data.seatId + ' on ' + data.carrier + ' ' +
        data.flightNumber + ' to ' + data.destination + ' at ' + time(data.departure));
      break;
    case 'seat.released':
      addOps(stamp, 'Seat released', data.seatId + ' for ' + data.passengerId);
      break;
    case 'plan.updated':
      renderPlan(data);
      break;
    case 'message.issued':
      addOps(stamp, 'Message to ' + data.passengerId, data.text);
      addAirlineMessage(data.passengerId, data.text, event.at);
      break;
    case 'passenger.reply':
      addOps(stamp, 'Passenger reply', data.text, null, 'reply');
      addPassengerMessage(data.passengerId, data.text, event.at);
      break;
    case 'caseworker.step': {
      const detail = data.tool === 'fallback' && data.thought
        ? data.thought + ' — ' + data.result
        : data.result;
      addOps(stamp, 'Caseworker step ' + data.number + ' · ' + data.tool, detail,
        data.model || 'unknown', 'step');
      break;
    }
    case 'caseworker.action':
      addOps(stamp, 'Caseworker · ' + data.action, data.sentence, null, 'step');
      if (data.flagged) addOps(stamp, 'Flagged for the duty manager', data.sentence, null, 'flag');
      addCaseworkerMessage(data.passengerId, data.sentence, event.at, data.flagged);
      break;
    case 'cap.reached':
      showCapNotice(data.dailyCap, data.kind);
      addOps(stamp, 'Daily live-call cap reached',
        (data.kind === 'replay' ? 'replay calls' : 'replies') + ': recorded answers or plain rules carry on',
        null, 'alarm');
      break;
    case 'passenger.states':
      applyStateChanges(data);
      break;
    case 'others.told':
      setOthersTold(data);
      addOps(stamp, 'Message to ' + data.count.toLocaleString('en') + ' passengers without a seat', data.text);
      break;
    case 'passengers.told':
      addOps(stamp, 'All passengers told', data.told + ' of ' + data.total);
      break;
    case 'replay.finished':
      setRunning(false);
      addOps(stamp, 'Replay finished', '', null);
      break;
  }
}

initStart();
initPhone();
initReply();
initScoreboard();
initFlights();

const stream = new EventSource('/api/events');
stream.addEventListener('snapshot', message => {
  try {
    handleSnapshot(JSON.parse(message.data));
  } catch (error) {
    console.error('bad snapshot', error);
  }
});
stream.addEventListener('domain', message => {
  try {
    handleEvent(JSON.parse(message.data));
  } catch (error) {
    console.error('bad event', error);
  }
});
