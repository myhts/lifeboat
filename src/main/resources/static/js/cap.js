// The daily live-call cap notice on the phone panel.
export function showCapNotice(dailyCap, kind) {
  const notice = document.getElementById('cap-notice');
  if (!notice) return;
  const calls = kind === 'replay' ? 'replay calls' : 'replies';
  notice.hidden = false;
  notice.textContent = 'Daily cap of ' + dailyCap + ' live ' + calls +
    ' reached: recorded answers or plain rules carry on.';
}
