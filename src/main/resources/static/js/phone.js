// Middle column: the demo passenger's phone, chat bubbles on both sides.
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

function addBubble(role, text, iso, flagged) {
  const key = role + '|' + (iso || '') + '|' + text;
  if (bubbleKeys.has(key)) return;
  bubbleKeys.add(key);
  const chat = document.getElementById('phone-chat');
  const empty = document.getElementById('phone-empty');
  if (empty) empty.remove();
  const bubble = document.createElement('div');
  bubble.className = 'bubble ' + role;
  const textEl = document.createElement('div');
  textEl.className = 'bubble-text';
  textEl.textContent = text;
  bubble.appendChild(textEl);
  const metaBits = [];
  if (iso) metaBits.push(time(iso));
  if (flagged) metaBits.push('flagged for the duty manager');
  if (metaBits.length) {
    const meta = document.createElement('div');
    meta.className = 'bubble-meta';
    meta.textContent = metaBits.join(' · ');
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

export function addAirlineMessage(passengerId, text, iso) {
  if (!demo || passengerId !== demo.id) return;
  addBubble('airline', text, iso, false);
}

export function addCaseworkerMessage(passengerId, text, iso, flagged) {
  if (!demo || (passengerId && passengerId !== demo.id)) return;
  addBubble('caseworker', text, iso, flagged);
}

export function addPassengerMessage(passengerId, text, iso) {
  if (!demo || (passengerId && passengerId !== demo.id)) return;
  addBubble('passenger', text, iso, false);
}

export function applySnapshotChat(entries) {
  if (!entries) return;
  for (const entry of entries) {
    const id = demo ? demo.id : null;
    if (entry.role === 'passenger') addPassengerMessage(id, entry.text, entry.at);
    else if (entry.role === 'caseworker') addCaseworkerMessage(id, entry.text, entry.at, entry.flagged);
    else addAirlineMessage(id, entry.text, entry.at);
  }
}

export function initPhone() {
  fetch('/api/demo')
    .then(response => response.ok ? response.json() : null)
    .then(data => {
      if (!data) return;
      setDemo(data);
      if (data.message) addAirlineMessage(data.id, data.message, data.messageAt);
    });
}
