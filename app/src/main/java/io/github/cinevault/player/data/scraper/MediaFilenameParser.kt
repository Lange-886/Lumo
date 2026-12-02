package io.github.cinevault.player.data.scraper

import io.github.cinevault.player.data.model.TechSpecs

data class ParsedMediaName(
    val cleanTitle: String,
    val year: Int? = null,
    val isSeries: Boolean = false,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeEnd: Int? = null,
    val isSpecialExtra: Boolean = false,
    val specialLabel: String? = null,
    val explicitTmdbId: Int? = null,
    val hasExplicitTitle: Boolean = true,
    val techSpecs: TechSpecs = TechSpecs()
) {
    val episodeLabel: String?
        get() = when {
            isSpecialExtra && !specialLabel.isNullOrBlank() -> "特典 · $specialLabel"
            isSpecialExtra && episode != null -> "特典 $episode"
            episode != null && episodeEnd != null && episodeEnd > episode -> "第 ${episode}-${episodeEnd} 集"
            episode != null -> "第 $episode 集"
            else -> null
        }
}

object MediaFilenameParser {

    private val TMDB_ID_REGEX = Regex("""[\{\[]tmdb(?:id)?[-=](\d+)[\}\]]""", RegexOption.IGNORE_CASE)

    private val SXXEXX_REGEX = Regex(
        """(?i)(?<![a-z0-9])S(\d{1,2})\s*[._\- ]?\s*E(\d{1,3})(?:\s*(?:[-~_]|至|到)\s*(?:S\d{1,2}\s*[._\- ]?\s*)?E?(\d{1,3}))?(?:v\d)?(?![a-z0-9])"""
    )

    private val X_EPISODE_REGEX = Regex(
        """(?i)(?<![a-z0-9])(\d{1,2})x(\d{2,3})(?:\s*[-~]\s*(\d{2,3}))?(?![a-z0-9p])"""
    )

    private val CN_NUM_CHARS = "0-9零一二两三四五六七八九十百"

    private val CN_SEASON_EP_REGEX = Regex(
        """第\s*([$CN_NUM_CHARS]+)\s*季\s*第?\s*([$CN_NUM_CHARS]+)(?:\s*(?:[-~_—–]|至|到)\s*第?\s*([$CN_NUM_CHARS]+))?\s*[集话話期回篇章]"""
    )

    private val CN_EP_ONLY_REGEX = Regex(
        """第\s*([$CN_NUM_CHARS]+)(?:\s*(?:[-~_—–]|至|到)\s*第?\s*([$CN_NUM_CHARS]+))?\s*[集话話期回篇章]"""
    )

    private val EP_ONLY_REGEX = Regex(
        """(?i)(?<![a-z0-9])(?:(?:EP|Ep\.?)\s*(\d{1,3})|E(\d{2,3}))(?:\s*[-~_]\s*(?:EP|Ep\.?|E)?(\d{1,3}))?(?:v\d)?(?![a-z0-9])"""
    )

    private val ANIME_DASH_EP_REGEX = Regex(
        """(?:\s+[-–—]\s+)(\d{2,3})(?:\s*[-~]\s*(\d{2,3}))?(?:v\d)?(?=\s*(?:[\[\(【]|1080|2160|720|4k|uhd|web|bd|$))""",
        RegexOption.IGNORE_CASE
    )

    private val ANIME_BRACKET_EP_REGEX = Regex(
        """[\[【](\d{2,3})(?:\s*[-~]\s*(\d{2,3}))?(?:v\d)?(?:\s*[集话話])?[\]】]"""
    )

    // BDRip Specials / OP / ED / PV / OVA / OAD / Preview tags -> routed to Season 0 ("特典") of the Series!
    private val SPECIAL_EXTRA_TAG_REGEX = Regex(
        """(?i)[\[【\(\s._\-](ncop\s*\d*[a-z]?|nced\s*\d*[a-z]?|creditless\s*(?:op|ed)\s*\d*|pv\s*\d*|sp\s*\d+|ova\s*\d*|oad\s*\d*|oav\s*\d*|special\s*\d*|extra\s*\d*|web\s*preview\s*\d*|preview\s*\d*|event\s*\d*|making\s*\d*|映像特典\s*\d*|特典\s*\d*|番外\s*\d*)[\]】\)\s._\-]"""
    )

    // Pure disc-menu / commercial / tiny sample junk files that should be ignored during library scan
    private val JUNK_CLIP_NAME_REGEX = Regex(
        """(?i)(?:[\[【\(\s._\-](?:bd\s*menu\s*\d*|menu\s*\d+|cm\s*\d+|spot\s*\d+|sample)(?:[\]】\)\s._\-]|$)|^sample[._\-\s])"""
    )

    private val EXTRAS_FOLDER_NAMES = setOf(
        "sps", "sp", "extras", "extra", "specials", "special", "bonus",
        "featurettes", "pv", "pvs", "ncop", "nced", "ova", "oad", "特典", "映像特典", "番外"
    )

    private val SEASON_FOLDER_REGEX = Regex(
        """(?i)(?:Season\s*(\d{1,2})|(?<![a-z0-9])S(\d{1,2})(?![a-z0-9e])|第\s*([$CN_NUM_CHARS]+)\s*[季部])"""
    )

    private val PURE_NUMBER_EP_REGEX = Regex(
        """^\[?(\d{1,3})(?:\s*[-~]\s*(\d{1,3}))?\]?(?:v\d)?(?:\s*[-._ ](?:1080p|2160p|720p|4k|chs|cht|中字|国语|粤语|end|完结).*)?$""",
        RegexOption.IGNORE_CASE
    )

    private val MOVIE_MULTI_PART_REGEX = Regex(
        """(?i)(?<![a-z0-9])(cd\s*[1-4]|disc\s*[1-4]|disk\s*[1-4]|dvd\s*[1-4]|part\s*[1-2]|pt\s*[1-2])(?![a-z0-9])"""
    )

    private val YEAR_REGEX = Regex("""(?<!\d)(19[2-9]\d|20[0-3]\d)(?!\d)""")

    private val NOISE_TOKEN_REGEX = Regex(
        """(?i)(?<![a-z0-9])(2160p|4k|uhd|1080p|1080i|720p|576p|480p|remux|bluray|blu-ray|bdrip|brrip|web-dl|webdl|webrip|hdtv|dvdrip|hdrip|hevc|h\.?265|x265|h\.?264|x264|avc|av1|vp9|ma10p|hi10p|10bit|8bit|hdr10\+|hdr10|hdr|dovi|dolby\.?vision|dv|dts-hd\.?ma|dts-hd|dts-x|dtsx|dts|truehd|atmos|ddp5\.?1|ddp|eac3|e-ac-3|ac3|aac|flac|opus|mp3|5\.1|7\.1|2\.0|hq|proper|repack|extended|uncut|unrated|directors\.?cut|imax|nf|amzn|dsnp|atvp|hmax|baha|bilibili|myvideo|internal|complete)(?![a-z0-9])"""
    )

    private val CN_NOISE_REGEX = Regex(
        """(国粤双语|国英双语|中英双字|中文字幕|内封中字|简繁字幕|简繁中字|简体中字|繁体中字|双语字幕|特效字幕|无水印|高码率|杜比视界|杜比全景声|蓝光原盘|未删减版|全集|完结|更至\d+集)"""
    )

    private val BRACKET_ANY_REGEX = Regex("""\[([^\]]*)\]|【([^】]*)】""")
    private val PAREN_TECH_REGEX = Regex(
        """\((?:1080p|2160p|4k|720p|hdr|hevc|x265|x264|web-dl|webrip|bluray|bdrip|chs|cht)[^)]*\)""",
        RegexOption.IGNORE_CASE
    )
    private val TECH_OR_SUBGROUP_BRACKET_CONTENT = Regex(
        """(?i)^(1080p|2160p|720p|480p|4k|uhd|hdr\d*\+?|dv|dovi|hevc|x265|x264|h\.?265|h\.?264|av1|ma10p.*|hi10p.*|aac|flac|eac3|ddp.*|truehd|dts.*|web-?dl|webrip|bdrip|bluray|remux|mp4|mkv|chs|cht|gb|big5|sc|tc|jpn|eng|简繁.*|简体.*|繁体.*|中文字幕|中英.*|双语.*|[0-9a-f]{8}|.*字幕.*|.*压制.*|.*汉化.*|.*工作室.*|ani|subsp[l]?ease|erai-raws|lilith-raws|nekomoe.*|lolihouse|vcb-studio|reinforce|moozzi2|漫猫.*|动漫国.*|喵萌.*|桜都.*|千夏.*|北宇治.*|幻樱.*|极影.*|澄空.*|诸神.*)$"""
    )

    /**
     * Filters out macOS AppleDouble `._*` 4KB ghost files, hidden dot-files, corrupt tiny stubs,
     * and BDRip disc menus / commercial spots / sample clips.
     */
    internal fun shouldSkipMediaFile(fileName: String, fileSize: Long, isStrm: Boolean): Boolean {
        val trimmed = fileName.trim()
        if (trimmed.isEmpty() || trimmed.startsWith(".")) return true // skips ._xxx.mkv (4KB macOS AppleDouble)!
        if (!isStrm && fileSize in 1L..131_071L) return true // real video is never < 128 KB
        val stem = trimmed.substringBeforeLast('.')
        if (JUNK_CLIP_NAME_REGEX.containsMatchIn(" $stem ")) return true
        return false
    }

    internal fun isExtrasFolder(folderName: String): Boolean =
        folderName.trim().lowercase() in EXTRAS_FOLDER_NAMES

    fun parse(
        fileName: String,
        parentFolder: String = "",
        grandParentFolder: String = ""
    ): ParsedMediaName {
        val stem = fileName.substringBeforeLast('.')

        val explicitTmdbId = TMDB_ID_REGEX.find(stem)?.groupValues?.get(1)?.toIntOrNull()
            ?: TMDB_ID_REGEX.find(parentFolder)?.groupValues?.get(1)?.toIntOrNull()

        val specs = extractTechSpecs(stem)
        val inExtrasSubfolder = isExtrasFolder(parentFolder)
        val folderSeason = if (inExtrasSubfolder) 0 else extractSeasonFromFolder(parentFolder)

        var season: Int? = null
        var episode: Int? = null
        var episodeEnd: Int? = null
        var isSpecialExtra = false
        var specialLabel: String? = null
        var episodeMatchIndex = -1

        SXXEXX_REGEX.find(stem)?.let { m ->
            season = m.groupValues[1].toIntOrNull()
            episode = m.groupValues[2].toIntOrNull()
            episodeEnd = m.groupValues[3].takeIf { it.isNotBlank() }?.toIntOrNull()
            isSpecialExtra = (season == 0)
            episodeMatchIndex = m.range.first
        }

        if (episode == null) {
            X_EPISODE_REGEX.find(stem)?.let { m ->
                val s = m.groupValues[1].toIntOrNull()
                val e = m.groupValues[2].toIntOrNull()
                if (s != null && e != null && s in 1..30 && e in 1..300) {
                    season = s
                    episode = e
                    episodeEnd = m.groupValues[3].takeIf { it.isNotBlank() }?.toIntOrNull()
                    episodeMatchIndex = m.range.first
                }
            }
        }

        if (episode == null) {
            CN_SEASON_EP_REGEX.find(stem)?.let { m ->
                season = parseChineseOrArabicInt(m.groupValues[1])
                episode = parseChineseOrArabicInt(m.groupValues[2])
                episodeEnd = m.groupValues[3].takeIf { it.isNotBlank() }?.let { parseChineseOrArabicInt(it) }
                episodeMatchIndex = m.range.first
            }
        }

        if (episode == null) {
            CN_EP_ONLY_REGEX.find(stem)?.let { m ->
                episode = parseChineseOrArabicInt(m.groupValues[1])
                episodeEnd = m.groupValues[2].takeIf { it.isNotBlank() }?.let { parseChineseOrArabicInt(it) }
                season = folderSeason ?: 1
                episodeMatchIndex = m.range.first
            }
        }

        // Check BDRip Specials / OP / ED / PV / OVA / SP BEFORE generic number matching so [PV01] goes to Season 0
        if (episode == null) {
            SPECIAL_EXTRA_TAG_REGEX.find(" $stem ")?.let { m ->
                val rawTag = m.groupValues[1].trim()
                val numInTag = Regex("""\d+""").find(rawTag)?.value?.toIntOrNull()
                season = 0
                episode = numInTag ?: 1
                isSpecialExtra = true
                specialLabel = rawTag.uppercase()
                episodeMatchIndex = (m.range.first - 1).coerceAtLeast(0)
            }
        }

        if (episode == null) {
            EP_ONLY_REGEX.find(stem)?.let { m ->
                val epStr = m.groupValues[1].ifBlank { m.groupValues[2] }
                episode = epStr.toIntOrNull()
                episodeEnd = m.groupValues[3].takeIf { it.isNotBlank() }?.toIntOrNull()
                season = folderSeason ?: 1
                isSpecialExtra = (season == 0)
                episodeMatchIndex = m.range.first
            }
        }

        if (episode == null) {
            ANIME_DASH_EP_REGEX.find(stem)?.let { m ->
                val epNum = m.groupValues[1].toIntOrNull()
                if (epNum != null && epNum in 1..299) {
                    episode = epNum
                    episodeEnd = m.groupValues[2].takeIf { it.isNotBlank() }?.toIntOrNull()
                    season = folderSeason ?: 1
                    isSpecialExtra = (season == 0)
                    episodeMatchIndex = m.range.first
                }
            }
        }

        if (episode == null) {
            val bracketMatch = ANIME_BRACKET_EP_REGEX.findAll(stem).firstOrNull { m ->
                val n = m.groupValues[1].toIntOrNull()
                n != null && n in 1..199 && n !in setOf(480, 576, 720, 264, 265)
            }
            if (bracketMatch != null) {
                episode = bracketMatch.groupValues[1].toIntOrNull()
                episodeEnd = bracketMatch.groupValues[2].takeIf { it.isNotBlank() }?.toIntOrNull()
                season = folderSeason ?: 1
                isSpecialExtra = (season == 0)
                episodeMatchIndex = bracketMatch.range.first
            }
        }

        if (episode == null && inExtrasSubfolder) {
            season = 0
            episode = 1
            isSpecialExtra = true
            specialLabel = stem.takeLast(24).trim()
        }

        if (episode == null && (folderSeason != null || (parentFolder.isNotBlank() && !isGenericFolder(parentFolder)))) {
            PURE_NUMBER_EP_REGEX.find(stem.trim())?.let { m ->
                val n = m.groupValues[1].toIntOrNull()
                if (n != null && n in 1..299) {
                    season = folderSeason ?: 1
                    episode = n
                    episodeEnd = m.groupValues[2].takeIf { it.isNotBlank() }?.toIntOrNull()
                    isSpecialExtra = (season == 0)
                    episodeMatchIndex = 0
                }
            }
        }

        val isSeries = (episode != null || isSpecialExtra) && !MOVIE_MULTI_PART_REGEX.containsMatchIn(stem)

        val yearFromStem = extractYear(stem)
        val yearFromParent = extractYear(parentFolder)
        val yearFromGrand = extractYear(grandParentFolder)
        val year = yearFromStem ?: yearFromParent ?: yearFromGrand

        val rawBeforeEpisode = if (episodeMatchIndex >= 0) stem.substring(0, episodeMatchIndex) else stem
        val titleCandidateFromStem = cleanTitlePart(rawBeforeEpisode)

        val parentWithoutSeason = if (inExtrasSubfolder) "" else stripSeasonTokens(parentFolder)
        val cleanedParentTitle = if (parentWithoutSeason.isNotBlank() && !isGenericFolder(parentWithoutSeason)) {
            cleanTitlePart(parentWithoutSeason)
        } else {
            ""
        }
        val cleanedGrandParentTitle = if (grandParentFolder.isNotBlank() && !isGenericFolder(grandParentFolder) && !isExtrasFolder(grandParentFolder)) {
            cleanTitlePart(stripSeasonTokens(grandParentFolder))
        } else {
            ""
        }

        val folderTitleCandidate = when {
            inExtrasSubfolder && cleanedGrandParentTitle.isNotBlank() -> cleanedGrandParentTitle
            folderSeason != null && cleanedParentTitle.isNotBlank() -> cleanedParentTitle
            folderSeason != null && cleanedGrandParentTitle.isNotBlank() -> cleanedGrandParentTitle
            cleanedParentTitle.isNotBlank() -> cleanedParentTitle
            cleanedGrandParentTitle.isNotBlank() -> cleanedGrandParentTitle
            else -> ""
        }

        val stemHasValidTitle = titleCandidateFromStem.isNotBlank() &&
            !titleCandidateFromStem.all { it.isDigit() } &&
            !SXXEXX_REGEX.matches(titleCandidateFromStem)

        val hasExplicitTitle = stemHasValidTitle || folderTitleCandidate.isNotBlank()

        val finalTitle = when {
            // If parent/grandparent folder has a clean Chinese title and stem is Romaji/ASCII, prefer folder's CJK title so all episodes & SPs unify cleanly!
            folderTitleCandidate.isNotBlank() && containsCjk(folderTitleCandidate) && !containsCjk(titleCandidateFromStem) && isSeries ->
                folderTitleCandidate
            stemHasValidTitle -> titleCandidateFromStem
            folderTitleCandidate.isNotBlank() -> folderTitleCandidate
            isSeries && season != null && season!! > 0 -> "未命名剧集 第${season}季"
            isSeries -> "未命名剧集"
            else -> cleanTitlePart(stem).ifBlank {
                stem.replace(TMDB_ID_REGEX, "").replace('.', ' ').replace('_', ' ').trim().ifBlank { fileName }
            }
        }

        return ParsedMediaName(
            cleanTitle = finalTitle,
            year = year,
            isSeries = isSeries,
            season = season,
            episode = episode,
            episodeEnd = episodeEnd,
            isSpecialExtra = isSpecialExtra,
            specialLabel = specialLabel,
            explicitTmdbId = explicitTmdbId,
            hasExplicitTitle = hasExplicitTitle,
            techSpecs = specs
        )
    }

    private fun containsCjk(text: String): Boolean =
        text.any { it in '\u4e00'..'\u9fff' }

    internal fun isMovieMultiPart(fileName: String): Boolean =
        MOVIE_MULTI_PART_REGEX.containsMatchIn(fileName)

    internal fun isGenericFolderName(name: String): Boolean = isGenericFolder(name) || isExtrasFolder(name)

    fun extractTechSpecs(raw: String): TechSpecs {
        val lower = raw.lowercase()
        val resolution = when {
            lower.contains("2160p") || Regex("""(?i)(?<![a-z0-9])(4k|uhd)(?![a-z0-9])""").containsMatchIn(raw) -> "4K"
            lower.contains("1080p") || lower.contains("1080i") -> "1080P"
            lower.contains("720p") -> "720P"
            else -> null
        }
        val hdr = when {
            Regex("""(?i)(?<![a-z0-9])(dovi|dv)(?![a-z0-9])|dolby[\s._-]*vision|杜比视界""").containsMatchIn(raw) -> "DV"
            lower.contains("hdr10+") || lower.contains("hdr10plus") -> "HDR10+"
            lower.contains("hdr10") -> "HDR10"
            Regex("""(?i)(?<![a-z0-9])hdr(?![a-z0-9])""").containsMatchIn(raw) -> "HDR"
            else -> null
        }
        val codec = when {
            Regex("""(?i)(?<![a-z0-9])av1(?![a-z0-9])""").containsMatchIn(raw) -> "AV1"
            Regex("""(?i)(?<![a-z0-9])(hevc|x265|h\.?265)(?![a-z0-9])""").containsMatchIn(raw) -> "HEVC"
            Regex("""(?i)(?<![a-z0-9])(avc|x264|h\.?264)(?![a-z0-9])""").containsMatchIn(raw) -> "H264"
            else -> null
        }
        val audio = when {
            lower.contains("truehd") -> "TrueHD"
            lower.contains("dts-hd") || lower.contains("dtshd") -> "DTS-HD"
            Regex("""(?i)(?<![a-z0-9])dts(?![a-z0-9])""").containsMatchIn(raw) -> "DTS"
            lower.contains("ddp") || lower.contains("eac3") || lower.contains("e-ac-3") -> "EAC3"
            Regex("""(?i)(?<![a-z0-9])ac3(?![a-z0-9])|dd5\.1""").containsMatchIn(raw) -> "AC3"
            lower.contains("flac") -> "FLAC"
            Regex("""(?i)(?<![a-z0-9])aac(?![a-z0-9])""").containsMatchIn(raw) -> "AAC"
            lower.contains("atmos") || raw.contains("杜比全景声") -> "Atmos"
            else -> null
        }
        val sourceTag = when {
            lower.contains("remux") -> "REMUX"
            lower.contains("bluray") || lower.contains("blu-ray") || raw.contains("蓝光原盘") -> "BluRay"
            lower.contains("web-dl") || lower.contains("webdl") -> "WEB-DL"
            lower.contains("bdrip") -> "BDRip"
            else -> null
        }
        return TechSpecs(resolution = resolution, hdr = hdr, codec = codec, audio = audio, sourceTag = sourceTag)
    }

    internal fun hasMovieEditionMarker(raw: String): Boolean {
        val lower = raw.lowercase()
        return raw.contains("剧场版") ||
            raw.contains("电影版") ||
            raw.contains("大电影") ||
            raw.contains("未删减") ||
            raw.contains("蓝光原盘") ||
            raw.contains("杜比视界") ||
            raw.contains("杜比全景声") ||
            lower.contains("the movie") ||
            lower.contains("remux") ||
            lower.contains("director") ||
            lower.contains("imax") ||
            lower.contains("uncut") ||
            lower.contains("extended")
    }

    fun extractEditionLabels(fileName: String): List<String> {
        val stem = fileName.substringBeforeLast('.')
        val ext = fileName.substringAfterLast('.', "").uppercase().takeIf { it.isNotBlank() && it.length <= 5 }
        val specs = extractTechSpecs(stem)
        val labels = LinkedHashSet<String>()
        specs.resolution?.let { labels += it }
        specs.hdr?.let { labels += it }
        specs.audio?.let { labels += it }
        specs.codec?.let { labels += it }
        specs.sourceTag?.let { labels += it }
        val extraPatterns = listOf(
            "简中内嵌" to "简中内嵌",
            "繁中内嵌" to "繁中内嵌",
            "多语中字" to "多语中字",
            "中英双字" to "中英双字",
            "内封中字" to "内封中字",
            "国粤双语" to "国粤双语",
            "国英双语" to "国英双语",
            "简繁中字" to "简繁中字",
            "特效字幕" to "特效字幕",
            "未删减" to "未删减",
            "IMAX" to "IMAX",
            "60fps" to "60FPS"
        )
        for ((needle, tag) in extraPatterns) {
            if (stem.contains(needle, ignoreCase = true)) {
                labels += tag
            }
        }
        ext?.let { labels += it }
        return labels.toList()
    }

    internal fun extractSeasonFromFolder(folder: String): Int? {
        if (folder.isBlank()) return null
        val m = SEASON_FOLDER_REGEX.find(folder) ?: return null
        return m.groupValues[1].takeIf { it.isNotBlank() }?.toIntOrNull()
            ?: m.groupValues[2].takeIf { it.isNotBlank() }?.toIntOrNull()
            ?: m.groupValues[3].takeIf { it.isNotBlank() }?.let { parseChineseOrArabicInt(it) }
    }

    internal fun stripSeasonTokens(folder: String): String {
        if (folder.isBlank()) return ""
        return folder
            .replace(SEASON_FOLDER_REGEX, " ")
            .replace(Regex("""[\(\)\[\]【】._-]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun extractYear(text: String): Int? {
        if (text.isBlank()) return null
        val matches = YEAR_REGEX.findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
        return matches.lastOrNull { it in 1920..2035 }
    }

    internal fun cleanTitlePart(raw: String): String {
        if (raw.isBlank()) return ""
        var s = raw.replace(TMDB_ID_REGEX, " ")
        s = s.replace(PAREN_TECH_REGEX, " ")

        val outsideBrackets = s.replace(BRACKET_ANY_REGEX, " ").replace(Regex("""[\s._-]+"""), "").trim()
        s = if (outsideBrackets.isNotEmpty()) {
            s.replace(BRACKET_ANY_REGEX, " ")
        } else {
            val segments = BRACKET_ANY_REGEX.findAll(s)
                .map { (it.groupValues[1].ifEmpty { it.groupValues[2] }).trim() }
                .filter { seg ->
                    seg.isNotEmpty() &&
                        !TECH_OR_SUBGROUP_BRACKET_CONTENT.matches(seg) &&
                        seg.toIntOrNull() == null
                }
                .toList()
            if (segments.size >= 2) segments.drop(1).first() else segments.firstOrNull().orEmpty()
        }

        s = s.replace(CN_NOISE_REGEX, " ")

        val firstNoise = NOISE_TOKEN_REGEX.find(s)
        if (firstNoise != null && firstNoise.range.first > 1) {
            s = s.substring(0, firstNoise.range.first)
        }

        val yearMatch = YEAR_REGEX.find(s)
        if (yearMatch != null && yearMatch.range.first >= 2) {
            s = s.substring(0, yearMatch.range.first)
        }

        s = s.replace('.', ' ')
            .replace('_', ' ')
            .replace(Regex("""[\(\)\[\]【】]"""), " ")
            .replace(Regex("""\s*[-–—,]+\s*$"""), "")
            .replace(Regex("""^\s*[-–—,]+\s*"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        return s
    }

    private fun isGenericFolder(name: String): Boolean {
        val lower = name.trim().lowercase()
        if (lower.isEmpty() || lower == "/") return true
        if (Regex("""^外接u盘.*|^[0-9a-f]{4}-[0-9a-f]{4}$""").matches(lower)) return true
        return lower in setOf(
            "movies", "movie", "films", "film", "tv", "tvshows", "tv shows", "series",
            "video", "videos", "downloads", "download", "dcim", "camera", "media", "nas", "share",
            "电影", "电视剧", "剧集", "连续剧", "美剧", "日剧", "韩剧", "国产剧", "港剧",
            "动漫", "动画", "番剧", "新番", "视频", "影音", "媒体库", "下载", "内部存储",
            "bdmv", "stream"
        )
    }

    fun parseChineseOrArabicInt(raw: String): Int? {
        val trimmed = raw.trim()
        trimmed.toIntOrNull()?.let { return it }
        if (trimmed.isEmpty()) return null
        val digits = mapOf(
            '零' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4,
            '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9
        )
        var result = 0
        var temp = 0
        for (ch in trimmed) {
            when (ch) {
                '百' -> {
                    result += (if (temp == 0) 1 else temp) * 100
                    temp = 0
                }
                '十' -> {
                    result += (if (temp == 0) 1 else temp) * 10
                    temp = 0
                }
                else -> {
                    val d = digits[ch] ?: return null
                    temp = d
                }
            }
        }
        return result + temp
    }
}
