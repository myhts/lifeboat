// The SSE connection and event dispatch to the panels.
import { addOps, resetOps } from './agents.js';
import { addMessage, initPhone, resetPhone, setDemo } from './phone.js';
import { initScoreboard, resetScoreboard } from './scoreboard.js';
import { initFlights } from './flights.js';
import { advanceClock, addTimelineMark, resetTimeline } from './timeline.js';
import { initStart, setRunning } from './start.js';

function time(isoDateTime) {
  return isoDateTime ? isoDateTime.slice(11, 16) : '';
}

function handleEvent(event) {
  const data = event.data || {};
  const stamp = time(event.at);
  if (event.type === 'run.started') {
    resetTimeline();
    resetOps();
    resetPhone();
    resetScoreboard();
    setRunning(true);
  }
  advanceClock(event.at);
  switch (event.type) {
    case 'replay.update':
      addTimelineMark(event.at, 'Update ' + data.id + ' at ' + stamp);
      addOps(stamp, 'Update ' + data.id, data.text, null, 'update');
      break;
    case 'alarm.opened':
      addOps(stamp, 'Alarm opened', 'booking system breaker is ' + data.breaker, null, 'alarm');
      break;
    case 'alarm.takeover':
      addOps(stamp, 'Lifeboat takes over', 'update ' + data.updateId, null, 'alarm');
      break;
    case 'investigator.step':
      addOps(stamp, 'Investigator step ' + data.number + ' · ' + data.tool, data.result,
        data.model || 'unknown', 'step');
      break;
    case 'facts.updated':
      addOps(stamp, 'Facts updated', 'grounded ' + (data.groundedFlights || []).join(', ') +
        '; expected ' + data.expectedLengthMinutes + ' min (' + data.lengthConfidence +
        '); other airlines hit: ' + data.otherAirlinesHit +
        '; own systems working: ' + data.ownSystemsWorking +
        '; airline at fault: ' + data.airlineAtFault);
      break;
    case 'demo.passenger':
      setDemo(data);
      addOps(stamp, 'Demo passenger', data.name + ' on ' + data.flightNumber);
      break;
    case 'seat.held':
      addOps(stamp, 'Seat held', data.seatId + ' on ' + data.carrier + ' ' +
        data.flightNumber + ' to ' + data.destination + ' at ' + time(data.departure));
      break;
    case 'message.issued':
      addOps(stamp, 'Message to ' + data.passengerId, data.text);
      addMessage(data.passengerId, data.text, stamp);
      break;
    case 'replay.finished':
      setRunning(false);
      addOps(stamp, 'Replay finished', '', null);
      break;
  }
}

initStart();
initPhone();
initScoreboard();
initFlights();

const stream = new EventSource('/api/events');
stream.addEventListener('domain', message => {
  try {
    handleEvent(JSON.parse(message.data));
  } catch (error) {
    console.error('bad event', error);
  }
});
