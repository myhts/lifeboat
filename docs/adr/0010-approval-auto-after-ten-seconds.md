# An approval nobody clicks is given automatically after ten seconds

Status: accepted (2026-12-19)

A cancellation or restart order waits for the duty manager's click, but in a 90-second replay nobody can be relied on
to click. If no one clicks within ten seconds of wall time, the approval is given automatically and the screen says
the demo timer did it, so the log never shows an approval that looks like a person's.
