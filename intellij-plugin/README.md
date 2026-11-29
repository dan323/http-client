# intellij-plugin

IntelliJ front end for the HTTP client: run JetBrains-style `.http` requests inside the IDE.
It depends only on `com.intellij.modules.platform`, so it is meant to work in Community editions too
(IntelliJ Ultimate ships its own HTTP Client).

## Features

- `.http` file type with syntax highlighting (methods, URLs, header names, `{{variables}}`, comments,
  `# @name` / `# @assert` and other directives, `###` separators, `< file` bodies).
- Green run icon in the gutter on each request line.
- **Run HTTP Request** (editor context menu, or `Ctrl+Alt+R`; see [known limitations](../docs/known-limitations.md)) runs the request at the caret,
  plus any requests it chains on (`{{login.response.body.$.token}}`). **Run All HTTP Requests** (editor context menu, or Find Action) sends every request of the file in order and reports each one; a failing request does not stop the rest, and a file without requests says so. **Show Linked HTTP Response** (editor context menu, or Find Action) shows the latest response recorded for the `<>` link of the request at the caret in the same window, without sending anything; it says so when the request has no link or nothing was recorded yet (unverified by hand in an IDE).
- **Select HTTP Environment** (the picker in the header of every `.http` editor, or the editor context menu) picks variables from the nearest
  `http-client.env.json`, searching upward from the file. The default is "(none)" (variables from the file only); a name that
  no longer exists is an error. The choice is kept per project and survives an IDE restart (stored in the project's workspace file, so it is not shared through version control); a saved name that no longer exists is reported when you run, never replaced.
- Responses of earlier requests (a login) are remembered per file and environment; any edit to the file, or deleting or moving it,
  drops them, and **Reset chain** in the tool window forgets them all. One request runs at a time.
- **HTTP Response** tool window (with the **Reset chain** and **Cancel** buttons, which have icons and tooltips; before the first run it explains how to run a request, naming the shortcut as bound in your keymap) with status, timing, assertion results (`# @assert`: a summary and a PASS/FAIL line each; unverified by hand in an IDE), headers and the body (JSON pretty-printed). A **Help** link there and in the environment header opens the plugin page of the user guide (unverified by hand in an IDE).
- **Cancel** (a button in the tool window and the title-bar action *Cancel HTTP Request*, enabled only while a request runs) stops the running request; the tool window shows `Cancelled` above the responses that had arrived, and the cancelled request is not remembered. Unverified by hand in an IDE (only the shared logic and `ClientState` have tests).
- **Problems** are underlined in `.http` editors (undefined variables, bad references, cycles, lines that do not parse), checked against the environment chosen in the header (names only, never values); `{{` opens **completion** of the names usable there, and Ctrl+click or Go to Declaration on `{{host}}` / `{{login.response...}}` goes to the `@host =` line or the `# @name login`. Unverified by hand in an IDE; the logic is tested in `view-model`.

See [../docs/features.md](../docs/features.md) for the `.http` syntax, variables and chaining.

## Build

The plugin is compiled against a locally installed IDE. Set `ideaPath` in the root `gradle.properties`
(there are macOS and Windows examples), or pass `-PideaPath=...`.

```
./gradlew :intellij-plugin:buildPlugin    # zip in intellij-plugin/build/distributions/
./gradlew :intellij-plugin:runIde         # sandbox IDE with the plugin
./gradlew :intellij-plugin:test           # lexer, ClientState (run guard, session reuse) and completion (light editor fixture) tests; needs an IDE
```

Install the zip via *Settings → Plugins → ⚙ → Install Plugin from Disk…*.

## Layout

- `HttpLanguage.kt`, `HttpLexer.kt`, `HttpParserDefinition.kt`, `HttpSyntaxHighlighter.kt` — language support.
  The PSI is flat (a sequence of tokens); request structure comes from `core`'s `HttpFileParser`.
- `RunLineMarker.kt` — gutter run icons.
- `Actions.kt` — run, run all, cancel, environment and show-linked-response actions.
- `HttpAnnotator.kt`, `HttpCompletion.kt`, `HttpGotoDeclaration.kt` — editor intelligence on top of `VariableAnalysis` and the `view-model` helpers (`analyzeFor`, `completions`/`applyCompletion`, `declarationOf`).
- `EnvironmentEditorHeader.kt` — the environment picker shown in the header of `.http` editors (an `EditorNotificationProvider`).
- `ClientState.kt` — IDE-independent state: environment choice, last report and listeners, the run guard, text-based session invalidation, on top of the shared `RunController`.
- `HttpClientService.kt` — project service wrapping `ClientState`; forgets files on VFS delete/move and closes the `SessionFactory` when the project is disposed.
- `EnvironmentItems.kt` — the picker entries for the environment choice (used by the editor header and the popup action).
- `ResponseToolWindowFactory.kt` — the response panel; JSON colouring and status/duration formatting come from the shared `view-model` module (its kotlinx-serialization is excluded from the plugin zip, the IDE provides it).
- `src/main/resources/META-INF/plugin.xml` — registrations.

The language id is `HttpClientFile` and the file type is "HTTP Client File", so they do not clash with
Ultimate's `HTTP` language, but both plugins still claim `*.http`.

## Status

Verified (T21, IntelliJ IDEA Ultimate 2026.1.5 as the build target, `since-build` 261, no `until-build`):

- `buildPlugin`, `verifyPluginStructure` and the lexer tests pass; `plugin.xml` is patched correctly.
- `runIde` starts the sandbox IDE, loads "HTTP Client (0.2.0)" and `idea.log` shows no errors or plugin
  problems from this plugin (the only warnings are unrelated Ultimate-only bundled plugins and the JetBrains
  Station socket).
- **kotlinx-serialization conflict fixed:** the IDE ships its own `kotlinx-serialization` jars, so the plugin
  distribution no longer bundles 1.9.0 (they are excluded from `runtimeClasspath` in `build.gradle.kts`; the zip
  now holds only `core`, `adapters` and the plugin jar). Kotlin stdlib is also not bundled.
  `verifyPluginProjectConfiguration` still warns about the stdlib; the suggested
  `kotlin.stdlib.default.dependency=false` is a global property that would break the other modules, so it is not set.

Verified by hand (T21) with the release zip of `0.5.0-rc1` installed from disk in IntelliJ IDEA Ultimate
2026.3 (build `IU-263.7307.200`), with Ultimate's bundled HTTP Client plugin disabled: highlighting (comments,
methods, URLs, variables), the gutter run icon, *Run HTTP Request* in the context menu, the "HTTP Response" tool
window with a pretty-printed JSON body, the environment picker (including "(none)" and the undefined-variable
error), chaining, session reuse and its reset on edit and **Reset chain**, error display, the "request already
running" balloon, and the reset of the environment choice on restart (that reset no longer happens: since T23 the choice is remembered; the new behaviour and Run All are unverified by hand). Requests also run, so the IDE's
`kotlinx-serialization` is compatible with what `adapters` was compiled against.

Known problems: the default shortcut `Ctrl+Alt+R` has not been tried in a running IDE yet
(see [known limitations](../docs/known-limitations.md)).

Not verified: a real Community install, and the 2026.1 baseline (build 261, the `since-build`) itself: the plugin
was run on 2026.3 only. It does not load in 2025.3 (build 253) by design.

The VFS listener, gutter icon and tool window are not covered by tests (they need a running IDE). The editor intelligence (underlines, completion, go to declaration) has a light-fixture test for completion only; the annotator, go to declaration and the assertion rendering in the tool window were not run in an IDE. Find usages and rename of variables do not exist.

`{{$env.NAME}}` reads nothing by default: allow names under **Settings | Tools | HTTP Client: Allowed Access**, or with `-Dhttpclient.allowEnv=NAME,NAME` (JVM option) or the environment variable `HTTPC_ALLOW_ENV=NAME,NAME`; all are merged. See [docs/features.md](../docs/features.md).

The settings page is application level: it is stored in the IDE's configuration (`httpClientAllowlists.xml`, not synced), never in a project's `.idea`, so a cloned repository cannot grant itself access. Saving it makes every open project forget its remembered responses, so the next run uses the new lists.

`< path` / `<@ path` bodies can only be read from the `.http` file's folder. To allow more directories, add them under **Settings | Tools | HTTP Client: Allowed Access** (one per line), or set the environment variable `HTTPC_ALLOW_FILE_ROOTS=/abs/dir` before starting the IDE (or the VM option `-Dhttpclient.allowFileRoots=/abs/dir`). Roots must be absolute (a leading `~` is expanded); a bad value is shown as a configuration error in the tool window. See [docs/features.md](../docs/features.md).
