# Stack card

Every pipeline stage and agent reads this file for the project's commands, pack and build mode. `/setup-project`
wrote it; edit it by hand whenever the project changes.

## Pack

- **Pack:** spring
- **Plugins:** `pipeline@kits`, `spring@kits`
- **Review checklist:** `spring@kits: .claude/skills/spring-boot/review-checklist.md`. The `code-reviewer` standards
  axis reads it.
- **Pack templates:** `spring@kits: .claude/skills/build-templates/` (Dockerfile, CI, Kustomize base and overlays,
  deploy workflow).
- A path written `<plugin>@kits: <path>` is inside that plugin's folder. `claude plugin list --json` gives the folder as
  `installPath`.

## Size

- **Size:** small
  - **small:** hours to a couple of days, one person, one source document such as a brief. The plan is one page,
    `docs/scope.md`: what the source asks for, the slices, and what is not built. `/implement scope` builds a slice.
    There is no grilling, spec or tickets, and `/setup-project` wrote only this card, the `CLAUDE.md` block and the
    scope page. The budget is on the scope page, and `/next` shows how much of it is left.
  - **full:** a product. `/grill-with-docs`, `/to-spec` and `/to-tickets`, then `/implement <ticket>`.
- **Source:** `docs/brief.md`
- **To change it:** run `/pipeline:setup-project size`. Going from small to full writes the files the small size
  left out. For a new piece of small work, run `/pipeline:setup-project scope <source>`.

## Commands

`/setup-project` ran each command once. "not set up yet" means the project doesn't have it so far. Java 21 is
installed; Maven is not: use the Maven wrapper (`./mvnw`) that slice 1 added.

| Purpose | Command |
|---|---|
| Compile or typecheck (fast) | `./mvnw -q compile` |
| One test file | `./mvnw -q test -Dtest=<TestClass>` |
| Full verify, including container tests | `./mvnw verify` (no container tests yet; the 512 MB smoke run is by hand: `docker build -t lifeboat .` then `docker run --rm --memory 512m --memory-swap 512m -p 127.0.0.1:8080:8080 lifeboat`) |
| Lint and format check | not set up yet |
| Module-boundary check | not set up yet |
| End-to-end tests | not set up yet |
| Run locally | `./mvnw spring-boot:run`, then open http://localhost:8080 |

## Migrations

- **Tool:** none: everything is in memory (`docs/brief.md`, "How it is built").
- **Rule:** never edit an applied migration. Change schemas expand → migrate → contract, so the previous version still
  runs against the new schema and a rollback stays safe.

## Build mode

- **Default:** deliver
  - **learn:** the learner writes the code; Claude teaches and reviews.
  - **build-with-me:** the implementer writes one block of at most ~60 lines; the human checks it, answers 1–2
    questions and replies OK, CHANGE, MINE or WHY.
  - **deliver:** the implementer builds the whole ticket; the automated review loop runs before the PR.
- A slice can override it: `/implement scope build-with-me`.

## Traces

- **Traces:** local

In deliver mode, `/implement` writes a short trace with every pull request, in `docs/traces/`: the path through the
changed lines, at most 8 steps, and one command that walks it, already run. `/pipeline:trace tour` puts the traces in
reading order and `/pipeline:trace run` runs them all again.

- **local:** `docs/traces/` is in `.gitignore`. The traces stay on this machine, out of the repository's history.
- **committed:** each trace goes in with its pull request.
- **To change it:** edit the line, and add `docs/traces/` to `.gitignore` or take it out.

## Review models

The model and effort each reviewer runs on in `/implement`'s automated review. `session` means whatever your session
is on, which is how every reviewer ran before this section existed.

| Reviewer | Model and effort |
|---|---|
| `code-reviewer` | sonnet, high |
| `blind-reviewer` | session |
| `security-reviewer` or `spring-security-reviewer` | session |
| `deploy-reviewer` | session |

- **What was measured** (2026-11-21, one fixture with 10 planted defects): `code-reviewer` on Sonnet at high effort
  scored the same as on Opus at high effort, for about a third less per review. It also wrote twice as many
  opinion-only findings. Every setting found all 10 defects, so the test can't show whether the bigger model finds
  harder ones. The other reviewers have not been measured.
- **`blind-reviewer`: move it off `session` only if you have to**, for example when reviews keep running into your
  plan's limit. It is the independent check on a risky change, it works without the project's checklists, and
  nothing has measured it on a smaller model.
- **To change a setting:** edit the table (`session`, or `<model>, <effort>` such as `sonnet, high` or
  `opus, medium`), or run `/pipeline:setup-project review-models` to be asked again with this note. For one review
  only, say it with the slice: `/implement scope, code-reviewer on session`.

## Protected paths

What Claude must not read in this repository: secrets, client data, personal data. Each entry is a rule in
`.claude/settings.json`, which is where it takes effect; this list records what was chosen and what it holds.

- `.env` and `.env.*` in any folder: secrets, such as `FIREWORKS_API_KEY`. `.env.example` stays readable.

- **What a rule stops:** Claude's file tools (Read, Edit, Write, Grep, Glob) and shell commands that name the file,
  such as `cat`, in this session and in every agent it starts.
- **What it doesn't stop:** a shell command that reads files without naming them, such as `grep -r` or a script.
  Claude Code's sandbox closes that, from these same rules: `"sandbox": {"enabled": true}` in a settings file, on
  macOS, Linux and WSL2 (not on Windows itself). The kit leaves that choice to you, because it has a cost and a
  limit. Inside the sandbox the project's own commands can't read these files either. On a trial with a project of
  11 services (2026-12-04), Go, Gradle, Docker and GitHub commands all failed until their cache folders, package
  hosts and local ports were allowed and `docker` and `gh` were let out of the sandbox. A command let out runs with
  full access: `docker run -v` then read a protected file. For a real seal, run Claude in a container or virtual
  machine that doesn't hold the data.
- **What was measured** (2026-12-04, Claude Code 2.1.311 on macOS, a throwaway project with invented secrets, run
  by `kit-check/verify-protected-paths.sh`): the rules refused every read through the file tools and `cat`, from
  the session and from an agent it started. `grep -r` and a one-line script read every protected file. With the
  sandbox on, those were refused as well.
- **These are the project's defaults, not a guarantee.** Anyone who can edit `.claude/settings.json` can remove a
  rule. An organisation enforces its own list through Claude Code's managed settings, and under some of its policies
  the rules in this file aren't read at all. Real client data is safest kept out of the repository.
- **To add an entry:** run `/pipeline:setup-project protected-paths`. To remove one, delete its rule from
  `.claude/settings.json` and its line from this list.

## Pull requests

- **Base branch:** main
- **Budget:** about 1,200 changed lines, not counting lockfiles, generated code or snapshots. Over budget,
  `/implement` proposes a split.
- **Checks not required:** none
  - The small size writes no CI checks. `/pipeline:setup-project size` adds them if the project grows.

## Deploy

- **Target:** Fly.io, app `lifeboat`, region London (`fly.toml`), one 512 MB shared machine. The app was
  deleted on 26 December 2026; nothing is hosted now
- **Deploy:** not in use. To host it again: `fly launch` with the existing `fly.toml`, then
  `fly deploy --ha=false --remote-only`
- **Registry:** Fly.io builds the image remotely; no registry of our own
- **Cluster and namespaces:** not used
- **Overlays:** not used
- **Smoke e2e hosts:** none
