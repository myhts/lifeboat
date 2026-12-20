// The Start button in the top bar and on the phone: one shared run for all visitors.
const statusEl = document.getElementById('status');

function buttons() {
  return document.querySelectorAll('.start-button');
}

function disable(running) {
  for (const button of buttons()) button.disabled = running;
}

export function setRunning(running) {
  disable(running);
  statusEl.textContent = running ? 'Replay playing...' : 'Replay finished.';
}

function start() {
  fetch('/api/replay', { method: 'POST' })
    .then(response => {
      if (response.status === 409) {
        disable(true);
        statusEl.textContent = 'A replay is already running.';
      } else if (!response.ok) {
        statusEl.textContent = 'Could not start the replay: ' + response.status;
      } else {
        setRunning(true);
      }
    })
    .catch(error => {
      statusEl.textContent = 'Could not start the replay: ' + error.message;
    });
}

export function initStart() {
  for (const button of buttons()) button.addEventListener('click', start);
}
