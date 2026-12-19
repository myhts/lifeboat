# One owner per kind of state

Status: accepted (2026-12-19)

Each kind of state has one writer: `Airline` is read-only; `DisruptionFacts` is written only by the Investigator;
the `SeatBook` (plans, held seats, owed, messages) only by the Seat desk; the replay cursor and clock only by the
Replay; the event log is append-only by the Conductor. Everything is in memory on one thread, so this costs only
discipline. The gain: every rule has one place and every question of "who changed this?" has one answer.

Rejected: one mutable world object any part can write (invariants live only in people's heads); event-sourced state
(machinery the project does not need, since the replay is already the log).
