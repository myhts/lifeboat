# The scoreboard is one Simulator with two policies and one leaving-home rule

Status: accepted (2026-12-19)

The same disruption is played in memory through one Simulator with two policies. *With Lifeboat* uses the decisions
recorded in the event log, not a recomputed ideal run, so the numbers match what the screens showed. *Without
Lifeboat* uses the baseline: the airline's public notice goes out three hours after the start, and rebooking starts
when systems return. One rule decides when a passenger leaves home, and both sides call it. The run uses the same
airline, updates, facts and clock, with no model calls.

Rejected: running the whole app twice in parallel (two clocks, two streams, twice the model calls); comparing with
real-world figures (the brief forbids it).
