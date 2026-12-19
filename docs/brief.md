# Brief: Lifeboat

Lifeboat is a working name. The airline and all its data are invented, and this project has no link to any airline.

## The problem

When flights stop, passengers are the last to know.

- **14 December 2026:** a cloud storage outage took down one airline's booking and check-in systems for about six
  hours. News reports say 287 flights were cancelled and 51,264 passengers affected. Several passengers learned of
  the cancellation only at the airport, and rebooking queues ran past the ticket counters.
- **13 November 2026:** the United States stopped all departures for over four hours after a failure in the air
  traffic network. About 12,000 flights could not take off that day, and every airline restarted at once.

The causes were different. What passengers needed was the same: to be told before leaving home, to get a seat by
need and not by luck, and to know what they were owed.

## What it does

When a disruption stops flights, Lifeboat tells every passenger what to do before they leave home, gives out the
spare seats by need, and has the restart ready before the queues form.

It runs outside the airline's main systems, with its own copy of the flights, passengers and phone numbers.

## The five facts

Everything Lifeboat does follows from five facts about the disruption, whatever its cause.

1. Which flights cannot go.
2. How long it will probably last, and how sure that is.
3. Whether other airlines are hit too.
4. Whether the airline's own systems are working.
5. Whether the airline is at fault, which decides what passengers are owed.

## Requirements

1. An invented airline held in memory: about 60 flights and 9,000 passengers, made from a fixed seed.
2. An alarm: a circuit breaker on a fake booking system. When it opens, Lifeboat takes over.
3. A replay that plays a disruption's updates in order, squeezing 6 to 11 hours into about 90 seconds.
4. A fact reader: an agent reads each update and fills in the five facts. A fake model with recorded answers
   stands in for the real one in tests and in recorded mode.
5. Passenger plans: rank the passengers, find seats, hold one seat for each person, and work out what each is owed
   from a rules file. Ranking order: already at the airport, onward connection, child travelling alone, medical or
   mobility need, last flight of the day.
6. Messages: come, wait at home, or cancelled, with the time of the next update. A new message at every change.
7. Replies: a passenger answers in their own words, and the agent changes that passenger's plan.
8. A scoreboard for the same disruption with and without Lifeboat: passengers who travelled to the airport for a
   cancelled flight, and passengers with no outcome after six hours.
9. Two screens, kept live by server-sent events: operations, and one passenger's phone.
10. Limits on the agent: it picks only from a fixed list of actions, cancelling flights and the restart order need
    a click from a person, and if the model takes over 10 seconds or fails, plain rules carry on.
11. A second replay where every airline is stopped: three ready plans (early, late and next-day restart), seats
    given out before the restart, offers sent in waves. It adds two scoreboard numbers: peak booking requests per
    second at restart, and how many top-ranked passengers got a seat.
12. It runs as one container in 512 MB of memory, reads its key from the environment, and caps live model calls
    for each visitor. Recorded mode plays both replays with no model calls.

## The two replays

| | Replay 1: cloud outage | Replay 2: every airline stopped |
|---|---|---|
| Airline's own systems | Down, a backup carries a third | Working |
| Other airlines | Flying | Stopped too |
| Right plan | Keep people at home, move them to other airlines | Hold people at home, give out seats before the restart |

Same airline and same passengers in both. Only the updates and the five facts change.

## Suggested slices

Slices 2 and 3 touch different code and can be built at the same time.

1. **A skeleton you can open** (requirements 1, 12): the app, the invented airline, a page listing the flights, the
   interfaces the later slices plug into, and the container.
2. **The outage and the fact reader** (2, 3, 4, 10), after 1.
3. **Passenger plans, messages and the scoreboard numbers** (5, 6, 8), after 1.
4. **The two screens and replies** (7, 9), after 2 and 3.
5. **The second replay** (11), after 4. Cut first.

## How it is built

- Java 21 and Spring Boot, everything in memory. One web page in plain JavaScript.
- The model is called over HTTP at `https://api.fireworks.ai/inference/v1/chat/completions`, model `auto`.
- Tests sit at the planning code, where the scoreboard numbers come from. The page has no tests.

## Not built

- A database, Kafka or a front-end framework.
- Real airline, booking or payment systems. Seats on other airlines are invented data.
- Crew rosters, aircraft positions and airport slots, beyond a simple restart order.
- Real compensation law. The amounts in the rules file are sample values.
- Sign-in, accounts or anything that stores personal data.

## Rules for this repository

- Never claim Lifeboat would have saved a real airline's flights.
- The real events appear only as the reason for the project, with links to sources.
- Keys stay in a git-ignored `.env`.

## Sources

- 14 December: [Business Standard](https://www.business-standard.com/industry/aviation/microsoft-azure-outage-disrupts-indigo-287-flights-cancelled-moca-126121400517_1.html),
  [ETV Bharat](https://www.etvbharat.com/en/bharat/it-is-a-crisis-situation-we-are-in-dark-indigo-outage-leaves-flyers-stranded-as-airline-says-systems-restored-enn26121403066)
- 13 November: [FAA questions and answers](https://www.faa.gov/newsroom/nationwide-ground-stop-questions-and-answers),
  [CNN](https://www.cnn.com/2026/11/13/us/live-news/flights-ground-stop-faa)
