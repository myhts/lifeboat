# Lifeboat

Lifeboat is for an airline's operations team: when flights stop, it works out what is going on, tells every affected
passenger what to do before they leave home, and gives out the spare seats by need.

Lifeboat is a working name. The airline and all its data are invented, and this project has no link to any airline.

## See it live

**https://lifeboat.fly.dev** runs in live mode: the model answers each reply as it comes, so you can type any reply
in your own words.

In one minute:

1. Press **Start replay** (top left). An eight-hour disruption plays in about 90 seconds.
2. Watch the **scoreboard** (right). Two numbers come first — passengers who travelled to the airport for nothing, and
   time until every affected passenger was told what to do, each with and without Lifeboat — then the two dot grids
   fill in. The told-time numbers show a dash until the scenario time they describe has passed; the numbers fill in
   as the replay plays.
3. Type a reply in the **Passenger phone** panel (middle) and press Send, or press one of the three preset replies
   under the box: "I can't travel before 4pm" (a real need), "I'm travelling with my mother in a wheelchair" (a claim
   not in the records, flagged for the duty manager) and "I can go tomorrow" (releases the held seat). The plan card
   and the Caseworker's sentence change on the page.

## How it works

```text
replay update
  → Conductor
      → Alarm (breaker on the fake booking system) → Investigator (agent): the five facts
      → Seat desk: plans, held seats, what each is owed
      → Messages: a new message when a plan or a visible fact changes
  → event log → page (SSE)

typed reply
  → Conductor → Caseworker (agent) → Seat desk → that passenger's plan
```

| Part | Job in plain words |
|---|---|
| Replay | Plays the disruption's updates in order, hours in about 90 seconds |
| Conductor | Runs each step on one thread, one at a time, and appends it to the event log |
| Alarm | A circuit breaker on the fake booking system; when it opens, the Investigator wakes |
| **Investigator (agent)** | Reads an update, probes the booking system, the backup and other airlines, and ends with the five facts |
| Seat desk | Ranks passengers from records, holds one seat each, works out what each is owed from the Rulebook |
| **Caseworker (agent)** | Reads a passenger's reply in their own words and picks one action from the fixed list; the Seat desk applies it |
| Messages | A new message to a passenger when their plan or a fact they can see changes |
| Guard | Allows only listed actions, sets a 10 s limit, falls back to plain rules if a model fails or is slow |
| Simulator and scoreboard | Plays the same disruption with and without Lifeboat and counts the two numbers |
| Event log and page | The append-only record; the page shows it live over SSE |

## Results from a recorded run

These are outputs of a simulation on an invented airline, not measurements from a real one.

| | With Lifeboat | Without Lifeboat |
|---|---|---|
| Passengers who travelled to the airport for nothing | **16** | **922** |
| Time until every affected passenger was told what to do | **10 min** | **3 h** |
| Seats found the same day | **97 of 1,188** | **97 of 1,188** |

Lifeboat cannot make seats. The 97 are seats on later flights and invented seats on other airlines, found by the
same Seat desk on both sides; what Lifeboat changes is who is told what, and when.

The assumptions behind the numbers:

- The airline (about 60 flights and 9,000 passengers), its phone numbers and the disruption are invented. The airline
  is generated from a fixed seed. The replay's updates are written in our own words, modelled on a cloud-outage
  incident, not copied from a real one.
- One disruption is played: a cloud-storage outage grounds 8 flights departing between 13:00 and 15:30 for the day,
  affecting 1,188 passengers. Systems are down for about six hours. The cause is the cloud provider, so the airline
  is not at fault.
- Passengers follow the message they get and leave home two hours before the flight they are told to take. Both
  sides use this one leaving-home rule.
- Without Lifeboat is a baseline model of an airline with no such tool: the public notice goes out 3 hours after the
  start, and rebooking starts when the systems return (after six hours), in booking order.
- With Lifeboat replays the decisions logged in the run: the Investigator's five facts and the Seat desk's plans,
  with the model answers saved from live Fireworks calls in `src/main/resources/recorded/answers.json`.

**The five facts** are: which flights cannot go; how long it will probably last and how sure that is; whether other
airlines are hit too; whether the airline's own systems are working; and whether the airline is at fault, which
decides what passengers are owed.

## Who goes first

Place in the queue comes from the airline's own records: already at the airport, onward connection, child travelling
alone, medical or mobility need, last flight of the day. A passenger's words can move them back or sideways, never
forward; a claim that would move them forward is flagged for the duty manager with the plan unchanged.

## Limitations

**Not built** (designed in `docs/architecture.md`, cut from `docs/scope.md`):

- **Strategist.** Would try a few restart plans in the Simulator for a short, medium and long disruption and put one
  forward. No plan is chosen today: the Seat desk plans for the flights the Investigator reports grounded.
- **Duty manager approvals.** A cancellation or restart order would wait for a duty manager's click (with a 10 s
  demo timer if nobody clicks). Today a reply that proposes one, or a claim that would move a passenger forward, is
  flagged for the duty manager with the plan unchanged; there is no approval screen or click.
- **Second replay.** The every-airline-stopped scenario is cut; there is one replay only.

**Faked**:

- **Booking system.** A fake in-memory client whose health the replay sets, behind a Resilience4j circuit breaker
  that wakes the Investigator. The Investigator's probes read the replay's health flag and text fields, not a real
  booking API.
- **Other airlines' seats.** Invented seats on three invented partner carriers (Northwind Air, Alba Air, Solair); no
  real interline availability is checked.
- **Compensation amounts.** Sample values in `src/main/resources/rules/rulebook.yaml` (220 when the airline is at
  fault, 0 when not), not real law.
- **Messages.** Shown only on the phone view; no real SMS, WhatsApp or push is sent. Nothing is stored: the airline,
  the run, the event log and the caps all live in memory and reset when the process restarts.

**What the Investigator does not yet work out itself**:

- Every update in `src/main/resources/replay/replay1.json` currently states the facts in its text: which flights
  are grounded ("Flights departing between 13:00 and 15:30 are grounded: ZZ119, ZZ135, ..."), the expected length
  and confidence ("about four hours, though we are not sure yet (low confidence)"), whether the airline is at fault
  ("not a failure of our own systems"), what the backup is doing, and that other airlines report normal operations.
- The Investigator's prompt (`src/main/java/dev/lifeboat/investigator/Investigator.java`) tells it to copy the
  grounded flights exactly from the update and to use the length and confidence stated in the update.
- Its three probes return readings from the replay file too: `probe_booking_system` checks the fake booking system's
  health flag; `probe_backup` and `probe_other_airlines` return the update's backup and other-airlines text.
- So it does not yet derive the five facts from raw readings; the updates still read like conclusions. Slice 7 in
  `docs/scope.md` changes that.
- The replay file also carries an answer key (`facts` on each update). Code uses it only when the model fails and
  plain rules fill the facts; tests use it to check the recorded answers.

## How to run it

Java 21 is needed; the Maven wrapper (`./mvnw`) is included. The app answers at http://localhost:8080.

**Recorded mode (default)** — no model calls, uses the saved answers:

```sh
./mvnw spring-boot:run
```

In recorded mode the three preset replies use saved model answers; any other wording falls back to plain rules.

**Live mode** — needs a Fireworks API key in the environment (never commit one; `.env.example` is the template, and
the app reads the environment, so export the variables in your shell):

```sh
LIFEBOAT_MODE=live FIREWORKS_API_KEY=... ./mvnw spring-boot:run
```

To record new answers from the live model while running:

```sh
LIFEBOAT_MODE=live LIFEBOAT_RECORD=true ./mvnw spring-boot:run
# in a second terminal; wait about 90 seconds for the replay to finish:
curl -X POST http://localhost:8080/api/replay
```

**Environment variables** (the first four come from `src/main/resources/application.yaml`):

| Variable | Default | What it does |
|---|---|---|
| `LIFEBOAT_MODE` | `recorded` | `live` calls the model; `recorded` plays saved answers. Recorded is also used when there is no key. |
| `LIFEBOAT_RECORD` | `false` | `true` saves each live model answer under its call label to the record file. |
| `FIREWORKS_API_KEY` | empty | The key for live calls. Leave it empty to run in recorded mode. |
| `LIFEBOAT_RECORD_FILE` | `src/main/resources/recorded/answers.json` | Where live recording writes saved answers. |

**Model.** Live calls go to Fireworks at `https://api.fireworks.ai/inference/v1/chat/completions` with model `auto`
(`FireworksModelClient.MODEL`). Only the Investigator and the Caseworker call a model; seats, money, ranking,
messages, the Simulator, the scoreboard, the Guard and the screens are plain code. Recorded mode makes zero HTTP
calls.

**Guard and caps.** Each model call has a 10 s wall-clock timeout, and the scenario clock pauses while it runs. Any
failure, timeout or action not in the agent's fixed list falls back to plain rules. Caps are kept in memory and reset
when the process restarts:

- **Per visitor:** 20 Caseworker replies per visitor (an anonymous cookie id set by the server). After that, plain
  rules carry on for that visitor.
- **Daily, across all visitors:** 100 live model calls for replays (the Investigator) and 200 for replies (the
  Caseworker), per wall-clock day. After a cap, that kind uses recorded answers where one is saved, otherwise plain
  rules; the screen says so.
- Recorded mode makes no live calls and never touches the caps.

## How it was built

Built with Claude Code through Fireworks Nexus. The implementer sessions ran on Claude Code's `auto` model, which
Nexus routed to DeepSeek V4 Flash (model id `deepseek-v4p1-flash-1214-ultrafast`). The automated code review
(`code-reviewer`) ran on Claude Sonnet 5.5 at high effort; the other reviewers ran on the session model
(`docs/agents/stack.md`, "Review models"). AI assistance was material: the code, tests and docs were written with
Claude Code and reviewed by automated reviewers, then checked and merged by a person.

More detail: [docs/brief.md](docs/brief.md), [docs/scope.md](docs/scope.md) and [docs/architecture.md](docs/architecture.md).
