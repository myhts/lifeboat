# Running Lifeboat

Java 21 is needed; the Maven wrapper (`./mvnw`) is included. The app answers at http://localhost:8080.

## Two modes

| Mode | Command | What it does |
|---|---|---|
| Recorded (default) | `./mvnw spring-boot:run` | Plays saved model answers. No model calls, no key needed. The three preset replies have saved answers; any other wording falls back to plain rules. |
| Live | `LIFEBOAT_MODE=live FIREWORKS_API_KEY=... ./mvnw spring-boot:run` | Calls Fireworks for every agent step, so any reply can be typed. |

Never commit a key. `.env.example` is the template; the app reads the environment, so export the variables in your
shell.

To save new answers from the live model:

```sh
LIFEBOAT_MODE=live LIFEBOAT_RECORD=true ./mvnw spring-boot:run
# in a second terminal; the replay takes about 90 seconds:
curl -X POST http://localhost:8080/api/replay
```

Tests: `./mvnw verify`.

## Variables

| Variable | Default | What it does |
|---|---|---|
| `LIFEBOAT_MODE` | `recorded` | `live` calls the model; `recorded` plays saved answers. Recorded is also used when there is no key. |
| `FIREWORKS_API_KEY` | empty | The key for live calls. |
| `LIFEBOAT_RECORD` | `false` | `true` saves each live answer under its call label. |
| `LIFEBOAT_RECORD_FILE` | `src/main/resources/recorded/answers.json` | Where saved answers are written. |

## The model

Live calls go to Fireworks at `https://api.fireworks.ai/inference/v1/chat/completions` with model `auto`, using tool
calls. Only the Investigator and the Caseworker call a model. Seats, money, ranking, messages, the Simulator, the
scoreboard, the Guard and the screens are plain code.

## The Guard and the caps

Each model call has a 10-second limit on the wall clock, and the scenario clock pauses while it runs. Any failure,
timeout or action outside the agent's fixed list falls back to plain rules.

| Cap | Limit | After it |
|---|---|---|
| Per visitor | 20 Caseworker replies (an anonymous cookie id) | Plain rules for that visitor |
| Per day, replays | 100 live calls for the Investigator | Saved answers |
| Per day, replies | 200 live calls for the Caseworker | Saved answers where one exists, otherwise plain rules; the screen says so |

The caps are kept in memory and reset when the app restarts. Recorded mode makes no live calls and never touches
them.

## The hosted site

Until 26 December 2026 the app ran online as one container in 512 MB on Fly.io, in live mode, with the key held as
a Fly secret. That app has been deleted. `fly.toml` and the `Dockerfile` are still here, so it can be deployed again.
