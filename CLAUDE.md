## How to write to me

- Start with one sentence that says the point.
- Explain a design as one small sketch, then a table: each part, its job in plain words, why it is there.
- A question to me is one line, with your pick and its cost in one line. At most five questions at a time.
- Leave out anything I don't need in order to decide or to follow the change.

## Pipeline

Stack, commands, size and build mode: `docs/agents/stack.md`. This project is **small**: the plan is one page,
`docs/scope.md`.

- **Scope:** build only what has a row on the scope page. Anything else, however sensible, is proposed as a line
  under "Not built" and stays out until the human moves it.
- **Each slice:** `/implement scope`. **Each PR:** `/human-review <PR>`, then the human merges.
- **Traces:** a PR built in deliver mode comes with a short trace in `docs/traces/`, its command already run. Read
  them in the order `docs/traces/README.md` gives; `/pipeline:trace run` runs them all again.
- **Tiny change** (one idea, easy to redo): make it, then open a PR.
- **Not used here:** `/to-spec` and `/to-tickets`. They belong to the full size; `/setup-project size` switches.
  `/grill-with-docs` was used once, for the architecture (`docs/architecture.md`, `docs/adr/`); the plan stays one
  page.
- **Between phases:** start each command in a fresh session (`/clear`). End each phase by naming the next command.
