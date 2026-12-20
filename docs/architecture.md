# Lifeboat architecture

One process. A Conductor calls three agents in a fixed order; plain code owns every number, and every step is
written to one event log that the screens and the scoreboard read.

```
  THE PRETEND WORLD
  Replay (owns the one clock) ──update──┐      Alarm (breaker on the fake booking system) ──opens──┐
  Rulebook (compensation YAML)          │                                                          │
                                        ▼                                                          ▼
 ┌─ CONDUCTOR ── one queue: updates, passenger replies, duty-manager clicks; one at a time, in order ──────┐
 │                                                                                                          │
 │  1 INVESTIGATOR ✱ ──► the five facts ──► 2 STRATEGIST ✱ ──► chosen plan ──► DUTY MANAGER clicks to approve │
 │      probes: booking system, backup, other airlines (≤ 5 steps)            (cancel, restart order)        │
 │                                                                                                          │
 │  SEAT DESK (plain code) ──► each passenger's plan + message template                                      │
 │      rank from records · one seat each · owed from Rulebook                                               │
 │                                                                                                          │
 │  3 CASEWORKER ✱ ◄──► passenger's phone (a judge can type to it)                                          │
 │      reply in own words ──► one action from the fixed list ──► SEAT DESK changes that passenger's plan    │
 │      words never move a passenger forward; such claims are flagged for the duty manager                  │
 │                                                                                                          │
 │  GUARD (plain code): fixed action list · 10 s wall-clock timeout · rules fallback · approvals · visitor cap│
 └──────────────────────────────────────────────────────────────────────────────────────────────────────────┘
                                        │ every step appends a domain event
                                        ▼
   EVENT LOG (append-only) ──► SSE ──► OPERATIONS SCREEN · PASSENGER PHONE · SCOREBOARD
                                        ▲
   SCOREBOARD: one Simulator, two policies — with Lifeboat (the logged decisions) vs without (baseline) —
   one rule for when a passenger leaves home, used by both sides.
```

## The parts

| Part | Job in plain words | Why it is there |
|---|---|---|
| Replay | Plays the disruption's updates in order, squeezing hours into about 90 seconds | Stands in for the real world; owns the one clock |
| Alarm | A circuit breaker on the fake booking system | Wakes the Investigator when the airline's systems fail |
| Conductor | Runs each step on one thread, in a fixed order; appends each event to the log | One place where order lives; nothing runs in the background |
| Investigator (agent) | Reads an update, probes what it needs, decides what to check next, ends with the five facts | Notices are free text and every cause is different |
| Strategist (agent) | Tries a few plans in the Simulator for a short, medium and long disruption; puts one forward | Nobody knows how long the disruption will last |
| Seat desk | Ranks passengers from records, gives one seat each, works out what each is owed | Seats and money must never depend on a model |
| Caseworker (agent) | Tells each passenger what to do; reads a reply in their own words and picks one action | "I'm travelling with my mother in a wheelchair" fits no form |
| Simulator | Plays a plan forward and counts who ends up stranded | Lets the Strategist and the scoreboard ask "what if" without touching the real run |
| Rulebook | A YAML file of compensation amounts | Sample values, editable without code |
| Guard | Fixed action list, 10 s timeout, rules fallback, approval gate, visitor cap | Keeps every agent inside limits a judge can see |
| Duty manager | A person who clicks to approve a cancellation or restart order; after 10 s with no click the demo timer gives it, and the screen says so | Some decisions need a human, and a 90 s replay cannot wait for one |
| Event log | List of what happened in the current run, appended in order, with scenario time; a fresh run starts a new log | Feeds the screens, the scoreboard and every agent's working |
| Screens | Operations, one passenger's phone, scoreboard, kept live by SSE | What a judge sees |

## Who may change what

| State | Written only by | Read by |
|---|---|---|
| `Airline` (60 flights, 9,000 passengers) | Nobody — read-only from the seed | Everyone |
| `DisruptionFacts` (the five facts) | Investigator | Strategist, Seat desk, screens |
| `ChosenPlan` | Conductor, after the duty manager's click | Seat desk, Simulator, screens |
| `SeatBook` (plans, held seats, owed, messages) | Seat desk | Caseworker, screens, scoreboard |
| Replay cursor and `ReplayClock` | Replay | Everyone that asks the time |
| Event log | Conductor (append only within a run) | Screens, scoreboard, Simulator |

## The model

Called in three places only — the agents marked ✱. Each answer is a proposal that plain code checks.

| Agent | Sees | Returns | When it fails (10 s, error, off-list answer) |
|---|---|---|---|
| Investigator | Update text, facts so far, probe results | The five facts + confidence, checked JSON | Plain rules fill the facts |
| Strategist | The five facts, Simulator results for named plans | One plan from the fixed list, the Simulator's numbers for each, one sentence of why | Plain default plan |
| Caseworker | Passenger's message, their plan, fixed action list, records | One action from the fixed list plus one short sentence; the plan card is drawn by code | Plain rules ("no change", flag for help) |

The scenario clock pauses while a model call runs; the 10 s limit is wall time. Recorded mode plays saved answers
with no model calls, so the page always works.

## The scoreboard

One Simulator, two policies, same airline, updates, facts and clock: *with Lifeboat* replays the decisions in the
event log; *without* applies the baseline (public notice three hours after the start; rebooking when systems
return). One rule decides when a passenger leaves home, and both sides call it.

## Swapping in a real airline

Seams are named here now; each interface is created in code when its slice needs it (ADR 0008).

| Now | Would become | Clean? |
|---|---|---|
| `Airline` from a fixed seed | real flight and passenger feed | Dirtiest: a snapshot vs a live, changing feed |
| Fake booking system + breaker | real booking API health (`BookingSystem`) | Clean |
| Scenario JSON replay | real incident updates (`UpdateSource`) | Clean-ish: time becomes wall clock |
| Invented seats on other airlines | real interline availability | Interface clean, data invented |
| Phone view | SMS / WhatsApp / push (`MessageSender`) | Clean |
| Recorded answers | live Fireworks model (`ModelClient`) | Clean: already `LIFEBOAT_MODE` |
| Sample rules YAML | real compensation rules | Clean |
| `ReplayClock` | system clock | Clean: no code calls `now()` directly |

Decisions: [docs/adr/](adr/).
