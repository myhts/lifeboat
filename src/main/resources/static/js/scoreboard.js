// Right column: the scoreboard. Slice 3 shows a placeholder; slice 4 draws the two dot grids here.
export function initScoreboard() {
  const placeholder = document.getElementById('scoreboard-placeholder');
  if (placeholder) placeholder.textContent = 'Two grids of 9,000 dots arrive in slice 4.';
}
