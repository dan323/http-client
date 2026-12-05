# User guide: what is done and the plan for the larger version

The user guide is a small Jekyll site in [`user-guide/site/`](../user-guide/site/) (home, command line, desktop app, IntelliJ plugin), published to GitHub Pages by [`.github/workflows/pages.yml`](../.github/workflows/pages.yml) when `user-guide/site/**` changes on `master`. It is plain Markdown with step lists and no screenshots. This page plans the larger setting: screenshots that stay current, a build module, and links from the interfaces. Tasks T28 to T31 in [PLAN.md](PLAN.md) track it.

## Today

- Sources: `user-guide/site/*.md` (in `docs/guide/` until T29), theme `minima`, configured in `user-guide/site/_config.yml`. No toolchain beyond the `actions/jekyll-build-pages` step.
- Publishing needs a one-time setting by a repository admin: *Settings > Pages > Build and deployment > Source: GitHub Actions*. The site is then at `https://dan323.github.io/http-client/`.
- The guides are tutorials ("how do I run my first request"). The reference stays in [features.md](features.md); the guides link to it instead of copying it.
- Pull requests that change only docs skip the build (see `ci.yml`), so a broken guide page used to be seen only when the Pages workflow ran on `master`. [`guide-check.yml`](../.github/workflows/guide-check.yml) (T28) now builds the site and checks links on pull requests that change the guide.

## Plan

### T28: build the site on pull requests and check it

- Run `jekyll build` (the same action as the deploy, without the deploy job) when the guide (now `user-guide/site/**`) changes in a pull request, and fail on a broken build.
- Check links: internal links and the GitHub links into `docs/` and `samples/`.
- Keep the check outside the required `test`/`plugin`/`quality` checks, or add a path filter so the docs-only skip in `ci.yml` is not defeated.

### T29: screenshots

Done, as planned below: the desktop images and the command-line transcripts are generated, and the plugin images were taken by hand by the checklist. The generators are in the `user-guide` module, started with T30 below; how to regenerate: [its README](../user-guide/README.md).

Principle: a screenshot is either generated from the code at every build, or it is dated and has a checklist. Never an undocumented hand-made image.

| Interface       | How                                                                                                                                                                                                                                                                                                                                                                                                                                                             | Why                                                                                           |
|-----------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------|
| Desktop app     | Generated. `:user-guide:desktopScreenshots` (`DesktopScreenshots.kt` in the `user-guide` module) renders the real `AppRoot` headless at 1280×800 in the light theme, on a copy of `samples/assertions.http`, with a `DesktopRunner` whose `SessionFactory` answers with canned httpbin-style responses (no network, fixed timing). It writes three scenes into `user-guide/site/assets/desktop/`: `request-list`, `environment-picker` and `assertion-results`. | The UI changes often (polish, env editor F17, history F13). Generated images cannot go stale. |
| Command line    | Not an image. Real output captured by running `httpc` against the mock server (`samples/`) and written as code blocks by `:user-guide:cliTranscripts`.                                                                                                                                                                                                                                                                                                          | Text is searchable, copyable and exact.                                                       |
| IntelliJ plugin | Manual. A checklist file lists each shot (id, what to open, IDE version, theme, size); images live in `user-guide/site/assets/plugin/` and each page states the IDE version they were taken with.                                                                                                                                                                                                                                                               | The plugin cannot run headless; this is the one manual part.                                  |

Decisions for T29:

- Light theme only, fixed window size, so regenerated images do not differ for no reason. Fonts are the system's, so the committed images are the ones rendered on Linux by CI.
- PNG files are committed (GitHub Pages builds from the repository), so a regeneration shows up as a diff in the pull request. The `generated` job of the *Guide check* workflow (`.github/workflows/guide-check.yml`) runs on Linux, on pull requests that change `user-guide/`, `samples/`, `desktop/` or `cli/` (sources and build file), the main sources of `core`, `adapters`, `view-model` or `mock-server`, `gradle/libs.versions.toml` or the workflow itself. It regenerates the desktop images and the transcripts in `user-guide/site/cli.md`. If they differ from the committed files, it fails and uploads the regenerated files as the `guide-assets` artifact, ready to commit. The plugin images are not checked.
- Keep each image under about 150 KB.

### T30: a `user-guide` Gradle subproject

Done: the module has `:user-guide:desktopScreenshots`, `:user-guide:cliTranscripts` and `:user-guide:checkLinks`, and the guide is built by one reusable workflow, [`guide-build.yml`](../.github/workflows/guide-build.yml) (link check, then Jekyll), which both the *Guide check* and the Pages deploy call.

Only worth adding together with T29. A build-only module like `quality-reports` (not shipped, excluded from coverage and Sonar):

- `:user-guide:desktopScreenshots` and `:user-guide:cliTranscripts` generate the assets above.
- The planned `:user-guide:site` (assembling `user-guide/site` and the generated assets into one folder) was not built: since T29 the generated assets are committed into `user-guide/site`, so that folder is already the whole site, and such a task would only copy it. What it was for, the pull-request check and the deploy building the same thing, comes from the shared `guide-build.yml` instead, which needs no Java in the deploy.
- Keep the Jekyll build for the final step. Moving to a different generator (MkDocs Material, Docusaurus) would add Python or Node to a repository that needs only the JDK today; reconsider only for search or versioned docs.

### Links from the interfaces (T31)

Done as planned: the address is `GUIDE_URL` in `desktop/.../App.kt`, `intellij-plugin/.../Guide.kt` and `cli/.../Main.kt`.

- Desktop: a *Help* button (or menu entry) that opens the guide page for the desktop app in the system browser.
- Plugin: a *Help* link on the tool window and on the environment header, using the platform's browse action.
- CLI: one line in `httpc --help` and in the usage printed on a bad argument.
- Each link goes to the page of that interface, as a constant in one place per front end, so a changed address is a one-line change. Check that the link works before each release.

### Versions

The site documents the latest release. Each page names the version it was written for where behavior changed. If old versions need their own docs, add versioned folders then (MkDocs `mike` is the usual tool and would be the reason to move generators).

## Open decisions

- Name of the Pages address (project site on `github.io/http-client` as configured, or a custom domain).
- Whether the guide should also be shipped inside the installers for offline use.
