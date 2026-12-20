// Top bar (clock, timeline, Start replay, status), the SSE connection and event dispatch.
import { addOps } from './agents.js';
import { addMessage, initPhone, setDemo } from './phone.js';
import { initScoreboard } from './scoreboard.js';
import { initFlights } from './flights.js';

function time(isoDateTime) {
  return isoDateTime ? isoDateTime.slice(11, 16) : '';
}

const statusEl = document.getElementById('status');
const startButton = document.getElementById('start');
startButton.addEventListener('click', () => {
  startButton.disabled = true;
  fetch('/api/replay', { method: 'POST' })
    .then(response => {
      if (response.status === 409) {
        statusEl.textContent = 'This replay has already been played.';
      } else if (!response.ok) {
        statusEl.textContent = 'Could not start the replay: ' + response.status;
      } else {
        statusEl.textContent = 'Replay playing...';
      }
    })
    .catch(error => {
      statusEl.textContent = 'Could not start the replay: ' + error.message;
    });
});

// Scenario clock and timeline: marks for replay updates, a cursor at the current scenario time.
const TIMELINE_SPAN_MS = 12 * 60 * 60 * 1000;
const clockEl = document.getElementById('clock');
const timelineMarksEl = document.getElementById('timeline-marks');
const timelineCursorEl = document.getElementById('timeline-cursor');
let timelineStart = null;
let timelineLatest = null;
const timelineMarks = [];

function markTime(iso) {
  const ms = Date.parse(iso);
  return Number.isNaN(ms) ? null : ms;
}

function positionOf(ms) {
  if (timelineStart === null || ms === null) return 0;
  const span = Math.max(timelineLatest - timelineStart, TIMELINE_SPAN_MS);
  return Math.min(100, Math.max(0, ((ms - timelineStart) / span) * 100));
}

function renderTimeline() {
  for (const mark of timelineMarks) {
    mark.el.style.left = positionOf(mark.ms) + '%';
  }
  timelineCursorEl.style.left = positionOf(timelineLatest) + '%';
}

function advanceClock(iso) {
  const ms = markTime(iso);
  if (ms === null) return;
  if (timelineStart === null) timelineStart = ms;
  if (timelineLatest === null || ms > timelineLatest) timelineLatest = ms;
  clockEl.textContent = time(iso);
  renderTimeline();
}

function addTimelineMark(iso, label) {
  const el = document.createElement('div');
  el.className = 'timeline-mark';
  el.title = label;
  timelineMarksEl.appendChild(el);
  timelineMarks.push({ ms: markTime(iso), el });
  renderTimeline();
}

function handleEvent(event) {
  const data = event.data || {};
  const stamp = time(event.at);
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
      statusEl.textContent = 'Replay finished.';
      addOps(stamp, 'Replay finished', '', null);
      break;
  }
}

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
