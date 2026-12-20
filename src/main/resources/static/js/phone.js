// Middle column: the demo passenger's phone, one chat bubble per message.
let demo = null;
const bubbleKeys = new Set();

function time(isoDateTime) {
  return isoDateTime ? isoDateTime.slice(11, 16) : '';
}

function renderPhoneHeader() {
  if (!demo) return;
  const nameEl = document.getElementById('phone-name');
  nameEl.className = '';
  nameEl.textContent = demo.name + ' · ' + demo.id + ' · flight ' + demo.flightNumber;
}

function addBubble(text, stamp, key) {
  if (key) {
    if (bubbleKeys.has(key)) return;
    bubbleKeys.add(key);
  }
  const chat = document.getElementById('phone-chat');
  const empty = document.getElementById('phone-empty');
  if (empty) empty.remove();
  const bubble = document.createElement('div');
  bubble.className = 'bubble';
  const textEl = document.createElement('div');
  textEl.className = 'bubble-text';
  textEl.textContent = text;
  bubble.appendChild(textEl);
  if (stamp) {
    const meta = document.createElement('div');
    meta.className = 'bubble-meta';
    meta.textContent = stamp;
    bubble.appendChild(meta);
  }
  chat.appendChild(bubble);
  chat.scrollTop = chat.scrollHeight;
}

export function resetPhone() {
  demo = null;
  bubbleKeys.clear();
  const chat = document.getElementById('phone-chat');
  chat.replaceChildren();
  const empty = document.createElement('p');
  empty.id = 'phone-empty';
  empty.className = 'muted';
  empty.textContent = 'No message yet.';
  chat.appendChild(empty);
  const nameEl = document.getElementById('phone-name');
  nameEl.className = 'muted';
  nameEl.textContent = 'Waiting for the replay to choose the passenger.';
}

export function setDemo(data) {
  if (!data) return;
  demo = data;
  renderPhoneHeader();
}

export function addMessage(passengerId, text, stamp) {
  if (!demo || passengerId !== demo.id) return;
  addBubble(text, stamp, passengerId + '|' + stamp + '|' + text);
}

export function initPhone() {
  fetch('/api/demo')
    .then(response => response.ok ? response.json() : null)
    .then(data => {
      if (!data) return;
      setDemo(data);
      if (data.message) {
        const stamp = time(data.messageAt);
        addBubble(data.message, stamp, data.id + '|' + stamp + '|' + data.message);
      }
    });
}
