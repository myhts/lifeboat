# Lifeboat architecture

One process. A Conductor runs each step in a fixed order, two of the steps are AI agents, plain code owns every
number, and every step is written to one event log that the page reads.

![The parts of Lifeboat and the order they run in](img/architecture.svg)

## The parts

| Part | Kind | Job in plain words | Why it is there |
|---|---|---|---|
| Replay | Plain code | Plays the disruption's updates in order, squeezing hours into about 90 seconds | Stands in for the real world; owns the one clock |
| Conductor | Plain code | Runs each step on one thread, in a fixed order, and appends each one to the log | One place where order lives; nothing runs in the background |
| Alarm | Plain code | A circuit breaker on the fake booking system | Wakes the Investigator when the airline's systems fail |
| Investigator | **AI agent** | Reads an update, probes what it needs, and ends with the five facts | Notices are free text, and every cause is different |
| Seat desk | Plain code | Ranks passengers from records, holds one seat each, works out what each is owed | Seats and money must never depend on a model |
| Messages | Plain code | Tells each passenger to come, wait at home, or that the flight is cancelled | A new message only when the plan or a visible fact changes |
| Caseworker | **AI agent** | Reads a passenger's reply in their own words and picks one action | "My shift finishes at half six" fits no form |
| Guard | Plain code | Fixed list of actions, 10-second limit, caps, plain rules when the model fails | Keeps both agents inside limits a judge can see |
| Simulator | Plain code | Plays the same day with Lifeboat and without, and counts both | Gives the scoreboard its numbers |
| Event log | Plain code | What happened in this run, in order, with scenario time | Feeds the page and the scoreboard |
| Page | Plain HTML, CSS, JS | Agents at work, one passenger's phone, the scoreboard, kept live by a stream | What a judge sees |

**The five facts:** which flights cannot go; how long it will probably last and how sure that is; whether other
airlines are hit too; whether the airline's own systems are working; and whether the airline is at fault, which
decides what passengers are owed.

## The two paths

**An update arrives.** The Replay hands it to the Conductor. The Conductor writes it in the log, asks the Alarm
whether the booking system is answering, and after the second failure takes over. The Investigator works out the five
facts. The Seat desk ranks the passengers on the grounded flights and holds the seats there are. Messages tells each
one what to do. The Simulator updates both sides of the scoreboard.

**A passenger replies.** The reply joins the same queue. The Caseworker reads it with that passenger's records and
plan, and picks one action. The Seat desk applies it, or refuses it. If the outcome differs from what the model
asked for, plain code writes the sentence the passenger sees.

## Who may change what

| State | Written only by | Read by |
|---|---|---|
| `Airline` (60 flights, 9,000 passengers) | Nobody; read-only from the seed | Everyone |
| `DisruptionFacts` (the five facts) | Investigator | Seat desk, Simulator, page |
| `SeatBook` (plans and held seats) | Seat desk | Caseworker, Simulator, page |
| `ReplayClock` | Replay | Everyone that asks the time |
| Event log | Conductor, append-only within a run | Page, scoreboard |

## The model

Called in two places only. Each answer is a proposal that plain code checks.

| Agent | Sees | Returns | When it fails (10 s, error, off-list answer) |
|---|---|---|---|
| Investigator | The update, the facts so far, probe results | The five facts, as checked JSON | Plain rules fill the facts |
| Caseworker | The reply, the passenger's records and plan, the seats on offer | One action from the fixed list and one short sentence | The plan stays as it is and the reply is flagged for a person |

The scenario clock pauses while a model call runs; the 10-second limit is wall time. Recorded mode plays saved
answers with no model calls, so the page always works.

## The scoreboard

One Simulator, two policies, the same airline, updates, facts and clock. *With Lifeboat* reads the Seat desk's plans
for this run. *Without* applies the baseline: a public notice three hours after the start, and rebooking when the
systems return. One rule decides when a passenger leaves home, and both sides use it. The numbers and their
assumptions are in [results.md](results.md).

## Designed, not built

| Piece | What it would add |
|---|---|
| Strategist (a third agent) | Tries a few plans in the Simulator for a short, medium and long disruption and puts one forward |
| Duty manager approvals | A cancellation or restart order waits for a person's click |
| Second replay | A day when every airline stops, with three ready restart plans |

The decisions that describe them (ADR 0001, 0009, 0010) are kept as written.

## Swapping in a real airline

| Now | Would become | Clean? |
|---|---|---|
| `Airline` from a fixed seed, loaded at the start | A copy of today's flights, passengers and phone numbers, refreshed every few minutes from the airline's passenger lists while its systems are healthy, and frozen when the alarm opens | Dirtiest: the copy is only as fresh as the last refresh, and it holds personal data |
| Fake booking system and breaker | Real booking API health (`BookingSystem`) | Clean |
| Replay file | Real incident updates | Mostly: time becomes the wall clock |
| Invented seats on other airlines | Real interline availability | The interface is clean; the data is invented |
| Phone view | SMS, WhatsApp or push | Clean |
| Saved answers | The live Fireworks model (`ModelClient`) | Clean: already `LIFEBOAT_MODE` |
| Sample rules file | Real compensation rules | Clean |
| `ReplayClock` | The system clock | Clean: no code calls `now()` directly |

Decisions: [adr/](adr/).
