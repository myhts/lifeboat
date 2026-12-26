# Lifeboat

**When an airline's systems go down, the tools that warn passengers go down with them. Lifeboat stands outside,
takes over, and tells every affected passenger what to do before they leave home.** It is built for an airline's
operations team.

![Lifeboat after a replay: the agents' steps, one passenger's phone, and the scoreboard](docs/img/screen.png)

The airline, its passengers and the disruption are invented. Lifeboat is a working name with no link to any airline.

## Why it exists

Two days in late 2026 are the reason (sources in [docs/brief.md](docs/brief.md)):

- **14 December.** A cloud storage outage took down one airline's booking and check-in systems for about six hours.
  News reports say 287 flights were cancelled and 51,264 passengers affected. Several learned of the cancellation
  only at the airport.
- **13 November.** The United States stopped all departures for over four hours. About 12,000 flights could not take
  off, and every airline restarted at once.

Airlines already tell passengers about cancellations. On days like these, three things get in the way, and each one
is a part of Lifeboat:

| What goes wrong on the day | What Lifeboat does about it |
|---|---|
| **The warning tools go down with everything else.** The systems that know who is booked, and how to reach them, are the ones that failed. | It is built to run outside the airline's main systems, on its own copy of the day's flights, passengers and phone numbers, refreshed while those systems are healthy. An alarm notices that the booking system has stopped answering, and Lifeboat takes over from the last good copy. |
| **Nobody knows how long it will last, so nobody is told anything.** A cancellation cannot be taken back, so an airline waits to be sure, and passengers set off for the airport. | It does not wait to be sure. An AI agent reads each update as it arrives and works out how long, and how certain. "Wait at home, next update at 09:30" is right whether the outage lasts one hour or six. |
| **Thousands of people need a conversation at the same moment.** Counters and call centres take them one at a time, in the order they arrive. | A second AI agent reads every reply as it comes, in the passenger's own words. Seats go by need, from the airline's records, and a passenger who can travel tomorrow gives their seat back. |

Lifeboat would not have saved one flight on either day. It changes what the passenger lives through:

![The same morning twice: without Lifeboat 922 passengers travel to the airport for nothing; with Lifeboat, 16](docs/img/same-morning-twice.svg)

### If the systems are down, where does Lifeboat get its data?

From before they went down. Lifeboat needs only three things: today's flights, who is booked on each, and a phone
number for each passenger.

| Question | Answer |
|---|---|
| How does it get the copy? | It is refreshed every few minutes while the airline's systems are healthy. Airlines already send each flight's passenger list from the booking system to check-in and ground handling (the industry's PNL and ADL messages), so Lifeboat would be one more receiver. |
| Where is it kept? | Somewhere that does not share the main systems' fate: a different provider and a different network. |
| What happens when the alarm opens? | Lifeboat stops refreshing and works from the last good copy. |
| Is an old copy good enough? | A booking made in the last few minutes is missing. Who flies today changes little in the final hours, and a passenger Lifeboat misses is no worse off than today. |
| Is this built? | The copy is: in this demo it is the invented airline, loaded when the app starts. The refresh from a real booking system is not. |

### How is this different from an airline's chatbot?

The Caseworker on its own is a chatbot. The difference is everything that happens before a passenger types a word.

| | An airline's chatbot | Lifeboat |
|---|---|---|
| Who speaks first | The passenger has to ask | Lifeboat tells every affected passenger what to do, before anyone asks |
| When the booking system is down | It has nothing to read, so it fails with everything else | It works from its own copy |
| Who gets a seat | Each chat on its own, in the order people get through | One queue for everyone, ordered from the airline's records |
| "How long will this last?" | Repeats the status it is given | The Investigator works it out from each update, so "wait at home" goes out early |
| How it is judged | Did the answer sound right? | A number: how many passengers travelled to the airport for nothing |

On an ordinary day the airline's chatbot does more: it is wired to the real booking system, so it can rebook for
another day and refund. Lifeboat is for the day that chatbot cannot answer.

## Try it in one minute

The hosted demo was switched off on 26 December 2026, after the buildathon. It runs on your own machine with Java 21
and no key:

```sh
./mvnw spring-boot:run     # then open http://localhost:8080
```

1. Press **Start replay**. Eight hours of a disruption play in about 90 seconds.
2. Watch the left at 09:10: the booking system stops answering and Lifeboat carries on from its own copy. The
   **scoreboard** on the right fills in the same day with Lifeboat and without.
3. Type to the **Caseworker** on the passenger's phone. These three have saved model answers; other wording gets
   plain rules unless the app runs in live mode ([docs/running.md](docs/running.md)):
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
- **Only the first kind of day is built.** The day when every airline stops, like 13 November, needs seats given
  out before the restart and offers sent in waves. That is designed, not built, and so are a third agent (the
  Strategist, which tests restart plans before choosing one) and an approval screen for the duty manager.
- **What an airline would need.** A feed of its passenger lists into a copy held outside its main systems, a way to
  send messages that does not depend on them, and the same care for that personal data as for the original.
- **Nothing is stored.** The run, the log and the caps live in memory and reset when the app restarts.

The full list is in [docs/results.md](docs/results.md).

## What comes next: agents that are measured, then made better

None of this is built. So far the agents were checked by tests, by saved answers and by reading live replies one
at a time. The scoreboard is what makes the next step possible, because it turns "is the agent good?" into a number.

| Step | What is measured | What it improves |
|---|---|---|
| **Many mornings, not one** | Replay disruptions of different shapes: an outage that clears in 40 minutes, one that lasts all day, updates that contradict each other. Two scores: passengers who travelled for nothing, and passengers told to stay home whose flight went. | The Investigator's call on how long and how certain, which decides what 1,188 people are told |
| **A graded set of replies** | A few hundred passenger replies, each with the right action: real needs, false claims, anger, other languages. Two scores: the right action was picked, and nobody moved forward on their word alone (this one must be 100%). | The Caseworker, and proof that a new prompt or model is safe before passengers meet it |
| **Every flag becomes a case** | When a duty manager settles a flagged reply, the reply and the decision join the set. | Each disruption leaves the agents better tested than the last |

With those scores in place, each agent can move to the smallest and fastest model that still passes, or to one
tuned on the graded replies.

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

## Licence

All rights reserved. You may read the code and run it to evaluate it; copying it or using it elsewhere needs
written permission. See [LICENSE](LICENSE).
