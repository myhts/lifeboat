// Left column: each step and event as it happens.
export function resetOps() {
  const ops = document.getElementById('ops');
  ops.replaceChildren();
  const empty = document.createElement('p');
  empty.id = 'ops-empty';
  empty.className = 'muted';
  empty.textContent = 'Nothing yet.';
  ops.appendChild(empty);
}

export function addOps(stamp, title, detail, badge, className) {
  const ops = document.getElementById('ops');
  const empty = document.getElementById('ops-empty');
  if (empty) empty.remove();
  const line = document.createElement('div');
  line.className = 'op' + (className ? ' ' + className : '');
  const timeEl = document.createElement('span');
  timeEl.className = 'op-time';
  timeEl.textContent = stamp;
  line.appendChild(timeEl);
  const body = document.createElement('span');
  body.className = 'op-body';
  const titleEl = document.createElement('span');
  titleEl.className = 'op-title';
  titleEl.textContent = title;
  body.appendChild(titleEl);
  if (badge) {
    const badgeEl = document.createElement('span');
    badgeEl.className = 'badge';
    badgeEl.textContent = badge;
    body.appendChild(badgeEl);
  }
  if (detail) {
    const detailEl = document.createElement('span');
    detailEl.className = 'op-detail';
    detailEl.textContent = detail;
    body.appendChild(detailEl);
  }
  line.appendChild(body);
  ops.appendChild(line);
  ops.scrollTop = ops.scrollHeight;
}
