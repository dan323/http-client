# http-client

**One `.http` file: your manual request, your CI test and a safe tool for your coding agent.** Plain-text requests with assertions, chaining and environments, run from the terminal, a desktop app, IntelliJ or an MCP server. No account, no cloud.

[Install](#install) · [Quick start](#quick-start) · [Coding agents](#let-a-coding-agent-use-it) · [User guide](https://dan323.github.io/http-client/) · [All features](docs/features.md)

![Terminal recording: Claude Code runs get-order and fixes Orders.java, so the total is 105.00 instead of 50.00. In a second session, httpc refuses create-order because it is a POST](user-guide/site/assets/agent/agent-demo.gif)

*A coding agent with no shell access runs a request, fixes the bug, and is refused a write.* [Set it up](#let-a-coding-agent-use-it)

![The desktop app: a list of requests, the .http file, and a response with one passed and one failed assertion](user-guide/site/assets/desktop/assertion-results.png)

## Install

The command line, `httpc`:

```
# macOS, Linux
brew install dan323/http-client/httpc

# Windows (needs Java 21 or newer)
scoop install https://raw.githubusercontent.com/dan323/http-client/master/packaging/scoop/httpc.json
```

The desktop app, the IntelliJ plugin and plain archives are on the [releases page](https://github.com/dan323/http-client/releases/latest); steps for each are in [getting started](docs/getting-started.md). The installers are not signed, so macOS and Windows may warn on first start.

## Quick start

Save this as `requests.http`. The second request uses a value from the response of the first:

```http
@base = https://httpbin.org

# @name create-item
# @assert status == 200
# @assert body.$.json.name == "widget"
POST {{base}}/post
Content-Type: application/json

{ "name": "widget", "token": "{{$uuid}}" }

###
# @name check-item
# @assert status == 200
# @assert body.$.args.token exists
GET {{base}}/get?token={{create-item.response.body.$.json.token}}
```

Run it (without `--quiet` you also see each response):

```
$ httpc requests.http --quiet
2 requests, 2 passed, 0 failed in 1.1s
```

Change `"widget"` in the assertion to `"gadget"` and it fails, with exit code 1:

```
$ httpc requests.http --quiet
FAIL body.$.json.name == "gadget" -- expected body.$.json.name to equal gadget, but was widget
2 requests, 1 passed, 1 failed in 0.8s
```

So the file you try by hand is also your CI test. Add a JUnit report and fail on HTTP errors too:

```
httpc requests.http --fail-on-http-error --report-junit report.xml
```

Next: a [complete GitHub Actions job](docs/getting-started.md#command-line), [environments](docs/features.md#environments) such as `dev` and `staging`, and [sample files](samples/README.md), one per feature.

## Let a coding agent use it

`httpc-mcp` is an MCP server that runs on your machine. Claude Code, or another MCP client, can list, check and run the requests in the folders you name:

```
brew install dan323/http-client/httpc-mcp
claude mcp add httpc -- httpc-mcp --root /full/path/to/your/project
```

By default it only reaches your own machine and only sends `GET`, `HEAD` and `OPTIONS` requests. It goes by the method, so a service that changes data on a `GET` is not caught. You open up more when you start the server, and the agent cannot:

| To allow | Add |
|---|---|
| another host | `--allow-host api.example.com` (replaces the default, see below) |
| `POST`, `PUT`, `PATCH` and `DELETE` | `--allow-write` (you are asked before each call that sends one) |

To keep your own machine as well as the other host, list it too: `--allow-host localhost --allow-host 127.0.0.0/8 --allow-host ::1`.

A refused request says why:

```
Request refused: create-item is a POST, which changes data (allow it with --allow-write)
```

Values from your environment files are replaced by their variable name in what the agent sees (best effort). More: [guide for coding agents](https://dan323.github.io/http-client/agents/), [safety model](docs/mcp-safety-model.md), and a [skill](agent-skill/README.md) that teaches an agent the format.

## Ways to use it

All four read the same `.http` files.

| | For | How to use it |
|---|---|---|
| **Command line** (`httpc`) | terminal, scripts, CI | [guide](https://dan323.github.io/http-client/cli/) · [all options](docs/cli-reference.md) |
| **Desktop app** (Windows, macOS, Linux) | editing and sending without an IDE | [guide](https://dan323.github.io/http-client/desktop/) · [README](desktop/README.md) |
| **IntelliJ plugin** (Community editions too) | requests next to your code | [guide](https://dan323.github.io/http-client/plugin/) · [README](intellij-plugin/README.md) |
| **MCP server** (`httpc-mcp`) | coding agents | [guide](https://dan323.github.io/http-client/agents/) · [README](mcp-server/README.md) |

In IntelliJ, you run a request from the gutter and read the result beside your code:

<p>
<img src="user-guide/site/assets/plugin/plugin-run-gutter.png" width="49%" alt="A .http file in IntelliJ with an environment picker and a run icon next to each request">
<img src="user-guide/site/assets/plugin/plugin-response.png" width="49%" alt="The response in IntelliJ, with one passed and one failed assertion">
</p>

## Good to know

- **The format** is a practical subset of the JetBrains `.http` format, plus assertions and chaining. [The differences](docs/jetbrains-compatibility.md) are written down.
- **Coming from Bruno:** `httpc convert-bruno` turns a collection into `.http` files. From version 1.1.0, `httpc run` runs a collection without converting it.
- **Safe to script:** options, exit codes and report formats [stay stable](docs/stability.md) within a major version, and `--check` finds mistakes in a file without sending anything.
- **Local:** nothing is sent anywhere except your requests.

## Build and test

Kotlin (JVM 21), Gradle. `./gradlew test` runs the tests. Coverage and mutation reports: [quality reports](docs/quality.md). Modules and layout: [architecture](docs/architecture.md); working rules: [AGENTS.md](AGENTS.md).

## Documentation

[getting started](docs/getting-started.md) · [features](docs/features.md) · [architecture](docs/architecture.md) · [what is stable](docs/stability.md) · [design notes](docs/design-notes.md) · [differences from JetBrains](docs/jetbrains-compatibility.md) · [user guide](https://dan323.github.io/http-client/) · [plan](docs/PLAN.md) · [changelog](CHANGELOG.md)

## License

[MIT](LICENSE).

This project is not affiliated with, endorsed by or sponsored by JetBrains. "JetBrains" and "IntelliJ" are trademarks of JetBrains s.r.o. and are used here only to say which file format and IDEs the project works with.
