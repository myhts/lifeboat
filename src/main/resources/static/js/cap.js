// The daily live-call cap notice on the phone panel.
export function showCapNotice(dailyCap) {
  const notice = document.getElementById('cap-notice');
  if (!notice) return;
  notice.hidden = false;
  notice.textContent = 'Daily cap of ' + dailyCap +
    ' live model calls reached: recorded answers or plain rules carry on.';
}
