---
layout: default
title: Desktop app
permalink: /desktop/
---

# Desktop app

A window for Windows, macOS and Linux with a file editor, a list of the requests in the file, an environment picker and a response viewer. It needs no IDE.

## 1. Install

1. Download the installer for your system from the [latest release](https://github.com/dan323/http-client/releases/latest): `.msi` (Windows), `.dmg` (macOS) or `.deb` (Linux).
2. Run it. The installers are not signed, so Windows or macOS may warn you the first time.
3. Start **HTTP Client**.

## 2. Open or create a file

1. Press **Open…** and pick a `.http` file, or **New…** to create one. **Recent files** lists the last ten.
2. The text of the file appears in the editor. Edit it as usual and press **Save**; a dot after the file name means unsaved changes.

The app reopens the last file, its environment and the window position the next time you start it.

![The desktop app with samples/assertions.http open: the request list on the left, the editor in the middle]({{ '/assets/desktop/request-list.png' | relative_url }})

## 3. Choose an environment

1. Open the **Environment** picker. It lists `none` and every name in the nearest `http-client.env.json`.
2. Pick one. `none` uses only the variables written in the file.

![The environment picker open, listing none, dev and httpbin]({{ '/assets/desktop/environment-picker.png' | relative_url }})

## 4. Send a request

1. Select a request in the request list (requests are shown by their `# @name`, or as "Request 1", "Request 2"…).
2. Press **Send**, or **Ctrl+Enter** (**Cmd+Enter** on macOS). The file is saved first.
3. Read the **Response**: status, time and size, then **Headers** and **Body**. Switch the body between **Pretty** and **Raw**, and use **Copy** to put it on the clipboard.
4. If the file has `# @assert` lines, each result is shown as PASS or FAIL under the status line.

   ![A response with one assertion that passed and one that failed]({{ '/assets/desktop/assertion-results.png' | relative_url }})

5. While a request runs, a small spinner shows under the request list. To stop a request that is taking too long, press **Cancel** (next to **Send**; it is enabled only while a request runs) or **Esc**. The response area shows **Cancelled** instead of an error, and results that had already arrived stay.

Errors (an undefined variable, a connection failure, a parse problem) are shown in the response area instead of a response.

## 5. Requests that depend on each other

When a request uses {% raw %}`{{login.response.body.token}}`{% endraw %}, **Send** first runs the `login` request, then yours. Responses already received are reused, so the login is not sent again the next time; the viewer marks those as "Reused earlier response (not sent again)".

- **Reset chain** forgets the remembered responses, so the next **Send** runs the whole chain again. `Chain reset` appears beside the button for a few seconds to confirm it.
- **Send all** runs every request in the file, always sending them again.

Only one run happens at a time. While it runs, editing, saving, opening and creating files are disabled.

## 6. More in the app

The app also has tabs for several files, a folder view, find and replace, problem underlines and completion inside {% raw %}`{{`{% endraw %}, an environment editor (**Edit environments**), response search and image preview, and optional run history with a comparison of two responses. Each is described in the [feature reference, desktop app](https://github.com/dan323/http-client/blob/master/docs/features.md#desktop-app).

**Help** (next to **Recent files**) opens this page in your browser. If no browser can be opened, the app shows the address instead.

## More

What the app remembers and where, and the exact behavior: [feature reference, desktop app](https://github.com/dan323/http-client/blob/master/docs/features.md#desktop-app).
