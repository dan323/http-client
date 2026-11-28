# User guide: screenshots and transcripts

How the pictures and command output in the [user guide](guide/) are made (task T29 in [PLAN.md](PLAN.md); the reasons are in [user-guide-plan.md](user-guide-plan.md)). Each one is either generated from the code or listed in the checklist below with the IDE version it was taken with. No undocumented hand-made image.

## Desktop app: generated

`./gradlew :desktop:guideScreenshots` renders the real composables headless and writes `docs/guide/assets/desktop/*.png`. The scenes are the tests in `desktop/src/test/.../GuideScreenshots.kt`: `samples/assertions.http` open, 1280×800, light theme, with canned responses (a fixed body and a 12 ms duration), so the images change only when the UI does.

- **Linux only.** Fonts differ between systems, so images made on macOS or Windows never match the committed ones. The *Guide check* workflow regenerates them on Linux in every pull request that touches the UI, the CLI, the samples or the guide, and fails when they differ. Take the new images from that run's `guide-assets` artifact and commit them.
- **A new scene:** add a test to `GuideScreenshots`, reference the PNG from the page as `{{ '/assets/desktop/NAME.png' | relative_url }}` (the link check fails on a missing file), and commit the image from the artifact.
- Keep each image under about 150 KB.

## Command line: transcripts

`./gradlew :cli:guideTranscripts` fills every block of this form in `docs/guide/cli.md`:

````
<!-- transcript: httpc assertions.http --env dev -->
```
```
<!-- /transcript -->
````

It runs the command in a copy of `samples/` against the mock server and writes what `httpc` prints (standard output and error, in order, and the exit code when it is not 0) between the markers. The mock server's port is shown as `localhost:8080` (as in `samples/http-client.env.json`), the JDK version in the echoed `User-Agent` as `21`, timings as `12 ms` and `0.1s`, and dates as one fixed date; the `content-length` of a response is adjusted to its shown body. Avoid samples with random values (`$uuid`, `$randomInt`): their output changes on every run.

The *Guide check* workflow also regenerates the transcripts and fails when they differ. Unlike the images, they are the same on every system, so `./gradlew :cli:guideTranscripts` locally gives what CI expects.

## IntelliJ plugin: by hand

The plugin cannot run headless. Its images go in `docs/guide/assets/plugin/`, and the plugin page names the IDE version they were taken with. Take every shot with the same setup:

- IntelliJ IDEA Community, the version named on the plugin page (the oldest supported one when possible), theme **IntelliJ Light**, default editor font, IDE window 1280×800, nothing else open.
- The project is a copy of `samples/` with the mock server running (`./gradlew :mock-server:run`).

| Id                         | What to open                                                                                         | Taken with |
|----------------------------|------------------------------------------------------------------------------------------------------|------------|
| `plugin-run-gutter.png`    | `assertions.http` in the editor, the green run icons in the gutter visible, environment `dev`        | not yet    |
| `plugin-environment.png`   | the environment picker in the editor header, open                                                    | not yet    |
| `plugin-response.png`      | **HTTP Response** tool window after running `expected-failure` with `dev` (one PASS, one FAIL)       | not yet    |

When a shot is retaken, update its row and the version on the plugin page.
