package com.newmen.btbridge.core

/** One GitHub release entry read from the Releases API. */
data class UpdateRelease(
    val versionName: String,
    val tagName: String,
    val htmlUrl: String,
    val apkUrl: String?,
    val notes: String
)

/**
 * Small, dependency-free parser for the GitHub "latest release" JSON used by the
 * in-app updater. Pure Kotlin so it can be unit-tested on the JVM.
 */
object UpdateParser {
    private val tagRegex = Regex("\"tag_name\"\\s*:\\s*\"([^\"]+)\"")
    private val htmlRegex = Regex("\"html_url\"\\s*:\\s*\"([^\"]+)\"")
    private val bodyRegex = Regex("\"body\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
    private val downloadRegex = Regex("\"browser_download_url\"\\s*:\\s*\"([^\"]+)\"")

    /** Returns null when the JSON has no usable tag_name. */
    fun parse(json: String): UpdateRelease? {
        val tag = tagRegex.find(json)?.groupValues?.get(1) ?: return null
        val version = normalizeVersion(tag)
        if (version.isEmpty()) return null
        val html = htmlRegex.find(json)?.groupValues?.get(1).orEmpty()
        val apk = downloadRegex.findAll(json)
            .map { it.groupValues[1] }
            .firstOrNull { it.endsWith(".apk", ignoreCase = true) }
        val notes = bodyRegex.find(json)?.groupValues?.get(1)?.let { unescape(it) }.orEmpty()
        return UpdateRelease(version, tag, html, apk, notes)
    }

    /** "v1.2.3" -> "1.2.3". */
    fun normalizeVersion(tag: String): String =
        tag.trim().removePrefix("v").removePrefix("V").trim()

    /** Compares dotted numeric versions such as "1.0.1" and "1.10.0". */
    fun compareVersions(a: String, b: String): Int {
        val left = parts(a)
        val right = parts(b)
        val count = maxOf(left.size, right.size)
        for (i in 0 until count) {
            val l = left.getOrElse(i) { 0 }
            val r = right.getOrElse(i) { 0 }
            if (l != r) return if (l < r) -1 else 1
        }
        return 0
    }

    /** True when [latest] is newer than [current]. */
    fun isNewer(current: String, latest: String): Boolean =
        compareVersions(latest, current) > 0

    private fun parts(version: String): List<Int> =
        normalizeVersion(version).split('.').map { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }

    private fun unescape(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                when (val next = text[i + 1]) {
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    '"' -> out.append('"')
                    '\\' -> out.append('\\')
                    'u' -> {
                        if (i + 5 < text.length) {
                            val code = text.substring(i + 2, i + 6).toIntOrNull(16)
                            if (code != null) {
                                out.append(code.toChar())
                                i += 6
                                continue
                            }
                        }
                        out.append(next)
                    }
                    else -> out.append(next)
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }
}
