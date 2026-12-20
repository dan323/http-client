package com.dan323.httpclient.adapters

import com.dan323.httpclient.core.application.BrunoConverter
import com.dan323.httpclient.core.application.BrunoEnvironment
import com.dan323.httpclient.core.application.BrunoLosses
import com.dan323.httpclient.core.application.BrunoRequest
import com.dan323.httpclient.core.application.BrunoRunRequest
import com.dan323.httpclient.core.application.BrunoSettings
import com.dan323.httpclient.core.domain.RequestTemplate
import com.dan323.httpclient.core.port.out.EnvironmentLocator
import com.dan323.httpclient.core.port.out.EnvironmentRepository
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.text.Collator
import java.util.Locale

/**
 * The environments of a collection, `environments/NAME.bru`; [root] is the collection folder, whatever file is asked for.
 * A value that refers to other variables is not among them: [BrunoRunReader] makes it a file variable, so it is expanded.
 * The files are read once, so that one run does not mix two versions of an environment.
 */
class BrunoEnvironmentLocator(private val root: Path) : EnvironmentLocator {
    private val warnings = mutableListOf<String>()
    private val found by lazy { BrunoCollections.environments(root, warnings) }

    override fun find(httpFile: Path): EnvironmentRepository? =
        if (found.isEmpty()) null else EnvironmentRepository {
            found.map { it.environment.copy(variables = it.environment.variables.filterValues { value -> "{{" !in value }) }
        }

    internal fun environment(name: String) = found.firstOrNull { it.environment.name == name }

    /** Why `environments/NAME.bru` of the collection is not an environment; null when it is one or there is no such file. */
    fun problem(name: String): String? =
        if (environment(name) != null) null else warnings.firstOrNull { it.startsWith("environments/$name.bru:") }
}

/** The requests of a collection folder in the order Bruno runs them, and what to tell the user about reading them. */
data class BrunoRun(val requests: List<BrunoRunRequest>, val warnings: List<String>)

/** Reads a Bruno collection to run it: nothing is written, symbolic links are not followed. */
object BrunoRunReader {
    private const val MAX_FILE_BYTES = 1_000_000L

    /** The collection holding [folder]: itself or the nearest parent with `bruno.json`; null when there is none. */
    fun collectionOf(folder: Path): Path? =
        generateSequence(folder.toAbsolutePath().normalize()) { it.parent }.firstOrNull { BrunoCollections.isCollection(it) }

    /**
     * The requests of [folder] (inside the collection [root]) and its subfolders, with [environment] chosen: inside a
     * folder its subfolders come first, then its requests by `seq`. A request that cannot be read is in the list too,
     * as one that cannot be sent, so a run never passes over it silently.
     */
    fun read(
        root: Path,
        folder: Path,
        environment: String?,
        environments: BrunoEnvironmentLocator = BrunoEnvironmentLocator(root),
    ): BrunoRun {
        val top = root.toAbsolutePath().normalize()
        val wanted = top.relativize(folder.toAbsolutePath().normalize()).joinToString("/") { it.toString() }
        val warnings = mutableListOf<String>()
        val chosen = environment?.let(environments::environment)
        chosen?.let { env ->
            val shown = "environments/${env.environment.name}.bru"
            warnings += env.warnings.map { "$shown: $it" }
            if (env.secrets.isNotEmpty()) warnings += "$shown: secret values are not in the collection; give ${env.secrets.joinToString(", ")} with --var"
        }
        val requests = mutableListOf<BrunoRunRequest>()

        fun text(file: Path): String? = if (Files.size(file) > MAX_FILE_BYTES) null else BrunoCollections.readText(file)

        fun settings(file: Path, shown: String, inherited: BrunoSettings, adjust: (BrunoSettings) -> BrunoSettings = { it }): BrunoSettings {
            if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) return inherited.then(adjust(BrunoSettings()))
            val content = if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) text(file) else null
            if (content == null) {
                val reason = "$shown cannot be read (a link, too large or not UTF-8)"
                warnings += reason
                return inherited.then(adjust(BrunoSettings(losses = BrunoLosses(sentDifferently = listOf(reason), setsUnknown = true))))
            }
            val own = BrunoConverter.settings(content)
            warnings += own.warnings.map { "$shown: $it" }
            return inherited.then(adjust(own))
        }

        /** Collection variables rank below the environment; its values that refer to others are expanded, as Bruno does. */
        fun withEnvironment(collection: BrunoSettings): BrunoSettings {
            val env = chosen ?: return collection
            val names = env.environment.variables.keys + env.secrets + env.omitted
            val references = env.environment.variables.filterValues { "{{" in it }
            val dropped = env.omitted.map { "the environment's variable '$it' is not converted" }
            return collection.copy(
                variables = collection.variables.filterKeys { it !in names } + references,
                losses = collection.losses + BrunoLosses(sentDifferently = dropped),
            )
        }

        fun walk(dir: Path, relative: String, inherited: BrunoSettings) {
            val entries = Files.list(dir).use { it.toList() }.sortedBy { it.fileName.toString() }
            val folders = mutableListOf<Pair<Path, Int?>>()
            val found = mutableListOf<BrunoRunRequest>()
            val sequences = mutableMapOf<BrunoRunRequest, Int>()
            val taken = mutableSetOf<String>()
            fun add(name: String, request: BrunoRequest) {
                var unique = name
                var n = 2
                while (!taken.add(unique)) unique = "$name-${n++}"
                val path = if (relative.isEmpty()) unique else "$relative/$unique"
                BrunoRunRequest(path, unique, request).let { found += it; sequences[it] = request.sequence }
            }
            fun unreadable(file: String, why: String) = add(
                file.removeSuffix(".bru"),
                BrunoRequest(RequestTemplate(file, "GET", ""), 0, listOf("$why; the request is not converted"), converted = false,
                    losses = BrunoLosses(setsUnknown = true)),
            )
            for (entry in entries) {
                val name = entry.fileName.toString()
                val shown = if (relative.isEmpty()) name else "$relative/$name"
                if (Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
                    if (name == ".git" || name == "node_modules" || (relative.isEmpty() && name == "environments")) continue
                    val settingsFile = entry.resolve("folder.bru")
                    val meta = if (Files.isRegularFile(settingsFile, LinkOption.NOFOLLOW_LINKS)) text(settingsFile) else null
                    folders += entry to meta?.let(BrunoConverter::folderSequence)
                } else if (!name.endsWith(".bru") || name == "folder.bru" || name == "collection.bru") {
                    continue
                } else if (Files.isSymbolicLink(entry)) {
                    unreadable(name, "it is a symbolic link")
                } else {
                    val content = text(entry)
                    if (content == null) unreadable(name, "it is larger than $MAX_FILE_BYTES bytes or not UTF-8 text")
                    else BrunoConverter.request(content, name.removeSuffix(".bru"), inherited = inherited, forFile = false)
                        .let { add(it.name.ifEmpty { name.removeSuffix(".bru") }, it) }
                }
            }
            for ((sub, _) in ordered(folders)) {
                val name = sub.fileName.toString()
                val path = if (relative.isEmpty()) name else "$relative/$name"
                // only the folders on the way to the wanted one and below it
                if (wanted.isEmpty() || path == wanted || path.startsWith("$wanted/") || wanted.startsWith("$path/")) {
                    walk(sub, path, settings(sub.resolve("folder.bru"), "$path/folder.bru", inherited))
                }
            }
            if (wanted.isEmpty() || relative == wanted || relative.startsWith("$wanted/")) requests += found.sortedBy { sequences.getValue(it) }
        }

        walk(top, "", settings(top.resolve("collection.bru"), "collection.bru", BrunoSettings(), ::withEnvironment))
        return BrunoRun(requests, warnings)
    }

    /**
     * Bruno's folder order: by name, then each folder with a positive `seq` is put at that position (folders with the
     * same `seq` stay together).
     */
    private fun ordered(folders: List<Pair<Path, Int?>>): List<Pair<Path, Int?>> {
        val collator = Collator.getInstance(Locale.ROOT)
        val byName = folders.sortedWith { a, b -> collator.compare(a.first.fileName.toString(), b.first.fileName.toString()) }
        val (placed, rest) = byName.partition { (it.second ?: 0) > 0 }
        val result = rest.map { mutableListOf(it) }.toMutableList()
        for (folder in placed.sortedBy { it.second }) {
            val position = folder.second!! - 1
            val there = result.getOrNull(position)
            if (there != null && there.first().second == folder.second) there += folder
            else result.add(minOf(position, result.size), mutableListOf(folder))
        }
        return result.flatten()
    }
}
