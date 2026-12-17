package com.dan323.httpclient.cli

import com.dan323.httpclient.adapters.BrunoEnvironmentLocator
import com.dan323.httpclient.adapters.BrunoRunReader
import com.dan323.httpclient.adapters.DefaultTimeout
import com.dan323.httpclient.adapters.FileAccessPolicy
import com.dan323.httpclient.adapters.SessionFactory
import com.dan323.httpclient.core.application.BrunoRunPlan
import com.dan323.httpclient.core.application.BrunoRunRequest
import com.dan323.httpclient.core.application.EnvironmentChoice
import com.dan323.httpclient.core.application.RunOutcome
import com.dan323.httpclient.core.application.RunReport
import com.dan323.httpclient.core.application.UnknownEnvironmentException
import com.dan323.httpclient.core.application.resolve
import com.dan323.httpclient.core.port.out.OutputWriter
import com.dan323.httpclient.core.port.out.ReportWriter
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

internal const val RUN_USAGE = """       httpc run <folder> [--env NAME] [--request NAME|INDEX] [--list] [--allow-partial] [other options]

  run              run a Bruno collection (a folder with bruno.json) or a folder inside one, without converting
                   it first; --env NAME reads environments/NAME.bru; nothing is written besides reports and
                   --output. A request that cannot be run as Bruno would (scripts, other authentication, ...)
                   is not sent, and one whose tests cannot run counts as failed, unless --allow-partial is given"""

/** `httpc run DIR [options]`: the exit codes of a `.http` run. */
internal fun runCollection(args: List<String>, out: PrintStream, err: PrintStream, writer: ReportWriter, outputWriter: OutputWriter): Int {
    val usage = { err.println("usage:\n$RUN_USAGE\n\nGuide: $GUIDE_URL"); 2 }
    val allowPartial = "--allow-partial" in args
    val opts = parseArgs(args.filter { it != "--allow-partial" }, err)?.copy(allowPartial = allowPartial) ?: return usage()
    if (opts.check) { err.println("httpc: --check reads .http files only"); return usage() }
    return try {
        execute(opts, out, err, writer, outputWriter)
    } catch (e: Exception) {
        failWithReport(opts, err, writer, "Unexpected error: ${e.message ?: e}")
    }
}

private fun execute(opts: Options, out: PrintStream, err: PrintStream, writer: ReportWriter, outputWriter: OutputWriter): Int {
    // before anything can fail: a failure writes the reports too
    listOfNotNull(opts.reportJson, opts.reportJunit, opts.output).firstOrNull(::isCollectionFile)?.let {
        err.println("httpc: would overwrite the collection file $it")
        return 2
    }
    if (!Files.isDirectory(opts.file)) return failWithReport(opts, err, writer, "No such folder: ${opts.file}")
    val root = BrunoRunReader.collectionOf(opts.file)
        ?: return failWithReport(opts, err, writer, "${opts.file} is not in a Bruno collection (no bruno.json)")
    val environments = BrunoEnvironmentLocator(root)
    val variables = try {
        EnvironmentChoice.of(opts.env).resolve(environments, root)?.variables.orEmpty() + opts.vars
    } catch (e: UnknownEnvironmentException) {
        // the shared message speaks of http-client.env.json, which a collection does not use
        val message = opts.env?.let { environments.problem(it) }
            ?: e.message.orEmpty().replace("no http-client.env.json found", "the collection has no environments")
        return failWithReport(opts, err, writer, message)
    }

    val run = BrunoRunReader.read(root, opts.file, opts.env, environments)
    run.warnings.forEach { err.println("warning: $it") }
    if (run.requests.isEmpty()) return failWithReport(opts, err, writer, "No requests in ${opts.file}")

    if (opts.list) {
        run.requests.forEachIndexed { i, r -> out.println("${i + 1}. ${r.name}  ${r.request.template.method} ${r.request.template.url}") }
        return 0
    }

    val selected = select(run.requests, opts.request)
        ?: return failWithReport(opts, err, writer, "No such request, or several of that name: ${opts.request}")
    if (opts.output != null && selected.size != 1) {
        err.println("httpc: --output needs exactly one selected request (${selected.size} would run); pick one with --request")
        return 2
    }
    val timeout = opts.timeoutMillis ?: DefaultTimeout.load().getOrElse {
        return failWithReport(opts, err, writer, it.message ?: "Invalid default timeout")
    }
    val steps = BrunoRunPlan.plan(selected, opts.allowPartial, opts.vars.keys)

    val started = System.nanoTime()
    val outcomes = SessionFactory().use { factory ->
        // the collection root is what `< path` bodies are relative to and confined to
        val session = factory.create(
            root.resolve("bruno.json"), FileAccessPolicy(opts.allowFileRoots, FileAccessPolicy.CLI_HINT), opts.allowEnv,
            "pass --allow-env NAME", timeout, persistence = false,
        )
        steps.map { step ->
            step.warnings.forEach { err.println("warning: ${step.template.name}: $it") }
            val blocked = step.blocked
            val outcome = if (blocked != null) RunOutcome.Failure(step.template, blocked, step.template.assertions.size)
            else session.runAll(listOf(step.template), variables).single()
            printOutcome(outcome, opts, out, err, judged = true)
            step.unchecked?.let { err.println("Error: $it") }
            outcome
        }
    }
    val report = RunReport.from(outcomes, opts.failOnHttpError).let { built ->
        RunReport(built.entries.mapIndexed { i, e -> if (e.error == null) e.copy(error = steps[i].unchecked) else e })
    }
    val suite = root.fileName?.toString() ?: "httpc"
    val answer = (outcomes.first() as? RunOutcome.Success)?.response?.body
    return conclude(opts, outcomes, report, started, out, err, writer, outputWriter, answer, suite = suite)
}

/** By full path name, else by the bare name when only one request has it, else by 1-based index; all without a selector. */
private fun select(requests: List<BrunoRunRequest>, selector: String?): List<BrunoRunRequest>? {
    if (selector == null) return requests
    // a name with a `/` in it can make two full names alike
    val exact = requests.filter { it.name == selector }
    if (exact.isNotEmpty()) return exact.takeIf { it.size == 1 }
    val bare = requests.filter { it.shortName == selector }
    if (bare.isNotEmpty()) return bare.takeIf { it.size == 1 }
    return selector.toIntOrNull()?.let { requests.getOrNull(it - 1) }?.let(::listOf)
}

/** A `.bru` file or `bruno.json` in any collection, also one reached through a linked folder. */
private fun isCollectionFile(target: Path): Boolean {
    val name = target.fileName?.toString().orEmpty()
    if (!name.endsWith(".bru", ignoreCase = true) && !name.equals("bruno.json", ignoreCase = true)) return false
    return realParent(target)?.let(BrunoRunReader::collectionOf) != null
}
