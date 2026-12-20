# http-client

**Run your `.http` files from the terminal, in CI and from your coding agent.** Plain-text requests with assertions, chaining and environments, in a practical subset of the JetBrains `.http` format plus assertions and chaining, with no account and no cloud.

![Request list and assertion results in the desktop app](user-guide/site/assets/desktop/assertion-results.png)

```http
# @name create-item
# @assert status == 200
# @assert body.$.json.name == "widget"
POST {{base}}/post
Content-Type: application/json

{ "name": "widget", "token": "{{$uuid}}" }

###
# @assert status == 200
GET {{base}}/get?token={{create-item.response.body.$.json.token}}
```

```
httpc requests.http --env staging --fail-on-http-error --report-junit report.xml
```

A failed assertion makes `httpc` exit with 1, so the same file that you try by hand is your CI test. Try the [smoke test](examples/smoke-test.http), or start from the [getting started](docs/getting-started.md) page.

## Why use it

- **One file, four front ends:** the command line, a desktop app, an IntelliJ plugin and an MCP server read the same `.http` files.
- **Made for CI:** assertions, chaining, JUnit and JSON reports, stable exit codes and an offline `--check` ([what is stable](docs/stability.md)).
- **Guarded for agents:** `httpc-mcp` lets Claude Code or another MCP client list, check and run requests, on your machine, with folder and host limits and private values never returned ([guide](user-guide/site/agents.md)).
- **Coming from Bruno or the JetBrains client:** `httpc run` runs a Bruno collection, `httpc convert-bruno` turns it into `.http` files, and [the differences from JetBrains](docs/jetbrains-compatibility.md) are written down.
- **Local:** nothing is sent anywhere except your requests, and there is no account. The installers are not signed (macOS and Windows may warn on first start).

## Ways to use it

- **Command line** (`httpc`): run, check and report on `.http` files, in CI too. `./gradlew :cli:run --args="requests.http --env dev"`. All options: [command line reference](docs/cli-reference.md).
- **Desktop app** (Windows, macOS, Linux): [README](desktop/README.md).
- **IntelliJ plugin** (works in Community editions): [README](intellij-plugin/README.md).
- **Coding agents**: the MCP server `httpc-mcp` and a Claude Code skill: [guide](user-guide/site/agents.md), [skill](agent-skill/README.md).

Downloads and install steps: [getting started](docs/getting-started.md).

## Build and test

Kotlin (JVM 21), Gradle. `./gradlew test` runs the tests. Coverage and mutation reports: [quality reports](docs/quality.md). Modules and layout: [architecture](docs/architecture.md); working rules: [AGENTS.md](AGENTS.md).

## Documentation

[getting started](docs/getting-started.md) · [features](docs/features.md) · [architecture](docs/architecture.md) · [what is stable](docs/stability.md) · [design notes](docs/design-notes.md) · [differences from JetBrains](docs/jetbrains-compatibility.md) · [user guide](https://dan323.github.io/http-client/) · [plan](docs/PLAN.md) · [changelog](CHANGELOG.md)

## License

[MIT](LICENSE).

This project is not affiliated with, endorsed by or sponsored by JetBrains. "JetBrains" and "IntelliJ" are trademarks of JetBrains s.r.o. and are used here only to say which file format and IDEs the project works with.
