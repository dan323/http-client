# Running a Bruno collection (T35): design

Status: **agreed**; T35a is implemented, T35b is not. The choices made are in [the last section](#8-decisions).

## 1. Scope

`httpc convert-bruno` writes a collection as `.http` files. This adds running it without the conversion step:

```
httpc run <folder> [--env NAME] [--request NAME] [--list] [--allow-partial]
          [--var NAME=VALUE] [--allow-env NAME] [--allow-file-root DIR] [--timeout DURATION]
          [--fail-on-http-error] [--quiet] [--output FILE] [--report-json FILE] [--report-junit FILE]
```

`<folder>` is a collection (it has `bruno.json`) or a folder inside one. The options mean what they mean for a `.http` file. `--check` is not offered.

Two deliveries, each its own PR:

| Part | Content | Size |
|------|---------|------|
| T35a | `httpc run` for `.bru` collections | M |
| T35b | Later: the OpenCollection YAML format, for `run` and `convert-bruno` | M |

Running a folder of `.http` files with the same command is not part of this. `run` on a folder that is not in a collection is an error, so it can be added later.

## 2. How it runs

The collection is converted in memory with the converter `convert-bruno` uses, and the result goes to one `RequestSession` from `SessionFactory`. There is no second executor and no second mapping from Bruno.

- **One session** for the whole run, so cookies carry from request to request, as in Bruno.
- **File access** is confined to the collection root (`--allow-file-root` adds folders). Multipart file paths are relative to that root.
- **Nothing is written** besides `--output` and the reports: the session is created with `persistence = false`.
- **Variables** are resolved as in Bruno: request and folder over environment over collection. An environment value that refers to other variables is expanded.
- **Environments** come from `environments/NAME.bru` through an `EnvironmentLocator` adapter, chosen with `--env`. No `--env` means none. `http-client.env.json` is not read.
- **Secrets** (`vars:secret`) have no value in the collection. Pass them with `--var`, or use `{{process.env.X}}` with `--allow-env X`, which keeps the value off the command line.

## 3. Order

Inside each folder: its subfolders first, then its own requests by `seq` (then by file name). This is what Bruno's CLI does with `-r`. `httpc run` always includes subfolders; `bru run <folder>` needs `-r` for that.

Folders are ordered as Bruno's `sortByNameThenSequence` does it: by name, then each folder with a positive `seq` is put at that position (folders with the same `seq` stay together). `convert-bruno` writes one file per folder, so this order matters only to `run`.

There is no `{{name.response...}}` chaining between Bruno requests, and Bruno's own ways of passing values on (scripts, `vars:post-response`) are not converted. A request that depends on them must not be sent with an older value: see [values that are not set](#values-that-are-not-set).

## 4. What cannot be converted

`convert-bruno` leaves parts out and warns. A run must not turn that into a green result, so each left-out part is one of two kinds:

| Left out | Examples | Default | With `--allow-partial` |
|----------|----------|---------|------------------------|
| Changes what is sent | pre-request script, unsupported authentication or body type, multi-line header value | **Not sent**, counted as failed | Sent without it, warning |
| Only checks the response | `tests`, post-response script, unsupported assertion | Sent, counted as **failed** (checks not run) | Sent, judged on what did run, warning |

A script or test in `collection.bru` or `folder.bru` applies to every request below it.

This needs warnings that carry their kind, where today they are only text. Two filters exist only because `convert-bruno` writes a file (the body must read back from `.http`, the header must fit one line); a run does not apply them, except that a header value with a line break stays refused.

### Values that are not set

A block that is left out may also set a variable for later requests. Leaving it out does not make that variable undefined: the environment, the collection or a folder may still give it an older value. So the names such a block can set become **stale** for the rest of the run:

| Left-out block | Stale names |
|----------------|-------------|
| `vars:post-response` | The names it lists |
| Script or `tests` whose only uses of `bru` are reads, and `bru.setVar` or `bru.setEnvVar` with a literal name | The names it sets |
| Script or `tests` that uses `bru` in any other way, or calls `require` or `eval` | Every name, since what it sets cannot be known |

A later request that uses a stale name, directly or through another variable's value, is **not sent** and counted as failed. With `--allow-partial` it is sent with the older value, and a warning names the variable. A name given with `--var` is never stale: the user has said what to send.

## 5. Output and reports

A request is named by its folder path and name, for example `users/Get user`, in the console, `--list`, `--request` and the reports. `--request` also accepts the bare name when only one request has it.

The report formats do not change:

- One JSON report and one JUnit `testsuite`, named after the collection folder, for the whole run.
- A request that was not sent is an entry with an `error` that says why. A request with checks not run is a failed entry too.
- Exit codes stay `0`, `1`, `2`, `3`. A folder that is not in a collection, or an unknown environment, is `1` and still writes the requested report.

**History:** none. The CLI records history only for `<>` links, which Bruno requests do not have.

## 6. Code

| Module | Change |
|--------|--------|
| `core` | `BrunoConverter`: warning kinds, the names a left-out block can set, a switch for the write-only filters, folder `seq` |
| `adapters` | `BrunoCollections.read`: run order and request paths; a Bruno `EnvironmentLocator` |
| `cli` | `RunCollection.kt`; the printing and report code in `Main.kt` is shared, not copied |

Docs: `features.md`, `cli-reference.md`, the CLI guide, `CHANGELOG.md`, and `stability.md`, which should say that `run` on a collection is not yet stable: what it sends depends on a mapping that is still partial.

## 7. OpenCollection YAML (T35b, later)

Newer Bruno collections are YAML: `opencollection.yml` at the root, `folder.yml`, one `.yml` per request and `environments/NAME.yml`. Request files have `info`, `http`, `runtime` and `settings` sections ([structure reference](https://docs.usebruno.com/opencollection-yaml/structure-reference)).

- `core` takes no third-party dependency, so a YAML reader goes in `adapters` and produces the same neutral model that the `.bru` parser produces. That needs a YAML library there.
- The pages read for this design do not give the keys of the root, folder and environment files. They have to be taken from the OpenCollection JSON schema or from a sample collection first.

## 8. Decisions

1. **Partial requests:** strict by default, as in section 4; `--allow-partial` relaxes it. A CI run must not pass on checks that did not run, or send a value a script would have replaced. The cost is that a collection full of `tests` blocks fails until the flag is given.
2. **OpenCollection:** later. T35b adds a dependency and more mapping, and waits until someone needs it.
3. **Command name:** `httpc run <folder>`. The shorter `httpc <folder>` would leave no room for a different meaning of a folder later.
