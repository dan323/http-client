---
layout: default
title: IntelliJ plugin
permalink: /plugin/
---

# IntelliJ plugin

Adds `.http` files to IntelliJ IDEA (Community or Ultimate) and other IntelliJ-based IDEs: highlighting, underlined problems and completion, a run icon on each request, an environment picker and an **HTTP Response** tool window.

## 1. Install

1. Download `http-client-intellij-plugin-<version>.zip` from the [latest release](https://github.com/dan323/http-client/releases/latest). Do not unpack it.
2. In the IDE open **Settings > Plugins**, click the gear icon and choose **Install Plugin from Disk…**, then pick the zip.
3. Restart the IDE.
4. **IntelliJ IDEA Ultimate only:** also disable its bundled **HTTP Client** plugin (**Settings > Plugins > Installed**). Both plugins claim `.http` files, so keep only one.

**Updates in the IDE (optional):** open **Settings > Plugins**, click the gear icon, choose **Manage Plugin Repositories…**, click `+` and enter `https://github.com/dan323/http-client/releases/latest/download/updatePlugins.xml`. After that, a new release is offered under **Settings > Plugins > Updates** like any other plugin. The plugin is not signed, so the IDE may warn when it installs an update, and a release candidate is never offered.

This plugin is not affiliated with, endorsed by or sponsored by JetBrains.

The plugin needs IDE version 2026.1 or newer. It has been tried by hand on IntelliJ IDEA Ultimate 2026.3, a Community edition and version 2026.1. The pictures on this page were taken with IntelliJ IDEA Ultimate 2026.1.5.

## 2. Run a request

1. Open or create a file ending in `.http`. Methods, URLs, headers, variables, comments and directives such as `# @name` and `# @assert` are highlighted.
2. Click the green run icon in the gutter next to a request. The icon runs its own request wherever the caret is.

   ![samples/assertions.http in the editor, with the environment dev in the header and a green run icon next to each request]({{ '/assets/plugin/plugin-run-gutter.png' | relative_url }})

3. Or put the caret in a request, right-click and choose **Run HTTP Request**. There is no default shortcut; you can assign one in *Settings > Keymap*.
4. Before the first run the **HTTP Response** tool window explains these ways to run a request. After a run it opens at the bottom with the status, headers and body. JSON bodies are pretty-printed. If the file has `# @assert` lines, their results are listed too.

   ![The HTTP Response tool window after running expected-failure: 200 OK, one assertion passed and one failed]({{ '/assets/plugin/plugin-response.png' | relative_url }})

The file is saved before the request runs. Only one request runs at a time; starting another shows a balloon and does nothing.

## 3. Choose an environment

1. At the top of every `.http` editor there is an environment picker. Click it and choose `dev`, `prod`… (the names in the nearest `http-client.env.json`) or `(none)`.

   ![The environment picker open, listing none, dev and httpbin]({{ '/assets/plugin/plugin-environment.png' | relative_url }})

2. Or right-click in the editor and choose **Select HTTP Environment**.

The choice starts as `(none)`, is remembered per project when the IDE restarts and applies to runs from every file. If the saved environment no longer exists, running a request says so; pick another one. A request that uses a variable such as `base` fails with an undefined-variable error until you pick an environment that defines it.

## 4. Requests that depend on each other

A request that uses {% raw %}`{{login.response.body.token}}`{% endraw %} runs the `login` request first. The plugin remembers the responses so the login is not sent again. Editing a file, or deleting or moving it, drops what was remembered for it. Press **Reset chain** in the tool window to drop everything and run the chain again.

## 5. Stop a running request

While a request runs, press **Cancel** in the **HTTP Response** tool window (or the stop icon in its title bar). The window shows **Cancelled** above the responses that had already arrived. The next run sends the whole chain again.

## 6. Editor help and linked responses

Problems are underlined while you type: an undefined variable, a bad request reference or a line that does not parse. Typing {% raw %}`{{`{% endraw %} offers the variables you can use there, and Ctrl+click on a variable or a request name goes to where it is defined. The underlines follow the environment you picked. For a request with a `<> file` line, right-click inside it and choose **Show Linked HTTP Response** to see the latest response recorded for it without sending the request.

## More

The **Help** link in the **HTTP Response** tool window and in the environment header opens this page.

Behavior and limits: [feature reference, IntelliJ plugin](https://github.com/dan323/http-client/blob/master/docs/features.md#intellij-plugin) and the [plugin README](https://github.com/dan323/http-client/blob/master/intellij-plugin/README.md).
