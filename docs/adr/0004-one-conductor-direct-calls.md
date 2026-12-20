# One Conductor calls the parts directly; events are the record

Status: accepted (2026-12-19)

One Conductor runs each step on one thread: it calls the part for that step, then appends a domain event to the log.
Screens and the scoreboard read the log. There is no event bus and no background reaction. The order is fixed and
visible, and the replay is exact. The cost: a new reaction is a new line in the Conductor.

The log is append-only within a run. Play starts a fresh run: the Conductor starts a new log, whose first event is
`run.started` (the page resets its panels when it sees it).

Rejected: Spring's in-process events as transport (ordering and "when is a step finished" become implicit, and async
delivery breaks the replay clock); a broker such as Kafka (ruled out by the brief).
