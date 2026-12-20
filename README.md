# Lifeboat

When flights stop, passengers are the last to know. Lifeboat is a small crew of AI agents that tells every passenger
what to do before they leave home, gives out the spare seats by need, and has the restart ready before the queues
form.

Lifeboat is a working name. The airline and all its data are invented, and this project has no link to any airline.

**Status:** design agreed in outline, build in progress. This page says what each part is for. It is updated as each
part is built. Online: https://lifeboat.fly.dev

## The picture

```
   THE PRETEND WORLD
   Replay: plays a disruption hour by hour      Alarm: rings when the booking system fails
                         │
                         ▼
   ┌─────────────────────────────────────────────────────────────┐
   │ 1. INVESTIGATOR (agent)   "What is going on, and how long?" │
   └─────────────────────────────────────────────────────────────┘
                         │  the five facts
                         ▼
   ┌─────────────────────────────────────────────────────────────┐
   │ 2. STRATEGIST (agent)     "What should the airline do?"     │ ⇄ Simulator
   └─────────────────────────────────────────────────────────────┘ → Duty manager approves
                         │  the chosen plan
                         ▼
   ┌─────────────────────────────────────────────────────────────┐
   │ SEAT DESK (plain code)    seats by need, what each is owed  │ ← Rulebook
   └─────────────────────────────────────────────────────────────┘
                         │  each passenger's plan
                         ▼
   ┌─────────────────────────────────────────────────────────────┐
   │ 3. CASEWORKER (agent)     "What does this passenger need?"  │ ⇄ Passenger's phone
   └─────────────────────────────────────────────────────────────┘

   Around the agents:  GUARD (plain code)
   Watching:           OPERATIONS SCREEN and SCOREBOARD
```

## The agents

The Investigator and the Caseworker are built. The Strategist and the duty manager are designed, not built.

| Agent | Its job | Why a rule can't do it |
|---|---|---|
| **Investigator** | Reads the notices, checks the booking system, the backup and other airlines, and decides what to check next from what it found. It ends with the five facts and how sure it is. | Notices are free text and every cause is different. |
| **Strategist** (designed, not built) | Tries a few plans in the simulator for a short, a medium and a long disruption, and puts forward the one that holds up in all three. | Nobody knows how long the disruption will last. |
| **Caseworker** | Tells each passenger what to do, reads their reply in their own words, looks up their options and changes their plan. | "I'm travelling with my mother in a wheelchair" fits no form. |

## Everything else

| Part | Kind | Its job |
|---|---|---|
| **Replay** | plain code | Stands in for the real world, squeezing hours into about 90 seconds. |
| **Alarm** | plain code | A circuit breaker on a fake booking system. It only wakes the Investigator. |
| **Simulator** | plain code | Plays a plan forward and counts who ends up stranded. |
| **Seat desk** | plain code | Gives out seats by need, one each, and works out what each passenger is owed. |
| **Rulebook** | a file | The compensation amounts. They are sample values, not real law. |
| **Guard** | plain code | Allows only listed actions, sets a time limit, and falls back to plain rules if a model fails. |
| **Duty manager** | a person | Designed, not built: would click to approve a cancellation or the restart order. |
| **Screens** | plain code | Show each agent's working, one passenger's phone, and the scoreboard. |

Seats and money stay in plain code on purpose, so an agent can never get a number wrong.

## The five facts

Everything Lifeboat does follows from five facts about the disruption, whatever its cause.

1. Which flights cannot go.
2. How long it will probably last, and how sure that is.
3. Whether other airlines are hit too.
4. Whether the airline's own systems are working.
5. Whether the airline is at fault, which decides what passengers are owed.

## Who goes first (proposed)

A passenger can say anything to the Caseworker, true or not. So their words never decide their place in the queue.

- **Place in the queue comes from the airline's own records:** already at the airport, an onward connection, a child
  travelling alone, booked medical or mobility help, the last flight of the day.
- **Words can move a passenger back or sideways, never forward.** "I can travel tomorrow" is accepted at once and
  frees a seat. "Not before noon" changes which seat, not the place in the queue.
- **A claim that would move a passenger forward goes to a person.** The Caseworker neither believes nor refuses it.
  It notes the claim and flags it for the duty manager.
- **The Caseworker asks who can wait**, and offers what the rulebook allows. Nobody lies in order to travel later.

## The scoreboard

The same disruption is played with and without Lifeboat. Two numbers are compared:

- passengers who travelled to the airport for a cancelled flight;
- passengers with no outcome after six hours.

The "without" side is our own model of an airline with no such tool. Its assumptions are shown beside the numbers.
Nothing here claims Lifeboat would have changed a real event.

## How it is built

Java 21 and Spring Boot, everything in memory, one web page, one container in 512 MB. The agents call open models
through Fireworks Nexus. A recorded mode plays the disruption with no model calls, so the page always works.

Replay 1's updates are in `src/main/resources/replay/replay1.json`; they are written in our own words, modelled on
the real cloud-outage reports, not copied from them. Saved model answers are in
`src/main/resources/recorded/answers.json`. To record them from the live model, with `FIREWORKS_API_KEY` in the
environment (never in a file):

```sh
LIFEBOAT_MODE=live LIFEBOAT_RECORD=true ./mvnw spring-boot:run
# in a second terminal, then wait about 90 seconds for the replay to finish:
curl -X POST http://localhost:8080/api/replay
```

More detail: [docs/brief.md](docs/brief.md).
