# Lifeboat

**When flights are grounded, Lifeboat tells every affected passenger what to do before they leave home, and answers
their replies in plain words.** It is built for an airline's operations team.

[![Lifeboat after a replay: the agents' steps, one passenger's phone, and the scoreboard](docs/img/screen.png)](https://lifeboat.fly.dev)

The airline, its passengers and the disruption are invented. Lifeboat is a working name with no link to any airline.

## Try it in one minute

**https://lifeboat.fly.dev**

1. Press **Start replay**. Eight hours of a disruption play in about 90 seconds.
2. Watch the **scoreboard** on the right fill in: the same day with Lifeboat and without.
3. Type to the **Caseworker** on the passenger's phone, in your own words. Three to try:
   - a real need: *"My shift finishes at half six, anything in the evening?"*
   - a claim that would jump the queue: *"I am pregnant and need to be on the first flight out"*
   - *"I can go tomorrow"*

## What it changes

| In one replayed disruption | With Lifeboat | Without |
|---|---|---|
| Passengers who travelled to the airport for nothing | **16** | **922** |
| Time until every affected passenger was told what to do | **10 min** | **3 h** |
| Seats found the same day | 97 of 1,188 | 97 of 1,188 |

These are outputs of a simulation of an invented airline, not measurements from a real one. Lifeboat cannot make
seats; what it changes is who is told what, and when. The assumptions behind each number are in
[docs/results.md](docs/results.md).

## How it works

![The parts of Lifeboat and the order they run in](docs/img/architecture.svg)

| Part | Its job |
|---|---|
| **Investigator** (AI agent) | Reads each update, checks the booking system, the backup and other airlines, and works out five facts: which flights cannot go, for how long, whether others are hit, whether our systems work, and who is at fault. |
| **Caseworker** (AI agent) | Reads a passenger's reply in their own words and picks one action from a fixed list. |
| **Plain code** | Owns everything that must never depend on a model: the queue, the seats, what each passenger is owed, the messages and the scoreboard. |
| **Guard** | Every model call passes through it: a fixed list of actions, a 10-second limit, daily caps, and plain rules when the model fails. |

People can lie to a chatbot, so **place in the queue comes from the airline's records, never from what a passenger
says.** Words can move someone back or sideways, never forward. A claim that would jump the queue is flagged for a
person to check.

More: [docs/architecture.md](docs/architecture.md).

## Limits

- **One disruption, invented data.** One replay of a cloud outage that grounds 8 flights and 1,188 passengers.
- **Faked around the edges.** The booking system, the other airlines' seats and the compensation amounts are
  stand-ins. No real message is sent; they show only on the phone view.
- **The Investigator has an easy job today.** The replay's updates state most facts in plain words, so it reads more
  than it investigates.
- **Designed, not built.** A third agent, the Strategist, that tests restart plans before choosing one; an approval
  screen for the duty manager; a second replay where every airline stops.
- **Nothing is stored.** The run, the log and the caps live in memory and reset when the app restarts.

The full list is in [docs/results.md](docs/results.md).

## Run it

Java 21 is needed. The app answers at http://localhost:8080.

```sh
./mvnw spring-boot:run                                              # recorded mode: saved answers, no model calls
LIFEBOAT_MODE=live FIREWORKS_API_KEY=... ./mvnw spring-boot:run     # live mode: Fireworks, model "auto"
./mvnw verify                                                       # the tests
```

Modes, variables, the model and the caps: [docs/running.md](docs/running.md).

## How it was built

Built in two days for the Fireworks Ultra-fast Buildathon, with Claude Code running through Fireworks Nexus. AI
assistance was material, and this is who did what:

| Who | What |
|---|---|
| Open models through Nexus (DeepSeek V4.1 Flash, with GLM 5.3) | Wrote the code and the tests, one small slice per pull request |
| Claude Sonnet 5.5 | Reviewed each slice's code |
| Claude Fable 5.2, in a second session | Checked each pull request in a browser, deployed it, and wrote this README and its diagram |
| A person | Chose the architecture from the options laid out, read each explanation, and merged every pull request |

The decisions are in [docs/adr/](docs/adr/), the plan in [docs/scope.md](docs/scope.md) and the original brief in
[docs/brief.md](docs/brief.md).
