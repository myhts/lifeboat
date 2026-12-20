// Top bar: the scenario clock, timeline marks and the cursor at the current scenario time.
const TIMELINE_SPAN_MS = 12 * 60 * 60 * 1000;
const clockEl = document.getElementById('clock');
const timelineMarksEl = document.getElementById('timeline-marks');
const timelineCursorEl = document.getElementById('timeline-cursor');
let timelineStart = null;
let timelineLatest = null;
let timelineMarks = [];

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

export function advanceClock(iso) {
  const ms = markTime(iso);
  if (ms === null) return;
  if (timelineStart === null) timelineStart = ms;
  if (timelineLatest === null || ms > timelineLatest) timelineLatest = ms;
  clockEl.textContent = iso.slice(11, 16);
  renderTimeline();
}

export function addTimelineMark(iso, label) {
  const el = document.createElement('div');
  el.className = 'timeline-mark';
  el.title = label;
  timelineMarksEl.appendChild(el);
  timelineMarks.push({ ms: markTime(iso), el });
  renderTimeline();
}

export function resetTimeline() {
  timelineStart = null;
  timelineLatest = null;
  timelineMarks = [];
  timelineMarksEl.replaceChildren();
  timelineCursorEl.style.left = '0%';
  clockEl.textContent = '--:--';
}
