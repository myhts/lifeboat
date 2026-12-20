# Results, assumptions and limits

The numbers on the scoreboard, where they come from, and what Lifeboat does not do.

## The numbers

| In one replayed disruption | With Lifeboat | Without |
|---|---|---|
| Passengers who travelled to the airport for nothing | **16** | **922** |
| Time until every affected passenger was told what to do | **10 min** | **3 h** |
| Seats found the same day | 97 of 1,188 | 97 of 1,188 |

These are outputs of a simulation of an invented airline, not measurements from a real one. They come from a
recorded run, and the live site shows the same numbers when the replay is played.

Lifeboat cannot make seats. The 97 are seats on later flights and invented seats on other airlines, found by the
same Seat desk on both sides. What Lifeboat changes is who is told what, and when.

## What each number assumes

| Assumption | Detail |
|---|---|
| The airline is invented | About 60 flights and 9,000 passengers, generated from a fixed seed. |
| One disruption is played | A cloud outage grounds 8 flights departing between 13:00 and 15:30, affecting 1,188 passengers. Systems are down for about six hours. The cause is the cloud provider, so the airline is not at fault. |
| The updates are written by us | Modelled on a cloud-outage incident, in our own words, not copied from a real one. |
| Passengers do as they are told | They follow the message they get, and leave home two hours before the flight they are told to take. Both sides use this one rule. |
| "Without Lifeboat" is a baseline | A public notice goes out 3 hours after the start. Rebooking starts when the systems return, after six hours, in booking order. |
| "With Lifeboat" replays the run | The Investigator's five facts and the Seat desk's plans, with model answers saved from live Fireworks calls in `src/main/resources/recorded/answers.json`. |

The baseline is treated fairly: on two of the eight flights most passengers had not left home when the public notice
went out, so on the "without" side they stay at home too.

## Who goes first

Place in the queue comes from the airline's own records: already at the airport, onward connection, child travelling
alone, medical or mobility need, last flight of the day. A passenger's words can move them back or sideways, never
forward. A claim that would move them forward is flagged for the duty manager, and the plan stays as it is.

## Limits

**Designed, not built**

| Piece | What it would do | What happens today |
|---|---|---|
| Strategist (a third agent) | Try a few restart plans in the Simulator for a short, medium and long disruption, and put one forward | No plan is chosen. The Seat desk plans for the flights the Investigator reports grounded. |
| Duty manager approvals | A cancellation or restart order waits for a person's click | A reply that needs a person is flagged on screen, with the plan unchanged. There is no approval screen. |
| Second replay | A day when every airline stops | There is one replay only. |

**Faked**

| Piece | What stands in for it |
|---|---|
| Booking system | An in-memory fake whose health the replay sets, behind a Resilience4j circuit breaker. |
| Other airlines' seats | Invented seats on three invented carriers (Northwind Air, Alba Air, Solair). |
| Compensation | Sample amounts in `src/main/resources/rules/rulebook.yaml`: 220 when the airline is at fault, 0 when not. Not real law. |
| Messages | Shown only on the phone view. No SMS, WhatsApp or push is sent. |
| Storage | None. The airline, the run, the event log and the caps live in memory and reset when the app restarts. |

**The Investigator has an easy job today**

- Each update in `src/main/resources/replay/replay1.json` states most of the facts in its text: which flights are
  grounded, the expected length and how sure it is, and whose fault it is.
- Its prompt tells it to copy the grounded flights from the update and to use the length stated there.
- Its three probes return readings from the replay file too.
- So it reads and checks more than it investigates. The replay file also carries an answer key; code uses it only
  when the model fails, and a test uses it to check the saved answers.
