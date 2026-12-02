package io.github.cinevault.player.data.vfs

import java.io.StringReader
import java.net.URI
import java.net.URLDecoder
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

object WebDavXmlParser {

    fun parseMultiStatus(xml: String, requestBasePath: String): List<VfsFile> {
        if (xml.isBlank()) return emptyList()
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        val responseNodes = doc.getElementsByTagNameNS("*", "response")
        val normalizedBase = normalizePath(requestBasePath)
        val results = mutableListOf<VfsFile>()

        for (i in 0 until responseNodes.length) {
            val responseEl = responseNodes.item(i) as? Element ?: continue
            val hrefRaw = findFirstText(responseEl, "href") ?: continue
            val decodedPath = extractDecodedPath(hrefRaw)
            val normalizedItemPath = normalizePath(decodedPath)

            // Skip self-directory entry returned by PROPFIND Depth: 1
            if (normalizedItemPath == normalizedBase) continue

            val propEl = findFirstElement(responseEl, "prop")
            val resourceTypeEl = propEl?.let { findFirstElement(it, "resourcetype") }
            val isCollection = resourceTypeEl != null && findFirstElement(resourceTypeEl, "collection") != null
            val isDir = isCollection || hrefRaw.endsWith("/")

            val displayName = propEl?.let { findFirstText(it, "displayname") }
                ?.takeIf { it.isNotBlank() }
                ?: normalizedItemPath.trimEnd('/').substringAfterLast('/')

            if (displayName.isBlank()) continue

            val size = propEl?.let { findFirstText(it, "getcontentlength")?.toLongOrNull() } ?: 0L
            val lastModified = propEl?.let { findFirstText(it, "getlastmodified") }
                ?.let { parseHttpDate(it) } ?: 0L
            val mimeType = propEl?.let { findFirstText(it, "getcontenttype") }
                ?.takeIf { it.isNotBlank() }
                ?: MediaExtensions.mimeTypeFor(displayName)

            results += VfsFile(
                name = displayName,
                path = normalizedItemPath,
                isDirectory = isDir,
                size = size,
                modifiedAt = lastModified,
                mimeType = mimeType
            )
        }

        return results.sortedWith(compareByDescending<VfsFile> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun extractDecodedPath(href: String): String {
        val rawPath = runCatching {
            if (href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true)) {
                URI(href).rawPath ?: href
            } else {
                href
            }
        }.getOrDefault(href)
        return runCatching { URLDecoder.decode(rawPath.replace("+", "%2B"), "UTF-8") }
            .getOrDefault(rawPath)
    }

    fun normalizePath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        val withLeading = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return withLeading.replace(Regex("/+"), "/").trimEnd('/').ifEmpty { "/" }
    }

    private fun findFirstElement(parent: Element, localName: String): Element? {
        val nodes = parent.getElementsByTagNameNS("*", localName)
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) return node as Element
        }
        return null
    }

    private fun findFirstText(parent: Element, localName: String): String? =
        findFirstElement(parent, localName)?.textContent?.trim()

    private fun parseHttpDate(raw: String): Long {
        return runCatching {
            ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }.getOrElse {
            runCatching { ZonedDateTime.parse(raw).toInstant().toEpochMilli() }.getOrDefault(0L)
        }
    }
}
