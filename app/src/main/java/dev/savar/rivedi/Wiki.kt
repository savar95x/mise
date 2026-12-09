package dev.savar.rivedi

import org.json.JSONObject
import java.net.URLEncoder

/**
 * Film and show data from Wikipedia + Wikidata: no key, no account, open data (Wikidata is CC0), and served from
 * Wikimedia's servers, which work in India.
 *
 * - Search: one English Wikipedia search request returns page titles, short descriptions ("2014 film by
 *   Christopher Nolan"), the Wikidata id and the poster. The description decides film vs show and drops people,
 *   soundtracks and so on.
 * - Details: Wikidata claims (year, director / creator, runtime, genres, seasons), the names behind them, and the
 *   article's opening sentences.
 * - Posters: the article's lead image. Wikipedia's image API hides non-free files unless asked (`pilicense=any`),
 *   and film posters are non-free, so they're also low resolution (usually 200 to 300 px wide).
 */
object Wiki {
    private const val WP = "https://en.wikipedia.org/w/api.php"
    private const val WD = "https://www.wikidata.org/w/api.php"

    data class Hit(val kind: Kind, val qid: String, val wiki: String, val name: String, val year: Int?, val poster: String, val description: String) {
        val id get() = idFor(qid)
    }

    fun idFor(qid: String) = "wd:$qid"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // ---------- search ----------

    fun search(query: String): List<Hit> {
        val url = "$WP?action=query&format=json&formatversion=2&redirects=1" +
            "&generator=search&gsrnamespace=0&gsrlimit=20&gsrsearch=${enc(query)}" +
            "&prop=pageimages%7Cpageprops%7Cdescription&ppprop=wikibase_item" +
            "&piprop=thumbnail&pithumbsize=500&pilicense=any&pilimit=20"
        return parseSearch(JSONObject(Http.get(url)))
    }

    internal fun parseSearch(o: JSONObject): List<Hit> {
        val pages = o.optJSONObject("query")?.optJSONArray("pages") ?: return emptyList()
        return (0 until pages.length()).map { pages.getJSONObject(it) }
            .sortedBy { it.optInt("index", Int.MAX_VALUE) }
            .mapNotNull { p ->
                val desc = p.optString("description")
                val kind = kindOf(desc) ?: return@mapNotNull null
                val qid = p.optJSONObject("pageprops")?.optString("wikibase_item").orEmpty()
                if (qid.isBlank()) return@mapNotNull null
                val wiki = p.optString("title")
                Hit(
                    kind = kind,
                    qid = qid,
                    wiki = wiki,
                    name = cleanName(wiki),
                    year = yearOf(desc),
                    poster = p.optJSONObject("thumbnail")?.optString("source").orEmpty(),
                    description = desc,
                )
            }
    }

    private val TV = Regex("""\b(television|tv|web|streaming|anime|animated)\b.*\b(series|show|serial|programme|program|miniseries|sitcom)\b|\bminiseries\b|\bweb series\b|\bsitcom\b|\bsoap opera\b|\btelevision film\b""", RegexOption.IGNORE_CASE)
    private val FILM = Regex("""\b(film|movie)\b""", RegexOption.IGNORE_CASE)
    private val NOT_A_TITLE = Regex("""\b(score|soundtrack|album|song|single|director|actor|actress|producer|studio|company|festival|award|franchise|character|series of films|film series|novel|book|episode|season|video game|filmography|list of)\b""", RegexOption.IGNORE_CASE)

    /** "2014 film by Christopher Nolan" → MOVIE, "2021 animated television series" → TV, anything else → null. */
    internal fun kindOf(description: String): Kind? = when {
        description.isBlank() -> null
        NOT_A_TITLE.containsMatchIn(description) -> null
        description.contains("television film", true) -> Kind.MOVIE
        TV.containsMatchIn(description) -> Kind.TV
        FILM.containsMatchIn(description) -> Kind.MOVIE
        else -> null
    }

    /** The first plausible year in a description: "2014 film…" → 2014. */
    internal fun yearOf(description: String): Int? =
        Regex("""\b(18[89]\d|19\d\d|20\d\d)\b""").find(description)?.value?.toIntOrNull()

    /** "Interstellar (film)" → "Interstellar", "Arcane (TV series)" → "Arcane". */
    internal fun cleanName(title: String): String = title.replace(Regex("""\s*\([^)]*\)\s*$"""), "").trim()

    private val SENTENCE = Regex("""(?<=[.!?])\s+(?=["“'A-Z])""")
    // Strong signals of a set-up sentence first; casting lines ("X stars as Detective Park…") only if none.
    private val PREMISE = Regex(
        """^(in the (film|series|show|story)|the (film|series|show|story|plot) (follows|centers|centres|revolves|focuses|tells))|\b(follows|tells the story|story of|centers on|centres on|revolves around|focuses on|is about|chronicles|set in|set during|set against)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val PREMISE_WEAK = Regex(
        """\b(depicts|portrays|presents|explores|imagines|plays an?|stars? as|starring .{1,80}? as|as an? [a-z]+ (who|whose))\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * One sentence of set-up from a Wikipedia lead, or "" if none reads like one: "Set in a dystopian future…, the
     * film follows a group of astronauts who travel through a wormhole…". Never the plot summary, never cast lists.
     */
    internal fun premise(intro: String): String {
        val sentences = intro.replace(Regex("""\s*\n+\s*"""), " ").split(SENTENCE).map { it.trim() }
        val candidates = sentences.drop(1).filter { it.length in 40..400 }
        val s = candidates.firstOrNull { PREMISE.containsMatchIn(it) } ?: candidates.firstOrNull { PREMISE_WEAK.containsMatchIn(it) } ?: return ""
        return if (s.length <= 260) s else s.take(257).substringBeforeLast(' ').trimEnd(',', ';') + "…"
    }

    // ---------- details ----------

    /** Full details for a search hit. Missing pieces stay empty; the hit's own data fills the gaps. */
    fun details(hit: Hit): Title {
        val entity = JSONObject(Http.get("$WD?action=wbgetentities&format=json&ids=${hit.qid}&props=claims%7Clabels%7Csitelinks&languages=en&sitefilter=enwiki"))
            .optJSONObject("entities")?.optJSONObject(hit.qid) ?: throw IllegalStateException("Not on Wikidata")
        val facts = parseEntity(entity)
        val extra = Extras.parse(entity)
        val labels = if (facts.refs.isEmpty()) emptyMap() else labels(facts.refs)
        val people = (if (hit.kind == Kind.TV) facts.creators.ifEmpty { facts.directors } else facts.directors).distinct().take(3)
        val wiki = entity.optJSONObject("sitelinks")?.optJSONObject("enwiki")?.optString("title")?.takeIf { it.isNotBlank() } ?: hit.wiki
        val page = runCatching { page(wiki) }.getOrNull()
        return Title(
            id = hit.id,
            kind = hit.kind,
            name = facts.label?.takeIf { it.isNotBlank() } ?: hit.name,
            year = facts.year ?: hit.year,
            qid = hit.qid,
            wiki = wiki,
            poster = page?.second?.takeIf { it.isNotBlank() } ?: hit.poster,
            credit = people.mapNotNull { labels[it] }.joinToString(", "),
            people = people,
            countries = facts.countries.mapNotNull { labels[it] }.distinct(),
            languages = facts.languages.mapNotNull { labels[it] }.distinct(),
            runtime = facts.runtime,
            seasons = facts.seasons,
            genres = facts.genres.mapNotNull { labels[it]?.let(::cleanGenre) }.filter { it.isNotBlank() }.distinct().take(3),
            overview = page?.first.orEmpty(),
            detailsV = DETAILS_V,
            scores = extra.scores,
            trailer = extra.trailer,
            imdb = extra.imdb,
            released = extra.released,
            detailsAt = System.currentTimeMillis(),
        )
    }

    /** Refresh a saved title (keeps its id, kind and watchlist state). */
    fun refresh(t: Title): Title? {
        if (t.qid.isBlank()) return null
        return details(Hit(t.kind, t.qid, t.wiki, t.name, t.year, t.poster, "")).copy(id = t.id)
    }

    internal data class Facts(
        val label: String?,
        val year: Int?,
        val directors: List<String>,
        val creators: List<String>,
        val genres: List<String>,
        val runtime: Int?,
        val seasons: Int?,
        val countries: List<String> = emptyList(),
        val languages: List<String> = emptyList(),
    ) {
        val refs get() = (directors + creators + genres + countries + languages).distinct()
    }

    internal fun parseEntity(e: JSONObject): Facts {
        val claims = e.optJSONObject("claims") ?: JSONObject()
        fun values(p: String): List<JSONObject> {
            val arr = claims.optJSONArray(p) ?: return emptyList()
            val all = (0 until arr.length()).map { arr.getJSONObject(it) }
            // Preferred-rank statements first, deprecated ones never.
            return all.filter { it.optString("rank") != "deprecated" }
                .sortedBy { if (it.optString("rank") == "preferred") 0 else 1 }
                .mapNotNull { it.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.opt("value") as? JSONObject }
        }
        fun ids(p: String) = values(p).mapNotNull { it.optString("id").takeIf { id -> id.startsWith("Q") } }
        fun years(p: String) = values(p).mapNotNull { it.optString("time").let { t -> t.drop(1).take(4).toIntOrNull() } }

        val year = (years("P577") + years("P580")).minOrNull()
        val runtime = values("P2047").firstNotNullOfOrNull { q ->
            val amount = q.optString("amount").removePrefix("+").toDoubleOrNull() ?: return@firstNotNullOfOrNull null
            when (q.optString("unit").substringAfterLast('/')) {
                "Q7727" -> amount // minute
                "Q25235" -> amount * 60 // hour
                "Q11574" -> amount / 60 // second
                else -> null
            }?.toInt()?.takeIf { it > 0 }
        }
        val seasons = values("P2437").firstNotNullOfOrNull { it.optString("amount").removePrefix("+").toDoubleOrNull()?.toInt() }
        return Facts(
            label = e.optJSONObject("labels")?.optJSONObject("en")?.optString("value"),
            year = year,
            directors = ids("P57"),
            creators = ids("P170"),
            genres = ids("P136"),
            runtime = runtime,
            seasons = seasons?.takeIf { it > 0 },
            countries = ids("P495"),
            languages = ids("P364"),
        )
    }

    private fun labels(ids: List<String>): Map<String, String> {
        val out = HashMap<String, String>()
        ids.chunked(50).forEach { chunk ->
            val o = JSONObject(Http.get("$WD?action=wbgetentities&format=json&props=labels&languages=en&ids=${chunk.joinToString("%7C")}"))
            val entities = o.optJSONObject("entities") ?: return@forEach
            entities.keys().forEach { k ->
                entities.optJSONObject(k)?.optJSONObject("labels")?.optJSONObject("en")?.optString("value")?.let { out[k] = it }
            }
        }
        return out
    }

    /** "science fiction film" → "Science fiction", "drama television series" → "Drama". */
    internal fun cleanGenre(label: String): String =
        label.replace(Regex("""\s+(film|movie|television series|tv series|series|television program|anime)$""", RegexOption.IGNORE_CASE), "")
            .trim().replaceFirstChar { it.uppercase() }

    /** Bumped when [details] starts fetching something new, so saved titles refresh once. */
    const val DETAILS_V = 5 // 5: countries, languages and people ids (0.16)

    /**
     * The Wikidata id for what you pasted to link a title you added by hand: a Q-id, a Wikidata link, or an IMDb id
     * or link (found through Wikidata's P345). Null when there's no match.
     */
    fun resolveId(input: String): String? {
        val s = input.trim()
        Regex("""\bQ\d+\b""").find(s)?.let { return it.value }
        val tt = Regex("""\btt\d{5,}\b""").find(s)?.value ?: return null
        val o = JSONObject(Http.get("$WD?action=query&format=json&list=search&srlimit=1&srsearch=" + enc("haswbstatement:P345=$tt")))
        return o.optJSONObject("query")?.optJSONArray("search")?.optJSONObject(0)?.optString("title")?.takeIf { it.startsWith("Q") }
    }

    /**
     * The article's lead section (kept, never shown whole: it can give the plot away) and its lead image. The page
     * shows only [premise], one sentence of set-up.
     */
    private fun page(title: String): Pair<String, String> {
        val o = JSONObject(
            Http.get(
                "$WP?action=query&format=json&formatversion=2&redirects=1&titles=${enc(title)}" +
                    "&prop=extracts%7Cpageimages&exintro=1&explaintext=1" +
                    "&piprop=thumbnail&pithumbsize=600&pilicense=any",
            ),
        )
        val p = o.optJSONObject("query")?.optJSONArray("pages")?.optJSONObject(0) ?: return "" to ""
        return p.optString("extract").trim() to (p.optJSONObject("thumbnail")?.optString("source").orEmpty())
    }
}
