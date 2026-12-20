// Flights table below the main screen.
function time(isoDateTime) {
  return isoDateTime ? isoDateTime.slice(11, 16) : '';
}

function cell(row, text, className) {
  const td = row.insertCell();
  td.textContent = text;
  if (className) td.className = className;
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
        passengers += f.booked;
      }
      document.getElementById('summary').textContent =
        flights.length + ' flights, ' + passengers.toLocaleString('en') + ' passengers.';
    })
    .catch(error => {
      document.getElementById('summary').textContent = 'Could not load the flights: ' + error.message;
    });
}
