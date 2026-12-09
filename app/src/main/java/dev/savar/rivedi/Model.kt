package dev.savar.rivedi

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

/**
 * A score you rate films on (Settings → Scores), 1–10. Built-ins have fixed ids; ones you add are "c:<uuid>".
 * Engagement leads by default: it's the one the owner values most.
 */
data class AxisDef(val id: String, val label: String, val on: Boolean = true, val custom: Boolean = false) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("label", label).put("on", on).put("custom", custom)

    companion object {
        fun fromJson(o: JSONObject) = AxisDef(o.getString("id"), o.optString("label"), o.optBoolean("on", true), o.optBoolean("custom"))
    }
}

/** Your scores: 1 to 10 to one decimal (7.8 sits between Black Panther's 7.5 and Shutter Island's 8). */
object Scores {
    fun snap(v: Float): Float = (Math.round(v * 10) / 10f).coerceIn(1f, 10f)
    /** 7 → "7", 7.8 → "7.8" (no locale commas, no float noise). */
    fun text(v: Float): String {
        val t = Math.round(v * 10)
        return if (t % 10 == 0) (t / 10).toString() else "${t / 10}.${t % 10}"
    }
}

object Axes {
    val BUILT_IN = listOf(
        AxisDef("overall", "Overall"),
        AxisDef("engagement", "Engagement"),
        AxisDef("memorable", "Memorable"),
        AxisDef("direction", "Direction"),
        AxisDef("screenplay", "Screenplay"),
        AxisDef("performances", "Performances"),
        AxisDef("score", "Music & score"),
        AxisDef("visuals", "Visuals"),
        AxisDef("dialogue", "Dialogue", on = false),
        AxisDef("meaning", "Meaning", on = false),
        AxisDef("impact", "Emotional impact", on = false),
        AxisDef("rewatch", "Rewatchability", on = false),
    )

    /** Score names before 0.6 → their ids now ("Story" became part of Screenplay). */
    internal val LEGACY = mapOf(
        "STORY" to "screenplay", "DIRECTION" to "direction", "PERFORMANCES" to "performances",
        "SOUND" to "score", "VISUALS" to "visuals", "ENGAGEMENT" to "engagement",
    )

    /** A line under the slider when you log, for the scores whose question isn't obvious from the name. */
    val HINTS = mapOf(
        "overall" to "Your rating of the film",
        "engagement" to "While watching: how gripped you were",
        "memorable" to "A few days later: how much it has stayed with you",
    )

    /**
     * Saved order and switches, plus any built-in added since (off), plus your own. Overall and Memorable (0.15)
     * arrive on, in their places: Overall first (the headline), Memorable right after Engagement.
     */
    fun merge(saved: List<AxisDef>): List<AxisDef> {
        if (saved.isEmpty()) return BUILT_IN
        val ids = saved.map { it.id }.toSet()
        val out = (saved + BUILT_IN.filter { it.id !in ids && it.id != "overall" && it.id != "memorable" }.map { it.copy(on = false) }).toMutableList()
        if ("memorable" !in ids) out.add(out.indexOfFirst { it.id == "engagement" } + 1, BUILT_IN.first { it.id == "memorable" })
        if ("overall" !in ids) out.add(0, BUILT_IN.first { it.id == "overall" })
        return out
    }
}

/** One part of how you watched, e.g. Light: Dark / Dim, warm / Lights on. You can add your own options. */
data class Dimension(val id: String, val label: String, val options: List<String>)

/** A saved combination for one tap: "My room": Laptop · Speaker · Dark · Alone. */
data class Preset(val name: String, val values: Map<String, String>) {
    fun toJson(): JSONObject = JSONObject().put("name", name).put("values", JSONObject(values as Map<*, *>))

    companion object {
        fun fromJson(o: JSONObject) = Preset(
            o.optString("name"),
            o.optJSONObject("values")?.let { v -> v.keys().asSequence().associateWith { v.getString(it) } } ?: emptyMap(),
        )
    }
}

object Watching {
    val DIMENSIONS = listOf(
        Dimension("screen", "Screen", listOf("4K OLED TV", "Laptop", "Phone", "Projector", "Cinema", "IMAX")),
        Dimension("sound", "Sound", listOf("TV speakers", "Speaker", "Soundbar", "Surround", "Headphones", "Earbuds", "Laptop speakers", "Cinema")),
        Dimension("light", "Light", listOf("Dark", "Dim, warm", "Lights on")),
        Dimension("company", "Company", listOf("Alone", "Partner", "Friends", "Family", "A crowd")),
        Dimension("attention", "Attention", listOf("Uninterrupted", "A few interruptions", "People coming and going", "Half-watching")),
        Dimension("place", "Place", listOf("My room", "Friend's room", "Living room", "Cinema", "Travelling")),
    )

    // Going in (you), and what the film asks (the film).
    val WANTED = listOf("Something easy", "To think", "To be blown away", "To watch with people", "A comfort rewatch")
    val ENERGY = listOf("Fresh", "Tired", "Distracted")
    val EFFORT = listOf("Easy watch", "Needs attention", "Demanding, worth it")
    val BEST_WITH = listOf("Alone", "One person", "A group", "A cinema")

    /** The old fixed chips (before 0.6) as dimension values. */
    internal fun fromLegacy(names: List<String>): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        names.forEach { n ->
            when (n) {
                "UHD", "HDR" -> m.putIfAbsent("screen", "4K OLED TV")
                "SURROUND" -> m["sound"] = "Surround"
                "HEADPHONES" -> m["sound"] = "Headphones"
                "DARK" -> m["light"] = "Dark"
                "CINEMA" -> { m["screen"] = "Cinema"; m["sound"] = "Cinema"; m["place"] = "Cinema" }
                "ALONE" -> m["company"] = "Alone"
                "COMPANY" -> m["company"] = "Friends"
            }
        }
        return m
    }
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
    val released: String = "", // "2026-11-26", "2026-11" or "2026": India's release if known, else the US's, else the first
    val detailsAt: Long = 0, // when details were last fetched; 0 = before 0.4.2, refresh once
    val detailsV: Int = 0, // which Wiki.DETAILS_V fetched them; older ones refresh once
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
        .put("trailer", trailer).put("imdb", imdb).put("released", released).put("detailsAt", detailsAt).put("detailsV", detailsV)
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
            released = o.optString("released"),
            detailsAt = o.optLong("detailsAt"),
            detailsV = o.optInt("detailsV"),
            updatedAt = o.optLong("updatedAt"),
            deleted = o.optBoolean("deleted"),
        )

        fun customId() = "custom:" + UUID.randomUUID().toString()
    }
}

/** How well the date of a watch is known. Past watches are often "sometime in 2019" or not at all. */
enum class Precision { DAY, YEAR, UNKNOWN }

/** A voice memo: the audio is files/memos/[file] (.ogg Opus, or .m4a before 0.8), and in Drive when that is on; this metadata syncs with the text. */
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
    val scores: Map<String, Float> = emptyMap(), // AxisDef id → 1..10, one decimal
    val context: Map<String, String> = emptyMap(), // Dimension id → option ("light" → "Dark")
    val wanted: String = "", // going in: what you wanted from it
    val energy: String = "", // going in: fresh / tired / distracted
    val effort: String = "", // what the film asks: easy watch … demanding
    val bestWith: String = "", // what the film asks: alone … a cinema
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
        .put("scores", JSONObject().apply { scores.forEach { (k, v) -> put(k, v.toDouble()) } })
        .put("context", JSONObject(context as Map<*, *>)).put("wanted", wanted).put("energy", energy)
        .put("effort", effort).put("bestWith", bestWith).put("mood", mood).put("thoughts", thoughts).put("line", line)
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
            // Before 0.6 the keys were enum names; values are 1–10 (halves until 0.13, tenths since).
            scores = o.optJSONObject("scores")?.let { s ->
                s.keys().asSequence().associate { k -> (Axes.LEGACY[k] ?: k) to Scores.snap(s.getDouble(k).toFloat()) }
            } ?: emptyMap(),
            context = o.optJSONObject("context")?.let { c -> c.keys().asSequence().associateWith { c.getString(it) } }
                ?: Watching.fromLegacy(o.optJSONArray("setup")?.strings() ?: emptyList()),
            wanted = o.optString("wanted"),
            energy = o.optString("energy"),
            effort = o.optString("effort"),
            bestWith = o.optString("bestWith"),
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
