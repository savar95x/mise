package dev.savar.mise

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

data class Score(val source: String, val value: String)

enum class Kind(val label: String, val plural: String) { MOVIE("Film", "Films"), TV("Show", "Shows") }

/**
 * A verdict that isn't a number. "Great in its lane" is how a niche film can be loved without being put next to
 * Interstellar; "All-time" is kept for the ones that are.
 */
enum class Tier(val label: String) {
    ALL_TIME("All-time"),
    GREAT("Great in its lane"),
    GOOD("Good"),
    FINE("Fine"),
    MISS("Not for me"),
}

/** Separate scores, each optional, instead of one lossy rating. */
enum class Axis(val label: String) {
    STORY("Story"),
    DIRECTION("Direction"),
    PERFORMANCES("Performances"),
    SOUND("Sound & score"),
    VISUALS("Visuals"),
    ENGAGEMENT("Engagement"),
}

/** How it was watched. */
enum class Setup(val label: String) {
    UHD("4K"),
    HDR("HDR"),
    SURROUND("Surround"),
    HEADPHONES("Headphones"),
    DARK("Dark room"),
    CINEMA("Cinema"),
    ALONE("Alone"),
    COMPANY("With people"),
}

data class Title(
    val id: String, // "wd:Q13417189" (Wikidata) or "custom:<uuid>"
    val kind: Kind,
    val name: String,
    val year: Int? = null,
    val qid: String = "", // Wikidata id, "Q13417189"
    val wiki: String = "", // English Wikipedia article, "Interstellar (film)"
    val poster: String = "", // image URL (Wikipedia lead image)
    val credit: String = "", // director(s) for films, creator(s) for shows
    val runtime: Int? = null, // minutes; for shows, per episode
    val seasons: Int? = null,
    val genres: List<String> = emptyList(),
    val overview: String = "",
    val watchlistAt: Long? = null, // on the watchlist since
    val note: String = "", // unused since 0.4.2 (the note was dropped); kept so old data still reads
    val scores: List<Score> = emptyList(), // Rotten Tomatoes, Metacritic (from Wikidata)
    val trailer: String = "", // YouTube video id
    val imdb: String = "", // IMDb id, for the rating from [Imdb]
    val detailsAt: Long = 0, // when details were last fetched; 0 = before 0.4.2, refresh once
    val detailsV: Int = 0, // which Wiki.DETAILS_V fetched them; older ones refresh once
    val tagline: String = "", // the poster's tagline (Wikiquote), shown instead of any plot
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
) {
    val onWatchlist get() = watchlistAt != null

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("kind", kind.name).put("name", name).putOpt("year", year).put("qid", qid).put("wiki", wiki)
        .put("poster", poster).put("credit", credit).putOpt("runtime", runtime)
        .putOpt("seasons", seasons).put("genres", JSONArray(genres)).put("overview", overview)
        .putOpt("watchlistAt", watchlistAt).put("note", note)
        .put("scores", JSONArray(scores.map { JSONObject().put("source", it.source).put("value", it.value) }))
        .put("trailer", trailer).put("imdb", imdb).put("detailsAt", detailsAt).put("detailsV", detailsV).put("tagline", tagline)
        .put("updatedAt", updatedAt).put("deleted", deleted)

    companion object {
        fun fromJson(o: JSONObject) = Title(
            id = o.getString("id"),
            kind = runCatching { Kind.valueOf(o.getString("kind")) }.getOrDefault(Kind.MOVIE),
            name = o.optString("name"),
            year = o.optIntOrNull("year"),
            qid = o.optString("qid"),
            wiki = o.optString("wiki"),
            poster = o.optString("poster"),
            credit = o.optString("credit"),
            runtime = o.optIntOrNull("runtime"),
            seasons = o.optIntOrNull("seasons"),
            genres = o.optJSONArray("genres")?.strings() ?: emptyList(),
            overview = o.optString("overview"),
            watchlistAt = if (o.has("watchlistAt") && !o.isNull("watchlistAt")) o.getLong("watchlistAt") else null,
            note = o.optString("note"),
            scores = o.optJSONArray("scores").mapObjects { Score(it.optString("source"), it.optString("value")) },
            trailer = o.optString("trailer"),
            imdb = o.optString("imdb"),
            detailsAt = o.optLong("detailsAt"),
            detailsV = o.optInt("detailsV"),
            tagline = o.optString("tagline"),
            updatedAt = o.optLong("updatedAt"),
            deleted = o.optBoolean("deleted"),
        )

        fun customId() = "custom:" + UUID.randomUUID().toString()
    }
}

/** How well the date of a watch is known. Past watches are often "sometime in 2019" or not at all. */
enum class Precision { DAY, YEAR, UNKNOWN }

/** A voice memo. The audio stays on the phone (files/memos/[file]); only this metadata syncs. */
data class Memo(val file: String, val durationMs: Long, val createdAt: Long) {
    fun toJson(): JSONObject = JSONObject().put("file", file).put("durationMs", durationMs).put("createdAt", createdAt)

    companion object {
        fun fromJson(o: JSONObject) = Memo(o.getString("file"), o.optLong("durationMs"), o.optLong("createdAt"))
    }
}

/**
 * One sitting (or, for a show, one season or stretch of it). Watching again is a new Watch, so earlier thoughts are
 * never lost. A show still in progress is `watching`; finishing it updates the same Watch.
 */
data class Watch(
    val id: String = UUID.randomUUID().toString(),
    val titleId: String,
    val day: Long = LocalDate.now().toEpochDay(), // LocalDate.toEpochDay(); Jan 1 for YEAR, 0 for UNKNOWN
    val precision: Precision = Precision.DAY,
    val seasons: List<Int> = emptyList(), // shows: which seasons this covers, ascending
    val whole: Boolean = false, // shows: the whole thing
    val episodes: String = "", // shows: optional note, "Ep 1–4", "finale"
    val watching: Boolean = false, // shows: still in progress
    val tier: Tier? = null,
    val scores: Map<Axis, Float> = emptyMap(),
    val setup: Set<Setup> = emptySet(),
    val mood: String = "", // state of mind
    val thoughts: String = "", // transcript + typing
    val line: String = "", // optional public line for the story card
    val memos: List<Memo> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(day)
    val dated get() = precision == Precision.DAY
    /** The year it was watched, if known. */
    val year: Int? get() = if (precision == Precision.UNKNOWN) null else date.year

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("titleId", titleId).put("day", day).put("precision", precision.name)
        .put("seasons", JSONArray(seasons)).put("whole", whole).put("episodes", episodes).put("watching", watching)
        .putOpt("tier", tier?.name)
        .put("scores", JSONObject().apply { scores.forEach { (k, v) -> put(k.name, v.toDouble()) } })
        .put("setup", JSONArray(setup.map { it.name })).put("mood", mood).put("thoughts", thoughts).put("line", line)
        .put("memos", JSONArray(memos.map { it.toJson() })).put("createdAt", createdAt).put("updatedAt", updatedAt)
        .put("deleted", deleted)

    companion object {
        fun fromJson(o: JSONObject) = Watch(
            id = o.getString("id"),
            titleId = o.getString("titleId"),
            day = o.optLong("day", LocalDate.now().toEpochDay()),
            precision = Precision.entries.firstOrNull { it.name == o.optString("precision") } ?: Precision.DAY,
            seasons = o.optJSONArray("seasons")?.let { a -> (0 until a.length()).map { a.getInt(it) } }?.sorted() ?: emptyList(),
            whole = o.optBoolean("whole"),
            episodes = o.optString("episodes").ifBlank { o.optString("season") }, // 0.1–0.2 called it "season"
            watching = o.optBoolean("watching"),
            tier = o.optString("tier").takeIf { it.isNotBlank() }?.let { n -> Tier.entries.firstOrNull { it.name == n } },
            scores = o.optJSONObject("scores")?.let { s ->
                s.keys().asSequence().mapNotNull { k ->
                    Axis.entries.firstOrNull { it.name == k }?.let { it to s.getDouble(k).toFloat() }
                }.toMap()
            } ?: emptyMap(),
            setup = o.optJSONArray("setup")?.strings()?.mapNotNull { n -> Setup.entries.firstOrNull { it.name == n } }?.toSet()
                ?: emptySet(),
            mood = o.optString("mood"),
            thoughts = o.optString("thoughts"),
            line = o.optString("line"),
            memos = o.optJSONArray("memos")?.let { a -> (0 until a.length()).map { Memo.fromJson(a.getJSONObject(it)) } }
                ?: emptyList(),
            createdAt = o.optLong("createdAt"),
            updatedAt = o.optLong("updatedAt"),
            deleted = o.optBoolean("deleted"),
        )
    }
}

internal fun JSONObject.optIntOrNull(key: String): Int? = if (has(key) && !isNull(key)) optInt(key) else null
internal fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }

internal fun <T> JSONArray?.mapObjects(f: (JSONObject) -> T): List<T> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { i -> optJSONObject(i)?.let(f) }
