package dev.savar.mise

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

data class Person(val qid: String, val name: String, val photo: String = "", val role: String = "")
data class Credit(val job: String, val names: List<String>)
data class Related(val qid: String, val name: String, val kind: Kind, val year: Int? = null, val poster: String = "", val wiki: String = "") {
    val id get() = Wiki.idFor(qid)
}
data class AwardLine(val org: String, val wins: Int, val nominations: Int)
data class Score(val source: String, val value: String)

/**
 * Everything on a title page beyond the basics: cast, who made it, facts, awards, critics' scores, links and the
 * director's other work. Fetched from Wikidata when the page opens, cached on the phone for 30 days, never synced.
 */
data class TitleExtras(
    val fetchedAt: Long = System.currentTimeMillis(),
    val trailer: String = "", // YouTube video id
    val cast: List<Person> = emptyList(),
    val crew: List<Credit> = emptyList(),
    val countries: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    val basedOn: List<String> = emptyList(),
    val series: String = "",
    val follows: Related? = null,
    val followedBy: Related? = null,
    val awards: List<AwardLine> = emptyList(),
    val wins: List<String> = emptyList(), // every award won, for "All awards"
    val scores: List<Score> = emptyList(),
    val budget: String = "",
    val boxOffice: String = "",
    val imdb: String = "",
    val letterboxd: String = "",
    val moreBy: String = "", // "Andrew Niccol"
    val more: List<Related> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("v", Extras.VERSION).put("fetchedAt", fetchedAt).put("trailer", trailer)
        .put("cast", JSONArray(cast.map { JSONObject().put("qid", it.qid).put("name", it.name).put("photo", it.photo).put("role", it.role) }))
        .put("crew", JSONArray(crew.map { JSONObject().put("job", it.job).put("names", JSONArray(it.names)) }))
        .put("countries", JSONArray(countries)).put("languages", JSONArray(languages)).put("basedOn", JSONArray(basedOn))
        .put("series", series).putOpt("follows", follows?.json()).putOpt("followedBy", followedBy?.json())
        .put("awards", JSONArray(awards.map { JSONObject().put("org", it.org).put("wins", it.wins).put("noms", it.nominations) }))
        .put("wins", JSONArray(wins))
        .put("scores", JSONArray(scores.map { JSONObject().put("source", it.source).put("value", it.value) }))
        .put("budget", budget).put("boxOffice", boxOffice).put("imdb", imdb).put("letterboxd", letterboxd)
        .put("moreBy", moreBy).put("more", JSONArray(more.map { it.json() }))

    companion object {
        fun fromJson(o: JSONObject) = TitleExtras(
            fetchedAt = o.optLong("fetchedAt"),
            trailer = o.optString("trailer"),
            cast = o.optJSONArray("cast").mapObjects { Person(it.optString("qid"), it.optString("name"), it.optString("photo"), it.optString("role")) },
            crew = o.optJSONArray("crew").mapObjects { Credit(it.optString("job"), it.optJSONArray("names")?.strings() ?: emptyList()) },
            countries = o.optJSONArray("countries")?.strings() ?: emptyList(),
            languages = o.optJSONArray("languages")?.strings() ?: emptyList(),
            basedOn = o.optJSONArray("basedOn")?.strings() ?: emptyList(),
            series = o.optString("series"),
            follows = o.optJSONObject("follows")?.let(::related),
            followedBy = o.optJSONObject("followedBy")?.let(::related),
            awards = o.optJSONArray("awards").mapObjects { AwardLine(it.optString("org"), it.optInt("wins"), it.optInt("noms")) },
            wins = o.optJSONArray("wins")?.strings() ?: emptyList(),
            scores = o.optJSONArray("scores").mapObjects { Score(it.optString("source"), it.optString("value")) },
            budget = o.optString("budget"),
            boxOffice = o.optString("boxOffice"),
            imdb = o.optString("imdb"),
            letterboxd = o.optString("letterboxd"),
            moreBy = o.optString("moreBy"),
            more = o.optJSONArray("more").mapObjects(::related),
        )

        private fun Related.json() = JSONObject().put("qid", qid).put("name", name).put("kind", kind.name).putOpt("year", year).put("poster", poster).put("wiki", wiki)
        private fun related(o: JSONObject) = Related(
            o.optString("qid"), o.optString("name"),
            runCatching { Kind.valueOf(o.optString("kind")) }.getOrDefault(Kind.MOVIE),
            o.optIntOrNull("year"), o.optString("poster"), o.optString("wiki"),
        )
    }
}

object Extras {
    const val VERSION = 1
    private const val TTL = 30L * 24 * 3600 * 1000
    private const val WD = "https://www.wikidata.org/w/api.php"
    private const val WP = "https://en.wikipedia.org/w/api.php"
    private const val SPARQL = "https://query.wikidata.org/sparql"
    private val mem = HashMap<String, TitleExtras>()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun file(ctx: Context, qid: String) = File(File(ctx.cacheDir, "extras").apply { mkdirs() }, "$qid.json")

    /** Cached copy (memory, then disk), even if old. */
    fun cached(ctx: Context, qid: String): TitleExtras? {
        mem[qid]?.let { return it }
        val f = file(ctx, qid)
        if (!f.exists()) return null
        return runCatching { JSONObject(f.readText()) }.getOrNull()
            ?.takeIf { it.optInt("v") == VERSION }
            ?.let { TitleExtras.fromJson(it) }
            ?.also { mem[qid] = it }
    }

    fun stale(e: TitleExtras?) = e == null || System.currentTimeMillis() - e.fetchedAt > TTL

    suspend fun fetch(ctx: Context, t: Title): TitleExtras = withContext(Dispatchers.IO) {
        val e = load(t)
        mem[t.qid] = e
        runCatching { file(ctx, t.qid).writeText(e.toJson().toString()) }
        e
    }

    /** Screenshots and tests. */
    fun seed(qid: String, e: TitleExtras) { mem[qid] = e }

    // ---------- fetching ----------

    private fun load(t: Title): TitleExtras {
        val entity = JSONObject(Http.get("$WD?action=wbgetentities&format=json&ids=${t.qid}&props=claims"))
            .optJSONObject("entities")?.optJSONObject(t.qid) ?: throw IllegalStateException("Not on Wikidata")
        val raw = parse(entity, t.kind)
        val names = describe(raw.refs)
        val photos = runCatching { photos(raw.cast.map { it.first }) }.getOrDefault(emptyMap())
        val maker = raw.crew.firstOrNull { it.first == if (t.kind == Kind.TV) "Created by" else "Directed by" }?.second?.firstOrNull()
            ?: raw.crew.firstOrNull()?.second?.firstOrNull()
        val more = if (maker == null) emptyList() else runCatching { moreBy(maker, t.qid) }.getOrDefault(emptyList())
        return build(raw, names, photos, maker, more, t.kind)
    }

    internal data class Raw(
        val cast: List<Pair<String, String?>>, // actor, character
        val crew: List<Pair<String, List<String>>>, // job, people
        val countries: List<String>,
        val languages: List<String>,
        val basedOn: List<String>,
        val series: String?,
        val follows: String?,
        val followedBy: String?,
        val awards: List<String>,
        val nominations: List<String>,
        val scores: List<Score>,
        val budget: String,
        val boxOffice: String,
        val trailer: String,
        val imdb: String,
        val letterboxd: String,
    ) {
        val refs: List<String>
            get() = (cast.flatMap { listOfNotNull(it.first, it.second) } + crew.flatMap { it.second } + countries + languages + basedOn +
                listOfNotNull(series, follows, followedBy) + awards + nominations).distinct()
    }

    /** Reads a Wikidata entity's statements, preferred rank first, deprecated ones skipped. */
    internal class Claims(entity: JSONObject) {
        private val c = entity.optJSONObject("claims") ?: JSONObject()

        fun statements(p: String): List<JSONObject> {
            val arr = c.optJSONArray(p) ?: return emptyList()
            return (0 until arr.length()).map { arr.getJSONObject(it) }
                .filter { it.optString("rank") != "deprecated" }
                .sortedBy { if (it.optString("rank") == "preferred") 0 else 1 }
        }

        fun value(st: JSONObject): Any? = st.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.opt("value")
        fun id(st: JSONObject): String? = (value(st) as? JSONObject)?.optString("id")?.takeIf { it.startsWith("Q") }
        fun ids(p: String): List<String> = statements(p).mapNotNull { id(it) }.distinct()
        fun string(p: String): String = statements(p).firstNotNullOfOrNull { value(it) as? String }.orEmpty()

        fun qualifiers(st: JSONObject, q: String): List<Any> {
            val arr = st.optJSONObject("qualifiers")?.optJSONArray(q) ?: return emptyList()
            return (0 until arr.length()).mapNotNull { arr.getJSONObject(it).optJSONObject("datavalue")?.opt("value") }
        }

        fun qualifierId(st: JSONObject, q: String): String? = qualifiers(st, q).firstNotNullOfOrNull { (it as? JSONObject)?.optString("id") }
        fun qualifierTime(st: JSONObject, q: String): String = qualifiers(st, q).firstNotNullOfOrNull { (it as? JSONObject)?.optString("time") }.orEmpty()
    }

    private val REVIEWERS = mapOf("Q105584" to "Rotten Tomatoes", "Q150248" to "Metacritic", "Q37312" to "IMDb")

    internal fun parse(entity: JSONObject, kind: Kind): Raw {
        val c = Claims(entity)
        val cast = c.statements("P161").mapNotNull { st -> c.id(st)?.let { it to c.qualifierId(st, "P453") } }.distinctBy { it.first }.take(15)
        val jobs = buildList {
            if (kind == Kind.TV) add("Created by" to c.ids("P170"))
            add("Directed by" to c.ids("P57"))
            add("Written by" to c.ids("P58"))
            add("Music" to c.ids("P86"))
            add("Cinematography" to c.ids("P344"))
            add("Editing" to c.ids("P1040"))
            add("Produced by" to c.ids("P162"))
        }.filter { it.second.isNotEmpty() }.map { (job, ids) -> job to ids.take(4) }

        // Critics: the newest score per site. Rotten Tomatoes can list an audience score too; the Tomatometer is
        // the one written as a percentage.
        val scores = c.statements("P444").mapNotNull { st ->
            val v = c.value(st) as? String ?: return@mapNotNull null
            val site = c.qualifierId(st, "P447")?.let { REVIEWERS[it] } ?: return@mapNotNull null
            Triple(site, v, c.qualifierTime(st, "P585"))
        }.groupBy { it.first }.mapNotNull { (site, list) ->
            val pick = list.filter { site != "Rotten Tomatoes" || it.second.endsWith("%") }.ifEmpty { list }.maxByOrNull { it.third } ?: return@mapNotNull null
            Score(site, cleanScore(site, pick.second))
        }.sortedBy { listOf("Rotten Tomatoes", "Metacritic", "IMDb").indexOf(it.source) }

        return Raw(
            cast = cast,
            crew = jobs,
            countries = c.ids("P495").take(3),
            languages = c.ids("P364").take(3),
            basedOn = c.ids("P144").take(2),
            series = c.ids("P179").firstOrNull(),
            follows = c.ids("P155").firstOrNull(),
            followedBy = c.ids("P156").firstOrNull(),
            awards = c.ids("P166"),
            nominations = c.ids("P1411"),
            scores = scores,
            budget = money(c, "P2130"),
            boxOffice = money(c, "P2142"),
            trailer = c.string("P1651"),
            imdb = c.string("P345"),
            letterboxd = c.string("P6127"),
        )
    }

    internal fun cleanScore(site: String, v: String): String = when (site) {
        "Metacritic" -> v.substringBefore("/").trim()
        "IMDb" -> v.substringBefore("/").trim()
        else -> v.trim()
    }

    private val CURRENCY = mapOf("Q4917" to "$", "Q80524" to "₹", "Q4916" to "€", "Q25224" to "£", "Q8146" to "¥")

    private fun money(c: Claims, p: String): String {
        val st = c.statements(p).firstOrNull() ?: return ""
        val v = c.value(st) as? JSONObject ?: return ""
        val amount = v.optString("amount").removePrefix("+").toDoubleOrNull() ?: return ""
        return formatMoney(amount, v.optString("unit").substringAfterLast('/'))
    }

    /** $60M, $1.2B, ₹150 crore. */
    internal fun formatMoney(amount: Double, unitQid: String): String {
        val sym = CURRENCY[unitQid] ?: return ""
        fun n(x: Double) = if (x >= 100 || x % 1.0 < 0.05) "%.0f".format(x) else "%.1f".format(x)
        return when {
            sym == "₹" && amount >= 1e7 -> "₹${n(amount / 1e7)} crore"
            amount >= 1e9 -> "$sym${n(amount / 1e9)}B"
            amount >= 1e6 -> "$sym${n(amount / 1e6)}M"
            amount >= 1e3 -> "$sym${n(amount / 1e3)}K"
            else -> "$sym${n(amount)}"
        }
    }

    /** English labels and descriptions for item ids. */
    private fun describe(ids: List<String>): Map<String, Pair<String, String>> {
        val out = HashMap<String, Pair<String, String>>()
        ids.chunked(50).forEach { chunk ->
            val o = JSONObject(Http.get("$WD?action=wbgetentities&format=json&props=labels%7Cdescriptions&languages=en&ids=${chunk.joinToString("%7C")}"))
            val ents = o.optJSONObject("entities") ?: return@forEach
            ents.keys().forEach { k ->
                val e = ents.optJSONObject(k) ?: return@forEach
                val label = e.optJSONObject("labels")?.optJSONObject("en")?.optString("value") ?: return@forEach
                out[k] = label to (e.optJSONObject("descriptions")?.optJSONObject("en")?.optString("value") ?: "")
            }
        }
        return out
    }

    private fun sparql(q: String): JSONArray =
        JSONObject(Http.get("$SPARQL?format=json&query=${enc(q)}", mapOf("Accept" to "application/sparql-results+json")))
            .optJSONObject("results")?.optJSONArray("bindings") ?: JSONArray()

    private fun JSONObject.v(k: String): String = optJSONObject(k)?.optString("value").orEmpty()
    private fun qidOf(uri: String) = uri.substringAfterLast('/')

    /** Wikimedia Commons photos (free licences) for people, as small thumbnails. */
    private fun photos(ids: List<String>): Map<String, String> {
        if (ids.isEmpty()) return emptyMap()
        val rows = sparql("SELECT ?a ?pic WHERE { VALUES ?a { ${ids.joinToString(" ") { "wd:$it" }} } ?a wdt:P18 ?pic }")
        val out = HashMap<String, String>()
        for (i in 0 until rows.length()) {
            val r = rows.getJSONObject(i)
            val qid = qidOf(r.v("a"))
            if (qid !in out) out[qid] = r.v("pic").replaceFirst("http://", "https://") + "?width=240"
        }
        return out
    }

    private val FILM_TYPES = setOf("Q11424", "Q24869", "Q29168811", "Q506240", "Q202866", "Q93204")
    private val TV_TYPES = setOf("Q5398426", "Q1259759", "Q581714", "Q117467246", "Q526877", "Q63952888")

    /** The person's other films and shows that have an English Wikipedia article, newest first, with posters. */
    private fun moreBy(person: String, except: String): List<Related> {
        val types = (FILM_TYPES + TV_TYPES).joinToString(" ") { "wd:$it" }
        val rows = sparql(
            """
            SELECT ?w (SAMPLE(?title) AS ?t) (MIN(?d) AS ?date) (SAMPLE(?type) AS ?ty) WHERE {
              { ?w wdt:P57 wd:$person } UNION { ?w wdt:P170 wd:$person }
              ?w wdt:P31 ?type . VALUES ?type { $types }
              ?article schema:about ?w ; schema:isPartOf <https://en.wikipedia.org/> ; schema:name ?title .
              OPTIONAL { ?w wdt:P577 ?d } OPTIONAL { ?w wdt:P580 ?d }
            } GROUP BY ?w ORDER BY DESC(?date) LIMIT 24
            """.trimIndent(),
        )
        val list = (0 until rows.length()).map { rows.getJSONObject(it) }.mapNotNull { r ->
            val qid = qidOf(r.v("w"))
            if (qid == except) return@mapNotNull null
            val wiki = r.v("t")
            Related(
                qid = qid,
                name = Wiki.cleanName(wiki),
                kind = if (qidOf(r.v("ty")) in TV_TYPES) Kind.TV else Kind.MOVIE,
                year = r.v("date").take(4).toIntOrNull(),
                wiki = wiki,
            )
        }.distinctBy { it.qid }.take(15)
        val posters = runCatching { posters(list.map { it.wiki }) }.getOrDefault(emptyMap())
        return list.map { it.copy(poster = posters[it.wiki].orEmpty()) }
    }

    /** Lead images (posters) for Wikipedia articles, in one request. */
    private fun posters(titles: List<String>): Map<String, String> {
        if (titles.isEmpty()) return emptyMap()
        val o = JSONObject(
            Http.get(
                "$WP?action=query&format=json&formatversion=2&redirects=1&titles=${enc(titles.joinToString("|"))}" +
                    "&prop=pageimages&piprop=thumbnail&pithumbsize=300&pilicense=any&pilimit=50",
            ),
        )
        val q = o.optJSONObject("query") ?: return emptyMap()
        // Map back through Wikipedia's title normalisation and redirects.
        val alias = HashMap<String, String>()
        listOf("normalized", "redirects").forEach { k ->
            q.optJSONArray(k)?.let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { alias[it.optString("to")] = alias[it.optString("from")] ?: it.optString("from") } }
        }
        val out = HashMap<String, String>()
        q.optJSONArray("pages")?.let { a ->
            for (i in 0 until a.length()) {
                val p = a.getJSONObject(i)
                val src = p.optJSONObject("thumbnail")?.optString("source") ?: continue
                val title = p.optString("title")
                out[alias[title] ?: title] = src
            }
        }
        return out
    }

    // ---------- assembling ----------

    /** Award bodies worth a line of their own, in this order; everything else only shows under "All awards". */
    private val ORGS = listOf(
        "Academy Award" to "Academy Awards",
        "Palme d'Or" to "Cannes", "Cannes" to "Cannes",
        "Golden Lion" to "Venice", "Venice" to "Venice",
        "Golden Bear" to "Berlin", "Berlinale" to "Berlin",
        "BAFTA" to "BAFTA", "British Academy" to "BAFTA",
        "Golden Globe" to "Golden Globes",
        "Emmy" to "Emmys",
        "National Film Award" to "National Film Awards",
        "Filmfare" to "Filmfare",
        "Saturn Award" to "Saturn Awards",
    )

    internal fun orgOf(label: String): String? = ORGS.firstOrNull { label.contains(it.first, ignoreCase = true) }?.second

    internal fun awardLines(won: List<String>, nominated: List<String>): List<AwardLine> {
        val order = ORGS.map { it.second }.distinct()
        val w = won.mapNotNull(::orgOf).groupingBy { it }.eachCount()
        val n = nominated.mapNotNull(::orgOf).groupingBy { it }.eachCount()
        return order.filter { it in w || it in n }.map { AwardLine(it, w[it] ?: 0, n[it] ?: 0) }
    }

    private fun build(raw: Raw, names: Map<String, Pair<String, String>>, photos: Map<String, String>, maker: String?, more: List<Related>, kind: Kind): TitleExtras {
        fun label(id: String?) = id?.let { names[it]?.first }
        fun related(id: String?): Related? = id?.let { q -> names[q]?.let { (l, d) -> Related(q, l, kind, Wiki.yearOf(d)) } }
        val won = raw.awards.mapNotNull { label(it) }
        return TitleExtras(
            trailer = raw.trailer,
            cast = raw.cast.mapNotNull { (a, role) -> label(a)?.let { Person(a, it, photos[a].orEmpty(), label(role).orEmpty()) } },
            crew = raw.crew.mapNotNull { (job, ids) -> ids.mapNotNull { label(it) }.takeIf { it.isNotEmpty() }?.let { Credit(job, it) } },
            countries = raw.countries.mapNotNull { label(it) },
            languages = raw.languages.mapNotNull { label(it)?.replaceFirstChar { c -> c.uppercase() } },
            // "Gattaca" alone says little; "the 1997 novel by…" says what it is.
            basedOn = raw.basedOn.mapNotNull { id -> names[id]?.let { (l, d) -> if (d.isNotBlank()) "$l ($d)" else l } },
            series = label(raw.series).orEmpty(),
            follows = related(raw.follows),
            followedBy = related(raw.followedBy),
            awards = awardLines(won, raw.nominations.mapNotNull { label(it) }),
            wins = won,
            scores = raw.scores,
            budget = raw.budget,
            boxOffice = raw.boxOffice,
            imdb = raw.imdb,
            letterboxd = raw.letterboxd,
            moreBy = label(maker).orEmpty(),
            more = more,
        )
    }
}
