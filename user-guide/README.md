# user-guide

Everything about the user guide, published at <https://dan323.github.io/http-client/>. Build-only (not shipped, not in the coverage report).

```
user-guide/
  site/              the guide itself: Markdown pages, _config.yml, assets/ (Jekyll builds it; nothing else does)
  src/main/kotlin/   the generators that write the screenshots and transcripts into site/
  check-links.sh     the link check
```

**How it fits together.** You write the pages in `site/`. The generators write their output into `site/` too, and it is committed, because the Pages workflow ([pages.yml](../.github/workflows/pages.yml)) runs only the link check and Jekyll on `site/`, not Gradle: what is committed is what is published. That build is one reusable workflow, [guide-build.yml](../.github/workflows/guide-build.yml), which the *Guide check* runs on pull requests as well, so a pull request checks the same build that is deployed. The *Guide check* also makes sure the committed output is still what the generators would produce today.

Every picture and every piece of command output in the guide is either generated here or listed in the plugin checklist below with the IDE version it was taken with. No undocumented hand-made image.

| Task / file                            | What it does                                                                     |
|----------------------------------------|----------------------------------------------------------------------------------|
| `./gradlew :user-guide:desktopScreenshots` | renders the desktop app into `site/assets/desktop/*.png`                     |
| `./gradlew :user-guide:cliTranscripts`     | fills the `httpc` transcripts in `site/cli.md`                                |
| `./gradlew :user-guide:checkLinks`     | runs `check-links.sh`: checks the guide's links into the repository, between pages and to its images (needs bash) |

The *Guide check* workflow ([guide-check.yml](../.github/workflows/guide-check.yml)) runs the link check and the Jekyll build (through `guide-build.yml`) and both generators on Linux in pull requests that touch the guide, this module, or what the generated parts show (the desktop app, the CLI, the samples and the modules they use). Its `guide` job fails when a link is broken or Jekyll fails. Its `generated` job fails when the generated files differ from the committed ones, and only then uploads the regenerated files as the `guide-assets` artifact.

## Hosting and versions

- A small Jekyll site (theme `minima`, configured in `site/_config.yml`), published to GitHub Pages by [pages.yml](../.github/workflows/pages.yml). Publishing needs a one-time setting by a repository admin: *Settings > Pages > Build and deployment > Source: GitHub Actions*.
- The guides are tutorials. The reference stays in [features.md](../docs/features.md); the guides link to it instead of copying it.
- The desktop app, the plugin and `httpc --help` link to the guide through a `GUIDE_URL` constant (`desktop/.../App.kt`, `intellij-plugin/.../Guide.kt`, `cli/.../Main.kt`). Check that the links work before each release.
- The site documents the latest release; a page names the version it was written for where behavior changed. If old versions need their own docs, add versioned folders then (MkDocs `mike` is the usual tool, but it would add Python to a repository that needs only the JDK).

## Desktop screenshots

`DesktopScreenshots.kt` renders the real composables headless (`runDesktopComposeUiTest`, outside any test) with everything that could change fixed: `samples/assertions.http` open, 1280×800, light theme, and canned responses (a fixed body and a 12 ms duration) through the `SessionFactory` it gives `DesktopRunner`. The images change only when the UI does.

- **Linux only.** Fonts differ between systems, so images made on macOS or Windows never match the committed ones. When the check fails after a UI change, take the new images from the run's `guide-assets` artifact and commit them.
- **A new scene:** add a function to `DesktopScreenshots`, call it from `main`, reference the PNG from the page as `{{ '/assets/desktop/NAME.png' | relative_url }}` (the link check fails on a missing file), and commit the image from the artifact.
- Keep each image under about 150 KB.

## Command-line transcripts

`CliTranscripts.kt` fills every block of this form in `site/cli.md`:

````
<!-- transcript: httpc assertions.http --env dev -->
```
```
<!-- /transcript -->
````

It runs the command in a copy of `samples/` against the mock server (`--list` and `--check` send nothing and run without it) and writes what `httpc` prints (standard output and error, in order, and the exit code when it is not 0) between the markers, inside `{% raw %}` … `{% endraw %}` so that Jekyll leaves the `{{variables}}` in it alone. The mock server's port is shown as `localhost:8080` (as in `samples/http-client.env.json`), the JDK version in the echoed `User-Agent` as `21`, timings as `12 ms` and `0.1s`, and dates as one fixed date; the `content-length` of a response is adjusted to its shown body. Avoid samples with random values (`$uuid`, `$randomInt`): their output changes on every run.

The pages can be changed by any pull request, so only `httpc SAMPLE.http [OPTION...]` is run: the file is a plain name from `samples/`, and the options are `--env`, `--request`, `--var`, `--timeout`, `--list`, `--check`, `--quiet` and `--fail-on-http-error`. Anything else (`convert-bruno`, `--output`, `--report-*`, `--allow-*`, a path) stops the task with an error.

Unlike the images, the transcripts are the same on every system, so a local `./gradlew :user-guide:cliTranscripts` gives what CI expects.

## IntelliJ plugin: by hand

The plugin cannot run headless. Its images go in `site/assets/plugin/`, and the plugin page names the IDE version they were taken with. Take every shot with the same setup:

- The setup of the current images: IntelliJ IDEA Ultimate 2026.1.5 (the version named on the plugin page), a dark theme, default editor font, nothing else open. To change the setup, retake all three shots together.
- The project is a copy of `samples/` with the mock server running (`./gradlew :mock-server:run`).

| Id                       | What to open                                                                                   | Taken with                    |
|--------------------------|------------------------------------------------------------------------------------------------|-------------------------------|
| `plugin-run-gutter.png`  | `assertions.http` in the editor, the green run icons in the gutter visible, environment `dev`  | Ultimate 2026.1.5, dark theme |
| `plugin-environment.png` | the environment picker in the editor header, open                                              | Ultimate 2026.1.5, dark theme |
| `plugin-response.png`    | **HTTP Response** tool window after running `expected-failure` with `dev` (one PASS, one FAIL) | Ultimate 2026.1.5, dark theme |

When a shot is retaken, update its row and the version on the plugin page.
