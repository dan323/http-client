package com.dan323.httpclient.core.application

/**
 * What leaving parts of a Bruno collection out means for a run of it (`convert-bruno` only warns).
 * [sentDifferently] are the parts without which a request is not what Bruno would send; [checksNotRun] those that only
 * check the response. [sets] are the variables a left-out block can set for later requests, and [setsUnknown] is true
 * when a script can set variables whose names cannot be told from its text.
 */
data class BrunoLosses(
    val sentDifferently: List<String> = emptyList(),
    val checksNotRun: List<String> = emptyList(),
    val sets: Set<String> = emptySet(),
    val setsUnknown: Boolean = false,
) {
    operator fun plus(other: BrunoLosses) = BrunoLosses(
        sentDifferently + other.sentDifferently,
        checksNotRun + other.checksNotRun,
        sets + other.sets,
        setsUnknown || other.setsUnknown,
    )

    companion object {
        private val bru = Regex("""\bbru\b""")
        private val read = Regex("""\.(?:(?:get|has|is)[A-Za-z]*|sleep|cwd|interpolate)\s*\(""")
        private val set = Regex("""\.(?:setVar|setEnvVar)\s*\(\s*(?:"([^"\\\r\n]*)"|'([^'\\\r\n]*)')\s*,""")
        private val opaque = Regex("""\b(?:require|eval|Function|globalThis|constructor|this|window)\b|\\u""")

        /**
         * The variables [script] can set. Only its text is looked at, so the answer errs on the side of "unknown":
         * any use of `bru` other than a read and `setVar` / `setEnvVar` with a literal name, `require`, `eval`, `Function`,
         * `globalThis`, `constructor`, `this`, `window` and a `\u` escape (any of which can reach `bru` under another
         * spelling) make it so, also in a comment or a string.
         */
        fun ofScript(script: String): BrunoLosses {
            val names = mutableSetOf<String>()
            var unknown = opaque.containsMatchIn(script)
            for (use in bru.findAll(script)) {
                // matched in place: copying the rest of the script for every use would be quadratic
                val after = use.range.last + 1
                if (read.matchesAt(script, after)) continue
                val name = set.matchAt(script, after)?.let { it.groups[1] ?: it.groups[2] }?.value
                if (name == null) unknown = true else names += name
            }
            return BrunoLosses(sets = names, setsUnknown = unknown)
        }
    }
}
