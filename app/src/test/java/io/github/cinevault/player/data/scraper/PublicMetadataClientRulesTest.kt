package io.github.cinevault.player.data.scraper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicMetadataClientRulesTest {

    @Test
    fun `strips edition and season suffixes cleanly for poster search`() {
        assertEquals(
            "紫罗兰永恒花园",
            PublicMetadataClient.stripEditionAndSeasonSuffix("紫罗兰永恒花园 剧场剪辑版")
        )
        assertEquals(
            "纸牌屋",
            PublicMetadataClient.stripSeasonFromDisplayTitle("纸牌屋（第一季）")
        )
        assertEquals(
            "House of Cards",
            PublicMetadataClient.stripSeasonFromDisplayTitle("House of Cards (Season 1)")
        )
    }

    @Test
    fun `verifies confident poster matches and rejects unrelated titles`() {
        assertTrue(
            PublicMetadataClient.isConfidentMatch(
                query = "紫罗兰永恒花园",
                queryYear = null,
                isSeries = true,
                candTitle = "紫罗兰永恒花园",
                candOriginalTitle = "ヴァイオレット・エヴァーガーデン",
                candYear = 2018
            )
        )
        assertTrue(
            PublicMetadataClient.isConfidentMatch(
                query = "纸牌屋",
                queryYear = null,
                isSeries = true,
                candTitle = "纸牌屋（第一季）",
                candOriginalTitle = "House of Cards (Season 1)",
                candYear = 2013
            )
        )
        assertTrue(
            PublicMetadataClient.isConfidentMatch(
                query = "The Irishman 爱尔兰人",
                queryYear = 2019,
                isSeries = false,
                candTitle = "爱尔兰人",
                candOriginalTitle = "The Irishman",
                candYear = 2019
            )
        )
        assertFalse(
            PublicMetadataClient.isConfidentMatch(
                query = "纸牌屋",
                queryYear = null,
                isSeries = true,
                candTitle = "千梦群岛",
                candOriginalTitle = null,
                candYear = 2023
            )
        )
        assertFalse(
            PublicMetadataClient.isConfidentMatch(
                query = "星际穿越",
                queryYear = 2014,
                isSeries = false,
                candTitle = "星际穿越",
                candOriginalTitle = null,
                candYear = 1999
            )
        )
    }
}
