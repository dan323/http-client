# Plan

What is still missing, the tasks that deliver it, and the order to do them in.
Done work (T1-T34, the review fixes R1-R13 and the 1.0.0 checklist) is in [../CHANGELOG.md](../CHANGELOG.md), not here.
Current state: [features.md](features.md); what differs from the JetBrains HTTP Client: [jetbrains-compatibility.md](jetbrains-compatibility.md); what was accepted as is: [known-limitations.md](known-limitations.md).

## 1. Open features

| ID  | Feature                                                                                                       | Area                | Status                                                                                                                                                                                                                  |
|-----|---------------------------------------------------------------------------------------------------------------|---------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| F18 | Plugin: find usages and rename of variables                                                                   | plugin              | open (completion, underlines and go to declaration are done)                                                                                                                                                            |
| F19 | Plugin: richer response panel                                                                                 | plugin              | partial: the panel is coloured text (status colours, JSON colouring, assertion lines) without the desktop's tree, search, save and preview                                                                              |
| F20 | Verification and release                                                                                      | all                 | partial: tests on all three OS, installers in CI, plugin and installers checked by hand; the native file dialogs are not (T25)                                                                                          |
| F23 | Bruno collections: run and convert `.bru` files and Bruno environments                                        | core, adapters, cli | partial: `httpc convert-bruno` done; running a collection directly is open (T35)                                                                                                                                        |
| F24 | VS Code: diagnostics, completion and go to definition through a language server, requests run through `httpc` | new modules         | open (T36, T37)                                                                                                                                                                                                         |
| F25 | Package managers: Homebrew tap and Scoop manifests ([packaging](../packaging/README.md))                      | release             | partial: published tap, updated by the release workflow; both Scoop installs are checked (T38)                                                                                                                          |

**Later / out of scope for now:** GraphQL, WebSocket, gRPC, full OAuth2 flows, Postman/curl import, team sync. Decisions and reasons: [competitive-gaps.md](competitive-gaps.md).

**Publishing:** winget, a Scoop bucket, the JetBrains Marketplace, a GitHub Action wrapper, an SDKMAN or Docker image: [getting-started.md](getting-started.md#not-done-yet-follow-up-options).

## 2. Tasks

Size: S ≈ 1 day, M ≈ 2 days, L ≈ 3 days (one developer working with Claude). "Needs" lists tasks that must be finished first.

| ID  | Task                                                                                                                                                                                                                                                                                                                               | Feature | Size | Needs |
|-----|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------|------|-------|
| T25 | **Desktop file dialogs:** check the native dialogs by hand. Checked by hand already: Windows MSI and plugin (0.5.0-rc1), CLI zip (0.5.0-rc1), macOS DMG and Linux DEB (0.6.0)                                                                                                                                                      | F20     | S    | –     |
| T38 | **Check the package installs:** a real `brew install` of both formulas, and the `homebrew-tap` job on the next final release (its secret is set; it has never run)                                                                                                                                                                 | F25     | S    | –     |
| T35 | **Bruno import, rest:** `httpc convert-bruno` is done; still open: run a collection directly (`httpc run collection/`: a design for multi-file runs, reports and history first) and `.bru` files in the newer OpenCollection YAML format                                                                                           | F23     | M    | –     |
| T36 | **Language server:** `.http` diagnostics, completion and go to declaration over LSP in a new module, reusing `VariableAnalysis`, `HttpLineLexer` and the `view-model` helpers                                                                                                                                                      | F24     | L    | –     |
| T37 | **VS Code extension:** a thin client of T36 (TextMate grammar or LSP semantic tokens, run through `httpc`, environment picker); needs a Java runtime or a bundled one                                                                                                                                                               | F24     | L    | T36   |

## 3. Order

T38 and T25 first (short checks of what is already released), then T35, then T36 and T37. At most 3 tasks at the same time, each in its own worktree with a PR and a review.

### Rules for every task

- Tests with the code; `./gradlew test` must stay green, and `./gradlew :quality-reports:qualityReports` must not lower the coverage floor.
- Update `docs/features.md`, `CHANGELOG.md` and the README of the module touched.
- Keep `core` free of third-party dependencies: new I/O goes behind a port in `core/port/out` with an adapter in `adapters`; front ends get their wiring from `SessionFactory` and `RunController`, not by hand.
- Commit per task (or per logical group), referencing the task ID.
