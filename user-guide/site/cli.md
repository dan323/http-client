---
layout: default
title: Command line
permalink: /cli/
---

# Command line

`httpc` runs the requests of a `.http` file and prints each response. It is meant for terminals, scripts and CI: it can write JUnit and JSON reports and its exit code says whether the run passed.

## 1. Install

1. Download `httpc-<version>.zip` (or `.tar`) from the [latest release](https://github.com/dan323/http-client/releases/latest).
2. Unpack it: `unzip httpc-X.Y.Z.zip`.
3. Check that Java 21 or newer is installed: `java -version`.
4. Run `httpc-X.Y.Z/bin/httpc --list first.http` (on Windows `httpc-X.Y.Z\bin\httpc.bat`). Add the `bin` folder to your `PATH` to call `httpc` from anywhere.

## 2. Run a file

1. Save the request from the [home page]({{ '/' | relative_url }}) as `first.http`.
2. List what the file contains: `httpc --list first.http`.
3. Run it: `httpc first.http`.

For each request you see the status line with timing, the response headers and the body. A summary such as `1 requests, 1 passed in 0.4s` goes to the error stream, so standard output holds only response data.

With the files of [`samples/`](https://github.com/dan323/http-client/tree/master/samples) and the mock server running, it looks like this:

<!-- transcript: httpc basic.http --list -->
{% raw %}
```
$ httpc basic.http --list
1. get  GET {{base}}/get?user={{user}}
2. post-json  POST {{base}}/post
3. -  GET {{base}}/status/204
4. headers  GET {{base}}/headers
```
{% endraw %}
<!-- /transcript -->

<!-- transcript: httpc basic.http --env dev --request get -->
{% raw %}
```
$ httpc basic.http --env dev --request get
### get
HTTP 200 (12 ms)
content-length: 510
content-type: application/json
date: Sat, 28 Nov 2026 12:00:00 GMT

{
    "method": "GET",
    "url": "http://localhost:8080/get?user=alice",
    "args": {
        "user": "alice"
    },
    "headers": {
        "Accept": "application/json",
        "Connection": "Upgrade, HTTP2-Settings",
        "Content-length": "0",
        "Host": "localhost:8080",
        "Http2-settings": "AAEAAEAAAAIAAAAAAAMAAAAAAAQBAAAAAAUAAEAAAAYABgAA",
        "Upgrade": "h2c",
        "User-agent": "Java-http-client/21"
    },
    "data": "",
    "form": {},
    "files": {},
    "json": null
}
1 request, 1 passed, 0 failed in 0.1s
```
{% endraw %}
<!-- /transcript -->

## 3. Use an environment and pick requests

1. Put an `http-client.env.json` next to your file (see the [home page]({{ '/' | relative_url }})).
2. Run with an environment: `httpc api.http --env dev`. Without `--env` no environment is used.
3. Run one request and the requests it depends on: `httpc api.http --env dev --request create-order` (a name, or the 1-based position).
4. Override a variable for one run: `httpc api.http --env dev --var user=alice`.

## 4. Check responses

Add `# @assert` lines under a request. After the response each assertion is printed as `PASS ...` or `FAIL ... -- message`, followed by a total line `Assertions: N passed, M failed`.

<!-- transcript: httpc assertions.http --env dev --quiet -->
{% raw %}
```
$ httpc assertions.http --env dev --quiet
FAIL body.$.args.user == nobody -- expected body.$.args.user to equal nobody, but was alice
3 requests, 2 passed, 1 failed in 0.1s
(exit code 1)
```
{% endraw %}
<!-- /transcript -->

## 5. Check a file without sending it

`httpc api.http --check --env staging` looks for undefined variables, bad references and lines that do not parse, and sends nothing, so it needs no network. Each problem is one line, `api.http:4:7: error: Undefined variable: token [undefined-variable]`; the exit code is `1` when there is an error (or the file or environment cannot be read, which prints an `Error:` line) and `0` otherwise (warnings do not fail). Any other option, such as `--quiet`, is a usage error with exit code `2`. Only `--env` and `--var` can be added.

To let a coding agent do this for you, see [Coding agents]({{ '/agents/' | relative_url }}).

## 6. Run a Bruno collection

1. List the requests of a folder with `bruno.json`: `httpc run my-collection --list`.
2. Run them: `httpc run my-collection --env dev`. A folder inside the collection runs that folder and its subfolders.
3. A request that uses something `httpc` cannot convert, such as a script, fails and may not be sent; the message says why. Add `--allow-partial` to send what could be converted. When only a later request is refused, because it uses a value a script would have set, `--var NAME=VALUE` can give that value instead.

The full rules are in the [feature reference](https://github.com/dan323/http-client/blob/master/docs/features.md#command-line).

## 7. Use it in a script or in CI

1. Write a report: `httpc smoke.http --env staging --report-junit smoke.xml` (or `--report-json`).
2. Fail the build on HTTP errors as well: add `--fail-on-http-error`.
3. Keep the output short: add `--quiet`. Failures and the summary still appear.
4. Save one response body: `httpc api.http --request avatar --output avatar.png`.
5. Read the exit code: `0` everything passed, `1` a request or an assertion failed, `2` wrong arguments, `3` the run passed but a report could not be written.

A complete GitHub Actions job is in [Getting started](https://github.com/dan323/http-client/blob/master/docs/getting-started.md#command-line).

## More

Options that cannot be read (an unknown or repeated option, a missing value), or `httpc --help`, print the usage with a link to this page (exit code `2`). Other usage errors, such as `--output` with several requests, print only what is wrong.

All options, report formats and exit codes: [feature reference, command line](https://github.com/dan323/http-client/blob/master/docs/features.md#command-line).
