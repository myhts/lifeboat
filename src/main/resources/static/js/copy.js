// Left column, under the heading: the copy of the flights and passengers that Lifeboat works from.
let takenAt = '';

function note() {
  return document.getElementById('copy-note');
}

export function setCopyTime(isoDateTime) {
  takenAt = isoDateTime ? isoDateTime.slice(11, 16) : '';
}

export function copyTime() {
  return takenAt;
}

export function showCopyHealthy() {
  const el = note();
  el.className = 'copy-note';
  el.textContent = takenAt
    ? 'Own copy of today\'s flights and passengers · refreshed ' + takenAt
    : 'Own copy of today\'s flights and passengers';
}

export function showCopyTakeover() {
  const el = note();
  el.className = 'copy-note takeover';
  el.textContent = 'Booking system not answering · working from the copy taken at ' + takenAt;
}
