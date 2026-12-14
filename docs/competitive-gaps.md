# Catching up with the competition

What this project lacks compared with Postman, Bruno, the JetBrains HTTP Client and VS Code REST Client, and what to do about it.
Source: an external review of the repository (Nov 2026, from the public docs, PRs and review threads; the reviewer did not build or run the code). All the gaps it found that could be fixed cheaply are done (see the changelog); what is left is below.
Out-of-scope decisions are also in [PLAN.md](PLAN.md) ("Later / out of scope for now").

## Positioning

Not a Postman clone: **an IDE-native, Git-native client for the JetBrains `.http` format, with one execution engine behind a CLI, a desktop app and an IntelliJ plugin.**
The same `.http` file runs in the IDE and in CI (JUnit and JSON reports, exit codes). Postman wins on cloud collaboration and breadth, Bruno on GUI polish and scripting.
We do not try to match either there; we win on plain files, no proprietary collection format and the shared engine.

| Capability                                  | This project                                   | Bruno  | Postman | JetBrains HTTP Client   |
|---------------------------------------------|------------------------------------------------|--------|---------|-------------------------|
| Plain-text, Git-friendly requests           | `.http`                                        | `.bru` | partial | `.http`                 |
| CLI and CI reports                          | yes                                            | yes    | yes     | yes (separate CLI)      |
| Assertions, chaining, environments, cookies | yes                                            | yes    | yes     | yes                     |
| Free in an open IDE (Community)             | plugin works                                   | n/a    | n/a     | paid (Ultimate)         |
| Editor intelligence                         | desktop and plugin                             | n/a    | n/a     | yes                     |
| Multipart / form bodies                     | multipart yes, urlencoded as text              | yes    | yes     | yes                     |
| Pre/post-request scripts                    | no                                             | yes    | yes     | yes (response handlers) |
| GraphQL, WebSocket, gRPC, OAuth 2           | no                                             | yes    | yes     | yes                     |
| Postman / cURL import                       | no                                             | yes    | n/a     | yes                     |
| Cloud sync, team workspaces                 | no (non-goal)                                  | paid   | yes     | no                      |

## Decisions to make (currently out of scope)

These are what Bruno / Postman users will ask for. Each needs a decision, not a ticket.

| Item                                        | Competitors        | Suggested stance                                                                                                                                                                                            |
|---------------------------------------------|--------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Postman and cURL import                     | Bruno, JetBrains   | Cheapest way to win switchers; a CLI `httpc import` that writes `.http` files. Bruno collections run with `httpc run` and convert with `httpc convert-bruno` (the OpenCollection format, T35b, is open); Postman and cURL stay a decision. |
| Pre/post-request scripts, response handlers | all                | Needs a sandboxed script engine (a third-party dependency; would live in `adapters`). Assertions + chaining cover most CI use. Defer.                                                                       |
| OAuth 2 flows, Digest auth                  | Postman, JetBrains | Defer; Basic and Bearer cover the common case.                                                                                                                                                              |
| GraphQL, WebSocket, gRPC                    | all                | Defer. They already fail loudly: a parse error naming the line (G4, done).                                                                                                                                  |
| OpenAPI-based completion, HTTP/2 settings   | JetBrains          | Later; editor intelligence (T16, T22) is done.                                                                                                                                                              |
| Cloud sync, team workspaces                 | Postman            | Non-goal: Git is the sync mechanism.                                                                                                                                                                        |

Open work is in [PLAN.md](PLAN.md). The IDE experience is the differentiator, so protocols and collaboration come after it.
