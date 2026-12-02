package io.github.cinevault.player.data.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class StrmAndWebDavAndRenameTest {

    @Test
    fun `parses strm with comments and kodi pipe headers`() {
        val raw = """
            # Sample private LAN stream
            https://nas.local/media/movie.mkv|User-Agent=CineVault%2F1.0&Referer=https%3A%2F%2Fnas.local%2F
        """.trimIndent()

        val parsed = StrmParser.parse(raw)
        assertNotNull(parsed)
        assertEquals("https://nas.local/media/movie.mkv", parsed!!.url)
        assertEquals("CineVault/1.0", parsed.headers["User-Agent"])
        assertEquals("https://nas.local/", parsed.headers["Referer"])
        assertNull(StrmParser.parse("# only comments\njavascript:alert(1)"))
    }

    @Test
    fun `parses WebDAV PROPFIND multistatus XML and excludes self directory`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/dav/Movies/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/Movies/Sci-Fi/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/Movies/%E6%98%9F%E9%99%85%E7%A9%BF%E8%B6%8A.2014.4K.mkv</D:href>
                <D:propstat>
                  <D:prop>
                    <D:getcontentlength>4294967296</D:getcontentlength>
                    <D:resourcetype/>
                  </D:prop>
                </D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()

        val items = WebDavXmlParser.parseMultiStatus(xml, "/dav/Movies")
        assertEquals(2, items.size)
        assertEquals("Sci-Fi", items[0].name)
        assertEquals(true, items[0].isDirectory)
        assertEquals("星际穿越.2014.4K.mkv", items[1].name)
        assertEquals(4294967296L, items[1].size)
        assertEquals(false, items[1].isDirectory)
    }

    @Test
    fun `batch rename engine previews regex substitutions and catches collisions`() {
        val files = listOf(
            VfsFile("[Subs] Show EP01.mkv", "/Show/[Subs] Show EP01.mkv", false),
            VfsFile("[Subs] Show EP02.mkv", "/Show/[Subs] Show EP02.mkv", false)
        )
        val preview = BatchRenameEngine.preview(files, """(?i)\bEP(\d{2})\b""", "S01E$1", isRegex = true)
        assertEquals("[Subs] Show S01E01.mkv", preview[0].newName)
        assertEquals("[Subs] Show S01E02.mkv", preview[1].newName)
        assertEquals(true, preview[0].changed)
        assertNull(preview[0].error)

        // Collision check when all names collapse to identical output
        val collision = BatchRenameEngine.preview(files, ".*", "SameName", isRegex = true)
        assertNull(collision[0].error)
        assertNotNull(collision[1].error)
    }
}
