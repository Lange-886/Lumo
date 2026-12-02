package io.github.cinevault.player.data.vfs

import java.net.URLDecoder

data class ParsedStrm(
    val url: String,
    val headers: Map<String, String> = emptyMap()
)

object StrmParser {
    private val ALLOWED_SCHEMES = listOf("http://", "https://", "rtsp://", "rtmp://", "smb://")

    /**
     * Parses standard .strm content.
     * Supports:
     * - Plain URL line
     * - Comments starting with '#'
     * - Kodi pipe headers syntax: https://example.com/v.mkv|User-Agent=Foo&Referer=Bar
     */
    fun parse(content: String): ParsedStrm? {
        val rawLine = content
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { line ->
                line.isNotEmpty() &&
                    !line.startsWith("#") &&
                    ALLOWED_SCHEMES.any { scheme -> line.startsWith(scheme, ignoreCase = true) }
            } ?: return null

        val pipeIndex = rawLine.indexOf('|')
        if (pipeIndex < 0) {
            return ParsedStrm(url = rawLine)
        }

        val url = rawLine.substring(0, pipeIndex).trim()
        val headerPart = rawLine.substring(pipeIndex + 1).trim()
        val headers = LinkedHashMap<String, String>()
        headerPart.split('&').forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val key = decodeSafe(pair.substring(0, eq).trim())
                val value = decodeSafe(pair.substring(eq + 1).trim())
                if (key.isNotEmpty()) {
                    headers[key] = value
                }
            }
        }
        return ParsedStrm(url = url, headers = headers)
    }

    private fun decodeSafe(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}
