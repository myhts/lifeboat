# One scenario clock; the clock pauses while a model call runs

Status: accepted (2026-12-19)

The Replay owns one `ReplayClock` and advances it at the speed factor. Every domain time read goes through it: a
message's "next update at", "after six hours" on the scoreboard, approval times. The scenario clock pauses while a
model call runs, and the 10 s model timeout is measured in wall time, so a slow model cannot swallow the replay.
Replies and clicks join the Conductor's one queue and are stamped with the scenario time at which they are processed.
Tests advance the clock by hand.

Rejected: one clock for everything including the timeout (10 s of wall time is most of a 90 s replay); scaling wall
time everywhere (time math scattered, tests sleep).
