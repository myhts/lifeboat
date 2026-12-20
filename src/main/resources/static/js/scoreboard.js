// Right column: the scoreboard. The two dot grids arrive with the all-passengers slice.
export function resetScoreboard() {
  const placeholder = document.getElementById('scoreboard-placeholder');
  if (placeholder) placeholder.textContent = 'The two grids of 9,000 dots will show here.';
}

export function initScoreboard() {
  resetScoreboard();
}
