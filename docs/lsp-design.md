# Language server (T36): design

Status: **proposed**. The choices that still need a yes are marked in [the last section](#7-decisions). T37 (the VS Code extension) comes after and is only a client of this.

## 1. Scope

A server for the Language Server Protocol over stdio, so that any LSP editor (VS Code first) gets what the IntelliJ plugin and the desktop app already have for `.http` files:

| Feature | LSP request | Built on |
|---------|-------------|----------|
| Underlines: undefined variables, bad references, cycles, lines that do not parse | `textDocument/publishDiagnostics` | `VariableAnalysis.diagnostics`, through `analyzeFor` |
| Completion inside `{{ }}` | `textDocument/completion` | `completionContext`, `VariableAnalysis.knownVariablesAt`, `completions`, `applyCompletion` |
| Go to declaration of `{{x}}` and `{{login.response...}}` | `textDocument/definition` | `declarationOf` |
| Choosing the environment | `workspace/didChangeConfiguration`, and one custom request to list names | `EnvironmentLocator` |

The server **sends nothing and runs nothing**. It is `httpc --check` while you type. Running a request stays with `httpc` (T37 calls it), so the server needs no HTTP client, no host list and no write permission.

Not in T36: find usages and rename (F18; `findUsages` already gives the answer, so it is a small later step), hover, formatting, code lenses and highlighting (see [section 6](#6-what-t37-needs-from-it)).

## 2. The protocol subset

| Message | Handling |
|---------|----------|
| `initialize` / `initialized` / `shutdown` / `exit` | capabilities: full text sync, completion (trigger character `{`), definition. Position encoding is UTF-16, the LSP default |
| `textDocument/didOpen`, `didChange`, `didClose` | the server keeps the text of each open document; sync kind is **full** |
| `workspace/didChangeConfiguration` | setting `httpc.environment` (a name, or empty for none) |
| `workspace/didChangeWatchedFiles` | the client watches `http-client.env.json` and `http-client.private.env.json`; a change re-reads them |
| `httpc/environments` (custom request) | `{ uri }` gives the environment names found for that file, so the editor can offer a picker |
| `$/cancelRequest` | ignored; every answer is quick |
| anything else | `-32601` for a request, silence for a notification |

Why full sync: the analysis reads the whole text anyway, files are small, and incremental edits would add a second place where the text can go out of step with the editor.

`SourceRange` already counts in UTF-16 chars with 0-based `line` and `column`, which is what LSP positions are, so no conversion table is needed. A `file:` URI becomes a `Path`; any other scheme (`untitled:`, a remote one) is analysed with no environment and no file lookup.

## 3. How it works

```
editor ──stdio──► LspServer ──► DocumentStore (text per URI)
                      │
                      ├─► EnvironmentNames  (EnvironmentLocator from adapters; names only)
                      └─► analyzeFor / completions / declarationOf  (view-model, pure)
```

- **Diagnostics** are computed on every change and published for that document only. If more changes have arrived while one was being analysed, the older texts are skipped: only the newest text of a document is analysed. A diagnostic carries its stable code (`undefined-variable`, ...) in `code`, `source` is `httpc`, and the message is the one the IDE shows, which never holds a variable value.
- **Unreadable environment file:** as in the IntelliJ plugin, one warning on the first line says so, and `undefined-variable` is left out, because nothing is known about those variables.
- **Completion** takes the names of the chosen environment, the file variables, the earlier requests (`login.response.`) and the dynamic variables. The edit comes from `applyCompletion` (it replaces the whole name, also the part after the caret). A dynamic variable that takes arguments, such as `$random.integer(from, to)`, is inserted as a snippet with the caret between the parentheses when the client advertises `snippetSupport` in its completion capabilities. For any other client the server sends a plain-text edit with the same name and the parentheses, and the caret stays after the inserted text, because a client that does not support snippets would show the snippet syntax literally.
- **Definition** answers with the `@x = ...` line or the `# @name x` line in the same file, or nothing for an environment or dynamic variable.
- **No environment chosen** means every non-file variable is undefined, exactly as at run time. The editor can show the choice in its status bar.

## 4. Environments

The server finds environments with the same `EnvironmentLocator` rule as every other front end (the nearest folder with `http-client.env.json` or `http-client.private.env.json`, stopping at `.git`, never above the home folder). It keeps **names only**: for each environment the set of variable names, never the values (a copy of the key set, as the IDE plugin does, so a secret cannot stay reachable). The files are looked at again when the client reports a change, and otherwise when their last-modified time differs on the next analysis, so a client that cannot watch files still sees the change.

## 5. Safety

The server reads the open documents it is given and the environment files named above. It writes nothing, opens no port, makes no request and starts no process. Output on stdout is the protocol only; logs go to stderr. A value never leaves: completion offers variable *names*, diagnostics name variables and never show values. Because it cannot send or write, it needs no safety model of its own beyond this page; a feature that would send or write does not belong in it.

## 6. What T37 needs from it

T37 is a thin client. To keep the editor code small the server could also provide, in a later step and only if T37 needs them:

- **Highlighting:** a TextMate grammar in the extension needs no server and no Java start-up, and it works before the server is running. LSP semantic tokens would reuse `HttpLineLexer` exactly as the IDE lexer does, but add a round trip per edit. Recommendation: TextMate first.
- **Run buttons:** a code lens above each request line with a command the extension handles by calling `httpc`. The lens would come from the server, so the request positions have one source.
- **A Java runtime:** the server and `httpc` are JVM programs. T37 decides between requiring one and bundling a runtime.

## 7. Decisions

1. **No LSP library.** `mcp-server` already speaks JSON-RPC over stdio with `kotlinx-serialization-json` alone, in about 150 lines. The subset above is about the same size: the `Content-Length` framing, a dispatcher, and the four request types. A library (such as lsp4j) would add Gson and a large API for a handful of messages. *Proposed: write it by hand, with tests that feed framed messages through pipes.*
2. **A new module `lsp-server`, shipped as `httpc-lsp`.** It depends on `adapters` (for the locator) and `view-model` (for the helpers) and is built like `mcp-server` (an `application` start script, a zip and a tar in the release assets, the version reported in `initialize`). *Proposed.* The other way is an `httpc lsp` subcommand of the CLI: one archive to install, but the CLI would then carry the server and its protocol code. The extension needs `httpc` for running anyway, so this is a real option; T37 can bundle either.
3. **Environment choice through `workspace/didChangeConfiguration`**, with one custom request for the list of names. LSP has no notion of an environment, and a setting is how editors store a per-workspace choice. *Proposed.*
4. **Full text sync**, as in [section 2](#2-the-protocol-subset). *Proposed.*
5. **Stability:** the server is **not** listed as stable in [stability.md](stability.md) until T37 has shipped against it.

## 8. Build order

1. The module, the framing and the dispatcher with `initialize`, `shutdown`, document sync and the version; protocol tests through pipes (several messages in one read, a message split over reads, a bad header, an unknown method, a notification before `initialize`).
2. Diagnostics with the environment choice and the unreadable-file case; tests for the choice changing, a changed environment file, and skipping an outdated text.
3. Completion and definition, with tests taken from the cases in `view-model`'s tests (the name after the caret, `{{ba|se}}`, arguments, a name defined twice).
4. The release workflow adds the `httpc-lsp` archives; README of the module; `AGENTS.md`, `docs/architecture.md` and `docs/features.md` list it; the module joins `quality-reports`.
