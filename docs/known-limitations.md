# Known limitations

Issues found in the R1-R13 review (all fixed or deliberately left; the history is in [../CHANGELOG.md](../CHANGELOG.md)) and
accepted for now. None blocks a release. Fix one when it starts to matter, then delete its line.
Those under [Final](#final) are decided: they stay as they are in 1.0.0 and are not open work.
Related: [competitive-gaps.md](competitive-gaps.md) (what to add), [PLAN.md](PLAN.md) (open tasks).

## Front ends

- **Plugin:** the gutter icon and the tool window have no automated tests (they need an IDE). The plugin was checked by hand on IntelliJ IDEA Ultimate 2026.3 and later in a Community install and on the 2026.1 baseline (T21; the recorded checks cover the gutter icon, the tool window and the reset on edit; deleting, moving and renaming a file, and renaming a folder, were also checked by hand).

## Final

- **Plugin: a file that changes path while one of its requests runs keeps its remembered responses.** The running session is kept (as **Reset chain** keeps it), and its text history is cleared with the rename, so if the file is edited and moved back to the same path, or later has the same path and text, the next run can reuse the old responses and a chained request such as a login is not sent again. Wait for the run to finish, then use **Reset chain**.
- **Variables inside files are not supported.** `<@ path` sends a file without `{{` unchanged and fails the request when the file holds `{{` (the check looks for two adjacent `{` bytes without decoding the file, so it assumes UTF-8 or a single-byte encoding such as ISO-8859-1: in UTF-16 a written `{{` is not recognised, and in UTF-16 and in encodings such as Shift_JIS or GBK, where a character can end in the byte of `{`, other text can fail the request); `< path` sends any file unchanged.
- **File confinement can be raced.** Someone with write access inside an allowed folder can swap a parent directory for a symlink between the check and the read. The same holds for `httpc run`, which refuses to write a report or `--output` over a `.bru` file or `bruno.json` of a collection: the check is on the path before the write, and the writer resolves it again when it writes, so a parent that is swapped in between (or a symlink the two read differently) can still be written through.
- **Public Suffix List is a snapshot.** Cookie `Domain` checks use the list bundled in `core` (2026-11-06); suffixes added later are not recognised until the file is refreshed (procedure in [design-notes.md](design-notes.md#cookie-jar)).
- **Large uploads use memory.** Multipart bodies are built in memory, file parts included: a very large upload is read completely before it is sent.
- **Report paths ignore case.** `samePath` compares file names case-insensitively within one folder, so two reports that differ only by case are rejected even on case-sensitive file systems (conservative).
- **The desktop installers are unsigned,** because signing needs paid certificates. macOS and Windows may warn on first start. The macOS DMG and Linux DEB were installed and run by hand on 0.6.0.

## Mock server (test fixture, low priority)

- It binds in the constructor instead of `start()`, and a non-numeric port argument silently falls back to 8080.
- Not looked at again: bad percent-escape handling, the default single-threaded executor with an unbounded body read, and repeated query keys as lists.

## Deliberate deviations from the JetBrains HTTP Client

Decided in the review, not bugs:

- `< path` file bodies are confined to the `.http` file's folder by default; an allowlist (`--allow-file-root`, `HTTPC_ALLOW_FILE_ROOTS`) widens it. JetBrains does not confine.
- An unknown or mistyped method (`GTE http://x`) is a parse error with the line number, not a URL.
- `> {% ... %}` response handlers are skipped with a warning, not run.
- The "(none)" environment really means none: no environment variables are used, only file variables and the built-in dynamic variables (`{{$uuid}}`, `{{$randomInt}}`, ...), and there is never a silent fallback to another environment.
