# Three agents; everything else is plain code

Status: accepted (2026-12-19)

Lifeboat calls a model in exactly three places: the Investigator (reads updates, fills the five facts), the Strategist
(tries plans in the Simulator and puts one forward) and the Caseworker (tells each passenger what to do and reads
their reply). Ranking, seats, holds, compensation, message templates, the Simulator, the scoreboard, the Guard and the
screens are plain code. A rule can be tested and explained; a number a judge checks should never depend on a model's
mood.
