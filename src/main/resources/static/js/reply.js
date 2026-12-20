// Middle column: the reply box, the three preset replies and the reply status line.
function input() {
  return document.getElementById('reply-input');
}

function status() {
  return document.getElementById('reply-status');
}

function send(text) {
  const message = (text || '').trim();
  if (!message) {
    status().textContent = 'Type a reply first.';
    return;
  }
  fetch('/api/reply', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ text: message }),
  }).then(response => {
    if (response.status === 409) {
      status().textContent = 'Start the replay first; the passenger is not chosen yet.';
      return;
    }
    if (response.status === 400) {
      status().textContent = 'Type a reply first.';
      return;
    }
    if (!response.ok) {
      status().textContent = 'Could not send the reply: ' + response.status;
      return;
    }
    if (input().value.trim() === message) input().value = '';
    status().textContent = '';
  }).catch(error => {
    status().textContent = 'Could not send the reply: ' + error.message;
  });
}

export function initReply() {
  document.getElementById('reply-form').addEventListener('submit', event => {
    event.preventDefault();
    send(input().value);
  });
  for (const button of document.querySelectorAll('.preset')) {
    button.addEventListener('click', () => send(button.dataset.text));
  }
}
