// Right column: the scoreboard — two numbers first, assumptions line, then two grids of 9,000 dots.
let withCodes = [];
let withoutCodes = [];
let withDots = [];
let withoutDots = [];
let built = false;

const ZERO_NUMBERS = {
  with: { travelledForNothing: 0, noOutcomeAfterSixHours: 0 },
  without: { travelledForNothing: 0, noOutcomeAfterSixHours: 0 },
};

function dotClass(code) {
  return 'dot s' + code;
}

function buildGrid(id, codes) {
  const grid = document.getElementById(id);
  grid.replaceChildren();
  const dots = [];
  const fragment = document.createDocumentFragment();
  for (let i = 0; i < codes.length; i++) {
    const dot = document.createElement('span');
    dot.className = dotClass(codes[i]);
    fragment.appendChild(dot);
    dots.push(dot);
  }
  grid.appendChild(fragment);
  return dots;
}

function ensureBuilt(count) {
  if (built && withCodes.length === count) return;
  withCodes = new Array(count).fill(0);
  withoutCodes = new Array(count).fill(0);
  withDots = buildGrid('grid-with', withCodes);
  withoutDots = buildGrid('grid-without', withoutCodes);
  built = true;
}

function setNumbers(numbers) {
  const n = numbers || ZERO_NUMBERS;
  const withSide = n.with || ZERO_NUMBERS.with;
  const withoutSide = n.without || ZERO_NUMBERS.without;
  document.getElementById('travelled-with').textContent = withSide.travelledForNothing;
  document.getElementById('travelled-without').textContent = withoutSide.travelledForNothing;
  document.getElementById('no-outcome-with').textContent = withSide.noOutcomeAfterSixHours;
  document.getElementById('no-outcome-without').textContent = withoutSide.noOutcomeAfterSixHours;
}

function applyAll(codes, dots, list) {
  for (let i = 0; i < list.length; i++) {
    if (codes[i] !== list[i]) {
      codes[i] = list[i];
      dots[i].className = dotClass(list[i]);
    }
  }
}

function applyChanges(codes, dots, changes) {
  if (!changes) return;
  for (const [index, code] of changes) {
    if (index < codes.length && codes[index] !== code) {
      codes[index] = code;
      dots[index].className = dotClass(code);
    }
  }
}

export function resetScoreboard() {
  setNumbers(ZERO_NUMBERS);
  if (!built) return;
  withCodes.fill(0);
  withoutCodes.fill(0);
  for (const dot of withDots) dot.className = 'dot s0';
  for (const dot of withoutDots) dot.className = 'dot s0';
}

export function applyScoreboardSnapshot(snapshot) {
  const withList = snapshot.stateCodes || [];
  const withoutList = snapshot.baselineStateCodes || [];
  if (withList.length) {
    ensureBuilt(withList.length);
    applyAll(withCodes, withDots, withList);
  }
  if (withoutList.length) {
    ensureBuilt(withoutList.length);
    applyAll(withoutCodes, withoutDots, withoutList);
  }
  setNumbers(snapshot.scoreboard);
}

export function applyStateChanges(data) {
  if (!built) return;
  applyChanges(withCodes, withDots, data.with);
  applyChanges(withoutCodes, withoutDots, data.without);
  setNumbers(data.numbers);
}

export function initScoreboard() {
  setNumbers(ZERO_NUMBERS);
}
