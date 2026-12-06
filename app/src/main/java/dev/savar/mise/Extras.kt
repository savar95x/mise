package dev.savar.mise

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Score(val source: String, val value: String)

/**
 * The little a title page shows beyond the basics: critics' scores and the trailer. One Wikidata request,
 * cached on the phone for 30 days, never synced. Deliberately small: Mise is a logger, not an encyclopedia
 * (the owner turned down cast, crew, awards and the like as "just a browser").
 */
data class TitleExtras(
    val fetchedAt: Long = System.currentTimeMillis(),
    val trailer: String = "", // YouTube video id
    val scores: List<Score> = emptyList(),
    val imdb: String = "", // IMDb id, "tt0399295"
) {
    fun toJson(): JSONObject = JSONObject()
        .put("v", Extras.VERSION).put("fetchedAt", fetchedAt).put("trailer", trailer).put("imdb", imdb)
        .put("scores", JSONArray(scores.map { JSONObject().put("source", it.source).put("value", it.value) }))

    companion object {
        fun fromJson(o: JSONObject) = TitleExtras(
            fetchedAt = o.optLong("fetchedAt"),
            trailer = o.optString("trailer"),
            scores = o.optJSONArray("scores").mapObjects { Score(it.optString("source"), it.optString("value")) },
            imdb = o.optString("imdb"),
        )
    }
}

object Extras {
    const val VERSION = 2
    private const val TTL = 30L * 24 * 3600 * 1000
    private const val WD = "https://www.wikidata.org/w/api.php"
    private val mem = HashMap<String, TitleExtras>()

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
        val entity = JSONObject(Http.get("$WD?action=wbgetentities&format=json&ids=${t.qid}&props=claims"))
            .optJSONObject("entities")?.optJSONObject(t.qid) ?: throw IllegalStateException("Not on Wikidata")
        val e = parse(entity)
        mem[t.qid] = e
        runCatching { file(ctx, t.qid).writeText(e.toJson().toString()) }
        e
    }

    /** Screenshots and tests. */
    fun seed(qid: String, e: TitleExtras) { mem[qid] = e }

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
        fun string(p: String): String = statements(p).firstNotNullOfOrNull { value(it) as? String }.orEmpty()

        fun qualifiers(st: JSONObject, q: String): List<Any> {
            val arr = st.optJSONObject("qualifiers")?.optJSONArray(q) ?: return emptyList()
            return (0 until arr.length()).mapNotNull { arr.getJSONObject(it).optJSONObject("datavalue")?.opt("value") }
        }

        fun qualifierId(st: JSONObject, q: String): String? = qualifiers(st, q).firstNotNullOfOrNull { (it as? JSONObject)?.optString("id") }
        fun qualifierTime(st: JSONObject, q: String): String = qualifiers(st, q).firstNotNullOfOrNull { (it as? JSONObject)?.optString("time") }.orEmpty()
    }

    private val REVIEWERS = mapOf("Q105584" to "Rotten Tomatoes", "Q150248" to "Metacritic", "Q37312" to "IMDb")
    private val ORDER = listOf("IMDb", "Rotten Tomatoes", "Metacritic")

    internal fun parse(entity: JSONObject): TitleExtras {
        val c = Claims(entity)
        // The newest score per site. Rotten Tomatoes can list an audience score too; the Tomatometer is the one
        // written as a plain percentage.
        val scores = c.statements("P444").mapNotNull { st ->
            val v = c.value(st) as? String ?: return@mapNotNull null
            val site = c.qualifierId(st, "P447")?.let { REVIEWERS[it] } ?: return@mapNotNull null
            Triple(site, v, c.qualifierTime(st, "P585"))
        }.groupBy { it.first }.mapNotNull { (site, list) ->
            val pick = list.filter { site != "Rotten Tomatoes" || Regex("""^\d+%$""").matches(it.second.trim()) }.ifEmpty { list }
                .maxByOrNull { it.third } ?: return@mapNotNull null
            Score(site, cleanScore(site, pick.second))
        }.sortedBy { ORDER.indexOf(it.source) }
        return TitleExtras(trailer = c.string("P1651"), scores = scores, imdb = c.string("P345"))
    }

    internal fun cleanScore(site: String, v: String): String = when (site) {
        "Metacritic", "IMDb" -> v.substringBefore("/").trim()
        else -> v.trim()
    }
}
