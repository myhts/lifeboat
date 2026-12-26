# Scope: Lifeboat

The plan for this piece of work, on one page. `/setup-project` drafted it from the source and the human cut it.
`/implement scope` builds from it, one slice at a time. Edit it by hand when the work changes.

- **Source:** `docs/brief.md`, and `README.md` for the three agents
- **Budget:** 2 days (16 working hours)
- **Started:** 2026-12-19T06:37Z
- **Architecture:** `docs/architecture.md`, decisions in `docs/adr/`

## What is built

Only what the source asks for. A row needs a line of the source.

| # | The source says | Built | Proved by |
|---|---|---|---|
| 1 | "An invented airline held in memory: about 60 flights and 9,000 passengers, made from a fixed seed" | A generator with a fixed seed; flights, passengers and phone numbers in in-memory maps | `AirlineGeneratorTest`: same seed gives the same airline; the counts are as stated |
| 2 | "An alarm: a circuit breaker on a fake booking system. When it opens, Lifeboat takes over" | A fake booking client whose health the replay sets, behind a breaker from the Resilience4j core module (`resilience4j-circuitbreaker`), built in code. The breaker only wakes the Investigator. The operations view says Lifeboat works from its own copy of the flights and passengers and when it was taken (the refresh from a real booking system is not built) | `OutageTest`: replay 1's failures open the breaker, and the state-change event starts takeover; `RecordedReplayTest`: the page is given the copy's time |
| 3 | "A replay that plays a disruption's updates in order, squeezing 6 to 11 hours into about 90 seconds" | A JSON file of timed updates; a player that owns the one `ReplayClock` and a speed factor | `ReplayPlayerTest` (manual clock): order kept, 6–11 h plays in about 90 s |
| 4 | "A fact reader: an agent reads each update and fills in the five facts. A fake model with recorded answers stands in for the real one in tests and in recorded mode" | The **Investigator**: a loop of at most five steps (probe the booking system, the backup, other airlines), then the five facts. It keeps each fact from the facts so far unless the update or a probe gives a reason to change it. Each step is kept for the operations screen. Recorded answers by default; Fireworks `auto` when live; rules fallback | `InvestigatorTest` on hand-written fixtures: probes in order, loop stops at five steps, every step kept, facts out, rules fallback; `RecordedModeTest`: zero HTTP calls, and every recorded answer's five facts match the replay file's answer key |
| 5 | "Passenger plans: rank the passengers, find seats, hold one seat for each person, and work out what each is owed from a rules file" | The **Seat desk**: rank from records (at the airport, onward connection, child alone, medical or mobility need, last flight of the day); a seat pool of later flights and invented seats on other airlines; owed from a YAML Rulebook | `SeatDeskTest`: ranking order, no seat held twice, owed from the Rulebook |
| 6 | "Messages: come, wait at home, or cancelled, with the time of the next update. A new message at every change" | A template message per passenger (come, wait at home, cancelled, and travel later when they release their seat), issued again only when their plan or a fact they can see changes. The screen shows one of the messages to the passengers without a seat, how many got one like it, and when they were first told | `MessagesTest`: a plan change gives a new message; a change in facts they cannot see gives no message; no change, no message; `RecordedReplayTest`: passengers without a seat are first told ten minutes in |
| 7 | "Replies: a passenger answers in their own words, and the agent changes that passenger's plan" | The **Caseworker**: a reply endpoint and the phone view; the agent maps free text to one action from the fixed list; the Seat desk applies it | `CaseworkerTest` (hand-written fixture): "I can't travel before noon" changes that passenger's plan |
| 8 | "A scoreboard for the same disruption with and without Lifeboat: passengers who travelled to the airport for a cancelled flight, and passengers with no outcome after six hours" | One Simulator, two policies: with Lifeboat (the decisions in the event log) and without (baseline). One leaving-home rule, used by both. Two numbers first, large: passengers who travelled to the airport for nothing, and time until every affected passenger was told what to do (from the event log with Lifeboat; from the public notice without). Under them: "Seats found the same day: N of M. Lifeboat cannot make seats." One assumptions line, then two grids of the passengers on grounded flights (about 1,188), grouped by flight | `ScoreboardTest` on a fixed set of facts: both numbers, for both runs; `RecordedReplayTest`: told time and seats found from the recorded run |
| 9 | "Two screens, kept live by server-sent events: operations, and one passenger's phone" | One plain-JS page with the operations view, one passenger's phone view and the scoreboard; SSE fed by the event log; the operations view shows each agent's steps | `SseEndpointTest`: a plan change reaches the stream. The page has no tests ("The page has no tests") |
| 10 | "Limits on the agent: it picks only from a fixed list of actions, cancelling flights and the restart order need a click from a person, and if the model takes over 10 seconds or fails, plain rules carry on" | The Guard: an action list; a 10 s wall-clock timeout and any failure fall back to rules; the scenario clock pauses while a model call runs. Cancellations and restart orders waiting for the duty manager's click are not built (cut with the Strategist) | `GuardTest`: an unknown action is refused, a slow or failing model falls back to rules |
| 11 | "A second replay where every airline is stopped: three ready plans (early, late and next-day restart), seats given out before the restart, offers sent in waves. It adds two scoreboard numbers" | Cut: not built (ADR 0009); one replay only | — |
| 12 | "It runs as one container in 512 MB of memory, reads its key from the environment" | The pack's Dockerfile; `FIREWORKS_API_KEY` from the environment | A smoke run: `docker run --memory 512m --memory-swap 512m`, and the page answers |
| 13 | "caps live model calls for each visitor. Recorded mode plays both replays with no model calls" | Recorded mode (`LIFEBOAT_MODE=recorded`, the default) with saved answers for the two agents built (Investigator, Caseworker); live caps: 20 replies per visitor, 100 replay calls and 200 reply calls a day | `RecordedModeTest`: the replays run with zero HTTP calls; `VisitorCapTest`: the call after the cap falls to rules |
| 14 | README: "Strategist: tries a few plans in the simulator for a short, a medium and a long disruption, and puts forward the one that holds up in all three" | Cut: not built (the Strategist and duty manager slice is cut) | — |
| 15 | README: "Place in the queue comes from the airline's own records ... words can move a passenger back or sideways, never forward" | Seat desk ranks from records only; a Caseworker action may lower or change a plan, never raise its place; a claim that would goes to the duty manager | `PlaceTest`: a reply claiming a need does not move the passenger forward; "I can travel tomorrow" frees the seat |

## Decided

What the source leaves open and the build can't start without. One line each; the ADRs hold the reasons.

- **Two agents built, the rest plain code:** Investigator and Caseworker call a model; the Strategist is designed,
  not built (cut); seats, money, ranking, message templates, Simulator, scoreboard, Guard and screens are plain code
  (ADR 0001).
- **The Caseworker is the star of the demo:** a judge types to it from the phone view in their own words, as one
  fixed demo passenger; three replies to try sit under the reply box: a real need, a lie, and "I can go tomorrow"
  (ADR 0002). The Caseworker returns one action plus one short sentence to the passenger; the plan card is drawn by
  plain code (ADR 0011).
- **The Strategist shows its working (designed, not built):** the Simulator's numbers for each plan it tried, and
  one sentence of why it chose (ADR 0011).
- **Approvals (designed, not built):** an approval nobody clicks is given automatically after ten seconds, and the
  screen says the demo timer did it (ADR 0010).
- **Who goes first:** place comes from the airline's records; words never move a passenger forward; a claim that
  would is flagged for the duty manager (ADR 0003).
- **How the parts talk:** one Conductor calls each part directly, one step at a time; domain events are the
  append-only record the screens and scoreboard read (ADR 0004).
- **Who may change state:** one writer per kind — `Airline` read-only, `DisruptionFacts` Investigator, `SeatBook`
  Seat desk, clock Replay, event log Conductor (ADR 0005).
- **One clock:** one `ReplayClock` for all domain time; it pauses while a model call runs; the 10 s timeout is wall
  time; replies and clicks join the Conductor's one queue (ADR 0006).
- **The scoreboard:** one Simulator, two policies (with Lifeboat = logged decisions, without = baseline), one
  leaving-home rule used by both sides (ADR 0007).
- **Seams for a real airline:** named in `docs/architecture.md` now, created in code when a slice needs them
  (ADR 0008).
- **The second replay** is cut (ADR 0009).
- Live or recorded: set by `LIFEBOAT_MODE`. Recorded is the default, and also applies when there is no key.
- A "visitor": an anonymous cookie id, counted in memory; the visitor cap counts Caseworker replies only, 20 per
  visitor; after that, plain rules carry on for that visitor.
- The daily cap is split, kept in memory: 100 live model calls a day for replays (the Investigator) and 200 for
  replies (the Caseworker), across all visitors. After the replay cap, replays use recorded answers or plain
  rules; after the reply cap, replies use recorded answers or plain rules; the screen says so, with one event
  when each cap is first reached. The visitor who clicked Start pays for that replay's Investigator calls and a
  reply pays for its Caseworker call; after a visitor's 20 replies, plain rules carry on for that visitor.
  Recorded mode makes no live calls and never touches the caps. The visitor id is an anonymous cookie set by the
  server, kept in memory only.
- A page that connects late gets a snapshot (the facts, the demo passenger's messages, one state code per affected
  passenger for both sides, the two scoreboard numbers, whether a run is on), then live changes. It does not get
  the whole log replayed, and the stream's queue can never be filled by the catch-up. The snapshot carries the
  facts, the demo passenger's chat (airline messages, Caseworker sentences and the passenger's replies), their plan
  card, `stateCodes` and `baselineStateCodes` (one small code per affected passenger), `stateGroups` (flight
  blocks), the scoreboard numbers, and `running`; a page opened mid-run shows "Replay playing..." with Start
  disabled.
- The three replies under the reply box: "I can't travel before 4pm" is a real need (rebook to a later seat; the
  demo passenger holds NW-MAD-1 at 15:00 and the next option after 16:00 is NW-MAD-2 at 17:00); "I'm travelling with
  my mother in a wheelchair" is a claim not in the records that would move the passenger forward (flagged for the
  duty manager, plan unchanged, shown as "flagged for the duty manager"); "I can go tomorrow" releases the held seat
  and the plan becomes "Travelling later", with the message "Thank you for telling us. We have released your seat so
  another passenger can use it today."
- Every message to a passenger has the same four parts: sorry and what happened; what to do now; what happens next;
  that they can reply, and when the next update comes. A message promises only what is built.
- The Caseworker makes one model call; the fixed action list is its tool list. Every tool takes a required
  `message` string argument: a short, kind message to the passenger, at most three sentences. The model calls exactly one action tool; the
  sentence is read from `message`, and the message content is used only if that argument is missing. A valid
  action with no sentence is not a failure: plain code writes a template sentence for that action. The Guard
  refuses any tool call not in the request's tool list, and each agent owns its tool definitions and passes them
  in its ModelRequest. `propose cancellation` and `propose restart order` returned for a reply are flagged for the
  duty manager with no state change. `rebook to a flight` carries `after` (HH:mm) or a seat id from the listed
  options; plain code (Seat desk) picks and validates the seat, so the model never invents a seat or a number. On
  any failure (timeout, error, off-list action, missing or extra tool call, bad arguments) plain rules keep the
  plan and flag the message for the duty manager, with one short sentence to the passenger. When the Seat desk's
  outcome differs from the action the model chose (refused, flagged, no seat), plain code writes the sentence to the
  passenger; the model's sentence is shown only when its action was applied as asked.
- No endpoint returns more than 100 passengers in one response, and the live stream sends only what changed.
- The "without Lifeboat" baseline: the airline's public notice goes out three hours after the start, as in the real
  event. Rebooking starts when the systems return (after six hours), in booking order. Both sides use one
  leaving-home rule: a passenger leaves home two hours before the flight they are told to take, and passengers
  follow the message they get.
- Every passenger on a grounded flight gets a plan, what they are owed from the Rulebook (sample amounts: 220 when
  the airline is at fault, 0 when not), and a message on every plan change; seats are held in rank order.
- Recorded answers: tests use hand-written fixtures. Recorded mode shown to visitors plays answers saved from real
  model runs; the live client saves each answer when `LIFEBOAT_RECORD=true`. The replay updates are written in our own
  words, modelled on the real ones, and the README says so.
- The fixed action list: keep plan, hold seat, release seat, rebook to a flight, send message, flag for help, propose
  cancellation (needs a click), propose restart order (needs a click).
- The fixed plan list for the Strategist (designed, not built): keep at home and rebook on other airlines; hold at
  home and restart; cancel.
- Replay 1 starts when a Start button calls `POST /api/replay`. Play starts a fresh run (new clock, new log, new
  state) whenever none is running; one shared run serves all visitors, and a page that connects mid-run gets a
  snapshot first and then live changes. The phone view has its own Start button. The demo passenger is the
  top-ranked passenger on the first flight grounded in replay 1, exposed by `GET /api/demo` and by events. Replay
  1's updates are written in our own words, modelled on the cloud outage, and include the booking system's health
  so the breaker opens.
- One Conductor owns a single-thread queue and is the only writer of the event log; SSE reads the log. The replay
  player advances the one `ReplayClock` on its own thread and submits updates to the Conductor.
- Recorded answers live in `src/main/resources/recorded/answers.json`; the live client writes each answer there when
  `LIFEBOAT_RECORD=true`, and tests use their own hand-written fixtures.
- One screen, plain HTML, CSS and JavaScript, no framework. Dark control-room theme, one accent colour, system
  fonts. On a narrow screen only the phone shows.
- Top: the scenario clock and a timeline. Left: agents at work, each step appearing as it happens with its model
  and time. Middle: one passenger's phone with chat bubbles. Right: the scoreboard.
- The scoreboard shows the two numbers first, large, each with and without Lifeboat: passengers who travelled to the
  airport for nothing, and time until every affected passenger was told what to do (measured from the event log
  with Lifeboat, and from the public notice without). Under the numbers: "Seats found the same day: N of M.
  Lifeboat cannot make seats." No number shows a value before the scenario time it describes has passed; a dash
  shows until then. The assumptions line says the airline and passengers are invented and simulated, that
  passengers follow the message they get and leave home two hours before their flight, and what the "without" side
  does. Then two grids of the passengers on grounded flights (about 1,188), grouped by flight, with larger dots and
  a colour legend, with Lifeboat and without, one dot per affected passenger, coloured by state (at home, on the
  way, at the airport for nothing, rebooked). The stream sends one small state code per affected passenger and only
  the changes. The "100 passengers" rule applies to passenger records, not to these codes.
- Split the page: `index.html`, `styles.css`, and one small script per panel (stream, agents, phone, scoreboard),
  as plain ES modules with no build step. No file over about 150 lines.
- A passenger gets a new message only when their plan changes or a fact they can see changes.
- The six-hour line between "wait at home" and "cancelled" moves to the Rulebook file.

## Slices

Each slice is a thin path that works end to end, fits one pull request, and ends with something visible on the page.
Its pull request ticks its box.

- [x] 1. A skeleton you can open (rows 1, 12) · 150 min · **PR #2 is kept**: airline, flights page, container and
      tests stay; the four placeholder types that predate the architecture (`FactReader`, `PassengerPlanner`, the
      empty implementations, `PassengerPlan`, `Instruction`) are dropped before merge.
      Done when: `./mvnw verify` passes; the page lists about 60 flights; the container answers inside 512 MB.
- [x] 2. Put the skeleton online (row 12) · 30 min · after 1
      Done when: the flights page answers at a public link from the container in 512 MB.
      Done: hosted on Fly.io (app `lifeboat`, London, one 512 MB machine; `fly.toml`). Switched off on 26 December
      2026, after the buildathon.
- [x] 3. One update to one passenger's message (rows 2, 3, 4, 5: ranking and one seat, 6, 9: SSE, 10, 13: recorded)
      · 300 min · after 2
      Done when: replay 1 plays; the breaker opens and wakes the Investigator; the Investigator fills the five facts
      from a live Fireworks call, keeping each step, and that answer is saved as a recorded answer; the same replay
      in recorded mode makes zero model calls; the Seat desk ranks and holds one seat; one passenger's message
      appears on the page as the replay plays (SSE); a slow or failing model falls back to rules.
- [x] 4. The replay can be played again (rows 3, 9) · 60 min · after 3
      Done when: Play starts a fresh run whenever none is running (new clock, new log, new state); one shared run
      serves all visitors; a page that connects mid-run first gets the log so far (replaced by the snapshot in
      slice 5); the phone view has a Start button; the Investigator's answer shows as one sentence, not raw JSON.
- [x] 5. The Caseworker replies (rows 7, 9: phone view, 15, 13: visitor cap and daily cap) · 180 min · after 4
      Done when: a judge types a reply as the fixed demo passenger on the phone view; three replies to try sit under
      the box (a real need, a lie, "I can go tomorrow"); the Caseworker returns one action from the fixed list plus
      one short sentence; the plan card, drawn by code, changes on the page; a claim that would move the passenger
      forward shows as "flagged for the duty manager" on screen, not accepted; Guard and the model client move out
      of `investigator/` into their own package, and each agent passes its own tools; the Caseworker runs in live
      mode; replies stop at the visitor cap of 20 per visitor, and the split daily cap of 100 live calls for
      replays and 200 for replies across all visitors (kept in memory) stops each kind; after a cap every agent
      uses recorded answers or plain rules, and the screen says so.
- [x] 6. All passengers and the scoreboard (rows 5, 6, 8, 15) · 240 min · after 5
      Done when: the page shows the two numbers first — passengers who travelled to the airport for nothing, and
      time until every affected passenger was told what to do, each with and without Lifeboat — shown large, with a
      dash until the scenario time has passed; "Seats found the same day: N of M. Lifeboat cannot make seats."; one
      assumptions line; then the dot grids for the passengers on grounded flights, grouped by flight; all 9,000
      passengers get a plan, a held seat and what they are owed; messages go out on every change.
- [x] 10. README for an airline's operations team (docs only) · 60 min · after 6
      Done when: the README has, in this order: (1) one sentence saying who it is for (an airline's operations team)
      and what it does; (2) the live link and what a judge can do there in one minute: press Start, watch the
      scoreboard, type a reply; (3) the results from a recorded run — 16 vs 922 travelled for nothing, 10 min vs 3 h
      until every affected passenger was told what to do, and 97 of 1,188 seats found — saying plainly these are
      outputs of a simulation on an invented airline, not measurements from a real one, and listing the assumptions;
      (4) limitations: what is not built (Strategist, duty manager approvals, second replay), what is faked (booking
      system, other airlines' seats, compensation amounts), and what the Investigator does not yet work out itself;
      (5) how to run it: commands for recorded and live mode, the environment variables, the model (Fireworks "auto"),
      and the caps; (6) how it was built: Claude Code through Fireworks Nexus, which models wrote and which reviewed,
      and that AI assistance was material; and every place that still says "no outcome after six hours" is fixed.
      Keep it to what a judge needs; no line that is not true of main today.
- [ ] 7. The Investigator investigates (rows 4, 13: recorded answers) · 180 min · after 10
      Done when: replay updates read like real notices and none states a fact's value (no flight list, no "low
      confidence", no "not our fault"); probes return raw readings (how many requests failed, how much the backup
      serves, what other airlines' boards show), not conclusions; a tool lists the flights departing in a time
      window; the Investigator works out the five facts and gives one sentence of why for the length and its
      confidence; code checks every answer (the flights exist, the length is in range); the facts in the replay
      file are the answer key for tests only; the fallback is a real plain rule, or the screen says "scripted
      fallback"; the answers are recorded again from a live run.
- [ ] 9. Live mode and the whole replay (rows 10, 13, 12: key from the environment) · 60 min · after 7
      Done when: replay 1 plays end to end with live Fireworks calls for the two agents built (Investigator,
      Caseworker), each agent's steps shown on the operations screen, the Guard's limits visible, and the same replay
      in recorded mode with zero HTTP calls.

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
- Styling past this design: not asked
- The second replay (row 11): cut; one replay only (ADR 0009)
- The Strategist and the duty manager slice (rows 14, 10: approvals): cut; the README says it is designed, not built
