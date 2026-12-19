# Scope: Lifeboat

The plan for this piece of work, on one page. `/setup-project` drafted it from the source and the human cut it.
`/implement scope` builds from it, one slice at a time. Edit it by hand when the work changes.

- **Source:** `docs/brief.md`
- **Budget:** 2 days (16 working hours)
- **Started:** 2026-12-19T06:37Z

## What is built

Only what the source asks for. A row needs a line of the source.

| # | The source says | Built | Proved by |
|---|---|---|---|
| 1 | "An invented airline held in memory: about 60 flights and 9,000 passengers, made from a fixed seed" | A generator with a fixed seed; flights, passengers and phone numbers in in-memory maps | `AirlineGeneratorTest`: same seed gives the same airline; the counts are as stated |
| 2 | "An alarm: a circuit breaker on a fake booking system. When it opens, Lifeboat takes over" | A fake booking client whose health the replay sets, behind a breaker from the Resilience4j core module (`resilience4j-circuitbreaker`), built in code: no Spring Boot starter, no annotations. Takeover starts from the breaker's state-change event | `OutageTest`: replay 1's failures open the breaker, and the state-change event starts takeover |
| 3 | "A replay that plays a disruption's updates in order, squeezing 6 to 11 hours into about 90 seconds" | A JSON file of timed updates; a player with an injectable clock and a speed factor | `ReplayPlayerTest` (fake clock): order kept, 6–11 h plays in about 90 s |
| 4 | "A fact reader: an agent reads each update and fills in the five facts. A fake model with recorded answers stands in for the real one in tests and in recorded mode" | A short loop, not one call: for each update it may probe the booking system, the backup and other airlines' status, at most five steps, then sets the five facts. Each step is kept for the operations screen. A Fireworks HTTP client on model `auto`; if tool calls don't work through `auto`, the loop asks for a JSON answer naming the next action | `FactReaderTest` with hand-written fixtures: the probes run in order, the loop stops at five steps, every step is kept, and the update gives the five facts; the JSON-action path gives the same result |
| 5 | "Passenger plans: rank the passengers, find seats, hold one seat for each person, and work out what each is owed from a rules file" | A planner with the brief's ranking order (at the airport, onward connection, child alone, medical or mobility need, last flight of the day); a seat pool of the airline's later flights and invented seats on other airlines; a YAML rules file | `PassengerPlannerTest` on a fixed set of facts: ranking order, no seat held twice, owed amount from the rules file |
| 6 | "Messages: come, wait at home, or cancelled, with the time of the next update. A new message at every change" | A message per passenger, issued again only when their plan or the facts change | `MessagesTest`: a change gives a new message; no change, no message |
| 7 | "Replies: a passenger answers in their own words, and the agent changes that passenger's plan" | A reply endpoint; the agent maps the text to one action from the fixed list | `ReplyTest` (hand-written fixture): "I can't travel before noon" changes that passenger's plan |
| 8 | "A scoreboard for the same disruption with and without Lifeboat: passengers who travelled to the airport for a cancelled flight, and passengers with no outcome after six hours" | Both numbers, from one disruption run with Lifeboat and against the baseline below | `ScoreboardTest` on a fixed set of facts: both numbers, for both runs |
| 9 | "Two screens, kept live by server-sent events: operations, and one passenger's phone" | One plain-JS page with two views and one SSE endpoint; the operations view shows the fact reader's steps | `SseEndpointTest`: a plan change reaches the stream. The page has no tests ("The page has no tests") |
| 10 | "Limits on the agent: it picks only from a fixed list of actions, cancelling flights and the restart order need a click from a person, and if the model takes over 10 seconds or fails, plain rules carry on" | An action enum; a cancellation or restart order waits for approval; a 10 s timeout and any model failure fall back to a rules-based reader | `AgentLimitsTest`: an unknown action is refused, a cancellation waits for the click, a slow or failing model falls back to rules |
| 11 | "A second replay where every airline is stopped: three ready plans (early, late and next-day restart), seats given out before the restart, offers sent in waves. It adds two scoreboard numbers" | The replay 2 file, three restart plans, offers in waves, peak booking requests per second at restart, top-ranked passengers seated | `Replay2Test`: three plans, waves, and both new numbers |
| 12 | "It runs as one container in 512 MB of memory, reads its key from the environment" | The pack's Dockerfile; `FIREWORKS_API_KEY` from the environment | A smoke run: `docker run --memory 512m --memory-swap 512m`, and the page answers |
| 13 | "caps live model calls for each visitor. Recorded mode plays both replays with no model calls" | Recorded mode (`LIFEBOAT_MODE=recorded`, the default) in slice 2; a per-visitor counter in slice 4 | `RecordedModeTest`: the replays run with zero HTTP calls; `VisitorCapTest`: the call after the cap falls to rules |

## Decided

What the source leaves open and the build can't start without. One line each.

- Live or recorded: set by `LIFEBOAT_MODE`. Recorded is the default, and also applies when there is no key.
- A "visitor": an anonymous cookie id, counted in memory, capped at 20 live calls; after that, plain rules carry on.
- The "without Lifeboat" baseline: the airline's public notice goes out three hours after the start, as in the real
  event. Passengers who would leave home after it stay home; earlier ones travel. Rebooking starts when the systems
  return.
- Recorded answers: tests use hand-written fixtures. The recorded mode shown to visitors plays answers saved from real
  model runs; the live client saves each answer when `LIFEBOAT_RECORD=true`. The replay updates are written in our own
  words, modelled on the real ones, and the README says so.
- The fixed action list: keep plan, hold seat, release seat, rebook to a flight, send message, flag for help, propose
  cancellation (needs a click), propose restart order (needs a click).

## Slices

Each slice is a thin path that works end to end and fits one pull request. Its pull request ticks its box.

- [x] 1. A skeleton you can open (rows 1, 12) · 150 min
      Done when: `./mvnw verify` passes; the page lists about 60 flights; the container answers inside 512 MB; and
      the shared types and interfaces that slices 2 and 3 use exist: the flight and passenger types, a
      `DisruptionFacts` record, and the `FactReader` and planner interfaces with empty implementations.
- [ ] 2. The outage and the fact reader (rows 2, 3, 4, 10, 13: recorded mode) · 245 min · after 1
      Done when: replay 1 opens the breaker, its state-change event starts takeover, and the fact reader's loop fills
      the five facts in recorded mode with zero model calls, keeping each step; a slow or failing model falls back to
      rules.
- [ ] 3. Passenger plans, messages and the scoreboard (rows 5, 6, 8) · 200 min · after 1
      Done when: from a fixed set of facts (not slice 2's output), passengers are ranked, seats held, messages issued,
      and both scoreboard numbers shown with and without Lifeboat.
- [ ] 4. The two screens and replies (rows 7, 9, 13: visitor cap) · 150 min · after 2 and 3
      Done when: the operations and phone views update live during replay 1, the operations view shows the fact
      reader's steps, a typed reply changes that passenger's plan, and live calls stop at the visitor cap.
- [ ] 5. The second replay (row 11) · 100 min · after 4 · cut first
      Done when: replay 2 plays in recorded mode with zero model calls and shows the two new scoreboard numbers.

## Not built

What the source rules out, and what it never asks for. Each is a point for the notes, not code.

- A database, Kafka or a front-end framework: "Not built"
- Real airline, booking or payment systems; real seats on other airlines: "Not built"
- Crew rosters, aircraft positions and airport slots, beyond a simple restart order: "Not built"
- Real compensation law: "Not built" (the amounts in the rules file are sample values)
- Sign-in, accounts or anything that stores personal data: "Not built"
- Tests for the page: "The page has no tests"
- Real SMS or WhatsApp sending; messages show only on the phone view: not asked
- Deployment, Kubernetes, CI workflows: not asked
- Persistence across restarts: not asked
- Styling past usable, extra error cases: not asked
