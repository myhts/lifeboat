// Right column: the scoreboard — two numbers first, assumptions line, then two grids of affected passengers.
let groups = [];
let groupsKey = '';
let withCodes = [];
let withoutCodes = [];
let withDots = [];
let withoutDots = [];

function emptySide() {
  return { travelledForNothing: null, toldMinutes: null, seatsFound: null, affectedTotal: 0 };
}

const EMPTY_NUMBERS = { with: emptySide(), without: emptySide() };

function dotClass(code) {
  return 'dot s' + code;
}

function setText(id, text) {
  const el = document.getElementById(id);
  if (el) el.textContent = text;
}

function formatCount(value) {
  return value === null || value === undefined ? '—' : String(value);
}

function formatTold(minutes) {
  if (minutes === null || minutes === undefined) return '—';
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  if (hours === 0) return rest + ' min';
  return rest === 0 ? hours + ' h' : hours + ' h ' + rest + ' m';
}

function setNumbers(numbers) {
  const n = numbers || EMPTY_NUMBERS;
  const withSide = n.with || emptySide();
  const withoutSide = n.without || emptySide();
  setText('travelled-with', formatCount(withSide.travelledForNothing));
  setText('travelled-without', formatCount(withoutSide.travelledForNothing));
  setText('told-with', formatTold(withSide.toldMinutes));
  setText('told-without', formatTold(withoutSide.toldMinutes));
  const known = withSide.seatsFound !== null && withSide.seatsFound !== undefined
    && withSide.affectedTotal > 0;
  setText('seats-line', known
    ? 'Seats found the same day: ' + withSide.seatsFound + ' of ' + withSide.affectedTotal +
      '. Lifeboat cannot make seats.'
    : 'Seats found the same day: —. Lifeboat cannot make seats.');
}

function keyOf(list) {
  return JSON.stringify(list || []);
}

function buildSide(containerId, groupList, codes) {
  const container = document.getElementById(containerId);
  container.replaceChildren();
  const dots = new Array(codes.length);
  for (const group of groupList) {
    const block = document.createElement('div');
    block.className = 'dot-group';
    const label = document.createElement('div');
    label.className = 'dot-flight';
    label.textContent = group.flightNumber;
    block.appendChild(label);
    const grid = document.createElement('div');
    grid.className = 'dot-grid';
    const fragment = document.createDocumentFragment();
    for (let i = group.start; i < group.start + group.count; i++) {
      const dot = document.createElement('span');
      const code = codes[i] === undefined ? 0 : codes[i];
      dot.className = dotClass(code);
      dots[i] = dot;
      fragment.appendChild(dot);
    }
    grid.appendChild(fragment);
    block.appendChild(grid);
    container.appendChild(block);
  }
  return dots;
}

function buildGrids(newGroups, withList, withoutList) {
  groups = newGroups || [];
  groupsKey = keyOf(groups);
  withCodes = withList.slice();
  withoutCodes = withoutList.slice();
  withDots = buildSide('grid-with', groups, withCodes);
  withoutDots = buildSide('grid-without', groups, withoutCodes);
}

function applyChanges(codes, dots, changes) {
  if (!changes) return;
  for (const [index, code] of changes) {
    if (index < codes.length && codes[index] !== code) {
      codes[index] = code;
      if (dots[index]) dots[index].className = dotClass(code);
    }
  }
}

// Beside the "With Lifeboat" label: how many have no seat and when they were first told what to do.
export function setOthersTold(told) {
  const el = document.getElementById('others-told');
  if (!told) {
    el.textContent = '';
    el.title = '';
    return;
  }
  el.textContent = ' · ' + told.count.toLocaleString('en') + ' without a seat, first told at ' +
    (told.firstAt || '').slice(11, 16);
  el.title = 'Latest message: ' + (told.text || '');
}

export function resetScoreboard() {
  buildGrids([], [], []);
  setNumbers(EMPTY_NUMBERS);
  setOthersTold(null);
}

export function applyScoreboardSnapshot(snapshot) {
  buildGrids(snapshot.stateGroups || [], snapshot.stateCodes || [], snapshot.baselineStateCodes || []);
  setNumbers(snapshot.scoreboard);
  setOthersTold(snapshot.othersTold);
}

export function applyStateChanges(data) {
  const newGroups = data.groups || [];
  if (keyOf(newGroups) !== groupsKey) {
    const total = newGroups.reduce((sum, group) => sum + group.count, 0);
    buildGrids(newGroups, new Array(total).fill(0), new Array(total).fill(0));
  }
  applyChanges(withCodes, withDots, data.with);
  applyChanges(withoutCodes, withoutDots, data.without);
  setNumbers(data.numbers);
}

export function initScoreboard() {
  setNumbers(EMPTY_NUMBERS);
}
