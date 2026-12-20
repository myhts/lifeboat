// Flights table below the main screen: Lifeboat's copy of today's flights, with what the replay did to each.
const rows = [];
let grounded = new Set();
let clock = '';
let summary = '';

function time(isoDateTime) {
  return isoDateTime ? isoDateTime.slice(11, 16) : '';
}

function cell(row, text, className) {
  const td = row.insertCell();
  td.textContent = text;
  if (className) td.className = className;
  return td;
}

function statusOf(flight) {
  if (grounded.has(flight.number)) return 'Cancelled';
  if (clock && flight.departure.slice(0, 16) <= clock) return 'Departed';
  return 'Scheduled';
}

function showStatus() {
  for (const { flight, row, status } of rows) {
    const text = statusOf(flight);
    status.textContent = text;
    row.className = text.toLowerCase();
  }
}

// Cancelled flights go to the top; the rest keep their order by departure.
function showOrder() {
  const body = document.getElementById('flights');
  const first = rows.filter(r => grounded.has(r.flight.number));
  const rest = rows.filter(r => !grounded.has(r.flight.number));
  for (const r of first.concat(rest)) body.appendChild(r.row);
  const affected = first.reduce((sum, r) => sum + r.flight.booked, 0);
  document.getElementById('summary').textContent = summary + (first.length
    ? ' ' + first.length + ' cancelled today, ' + affected.toLocaleString('en') + ' passengers affected.'
    : '');
}

export function setGroundedFlights(numbers) {
  grounded = new Set(numbers || []);
  showOrder();
  showStatus();
}

export function setFlightsClock(isoDateTime) {
  clock = isoDateTime ? isoDateTime.slice(0, 16) : '';
  showStatus();
}

export function resetFlights() {
  clock = '';
  setGroundedFlights([]);
}

export function initFlights() {
  fetch('/api/flights')
    .then(response => {
      if (!response.ok) throw new Error('flights answered ' + response.status);
      return response.json();
    })
    .then(flights => {
      const body = document.getElementById('flights');
      let passengers = 0;
      for (const f of flights) {
        const row = body.insertRow();
        cell(row, f.number);
        cell(row, f.origin);
        cell(row, f.destination);
        cell(row, time(f.departure));
        cell(row, time(f.arrival));
        cell(row, f.booked, 'num');
        cell(row, f.seats, 'num');
        rows.push({ flight: f, row, status: cell(row, '', 'status') });
        passengers += f.booked;
      }
      summary = flights.length + ' flights, ' + passengers.toLocaleString('en') + ' passengers.';
      showOrder();
      showStatus();
    })
    .catch(error => {
      document.getElementById('summary').textContent = 'Could not load the flights: ' + error.message;
    });
}
