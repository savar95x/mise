package dev.savar.rivedi

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ModelTest {
    @Test fun watchRoundTrips() {
        val w = Fixtures.watchInterstellar
        assertEquals(w, Watch.fromJson(JSONObject(w.toJson().toString())))
    }

    @Test fun titleRoundTrips() {
        val t = Fixtures.arcane.copy(watchlistAt = 42, genres = listOf("Animation"))
        assertEquals(t, Title.fromJson(JSONObject(t.toJson().toString())))
    }

    @Test fun journalRoundTrips() {
        Fixtures.seed()
        val (t, w) = Store.read(Store.json())
        assertEquals(Fixtures.titles.toSet(), t.toSet())
        assertEquals(Fixtures.watches.toSet(), w.toSet())
    }

    @Test fun yearNumberAndRewatch() {
        Fixtures.seed()
        val w = Fixtures.watchInterstellar
        assertTrue(Store.isRewatch(w))
        val expected = Store.diary().count { Store.title(it.titleId)?.kind == Kind.MOVIE && it.date.year == w.date.year && (it.day < w.day || (it.day == w.day && it.createdAt <= w.createdAt)) }
        assertEquals(expected, Store.yearNumber(w))
    }

    @Test fun mergeKeepsNewerAndUnionsMemos() {
        Fixtures.seed()
        val local = Fixtures.watchInterstellar
        val remote = local.copy(thoughts = "edited elsewhere", memos = listOf(Memo("other.m4a", 1000, 9)), updatedAt = local.updatedAt + 10)
        val older = Fixtures.sinners.copy(name = "stale", updatedAt = Fixtures.sinners.updatedAt - 10)
        Store.merge(listOf(older), listOf(remote))
        val merged = Store.watch(local.id)!!
        assertEquals("edited elsewhere", merged.thoughts)
        assertEquals(setOf("other.m4a", "none.m4a", "none2.m4a"), merged.memos.map { it.file }.toSet())
        assertEquals("Sinners", Store.title(Fixtures.sinners.id)!!.name)
    }

    @Test fun wikiKinds() {
        assertEquals(Kind.MOVIE, Wiki.kindOf("2014 film by Christopher Nolan"))
        assertEquals(Kind.MOVIE, Wiki.kindOf("2023 Indian Hindi-language action thriller film directed by Atlee"))
        assertEquals(Kind.TV, Wiki.kindOf("2021 animated television series"))
        assertEquals(Kind.TV, Wiki.kindOf("American science fiction television series"))
        assertEquals(Kind.TV, Wiki.kindOf("2019 American miniseries"))
        assertEquals(Kind.TV, Wiki.kindOf("Indian Hindi-language web series"))
        assertEquals(null, Wiki.kindOf("British-American filmmaker (born 1970)"))
        assertEquals(null, Wiki.kindOf("2014 film score by Hans Zimmer"))
        assertEquals(null, Wiki.kindOf("American actor"))
        assertEquals(null, Wiki.kindOf("Hypothetical tunnel in spacetime"))
        assertEquals(null, Wiki.kindOf(""))
    }

    @Test fun wikiNamesAndYears() {
        assertEquals("Interstellar", Wiki.cleanName("Interstellar (film)"))
        assertEquals("Arcane", Wiki.cleanName("Arcane (TV series)"))
        assertEquals("Up", Wiki.cleanName("Up (2009 film)"))
        assertEquals(2014, Wiki.yearOf("2014 film by Christopher Nolan"))
        assertEquals(null, Wiki.yearOf("American television series"))
        assertEquals("Science fiction", Wiki.cleanGenre("science fiction film"))
        assertEquals("Drama", Wiki.cleanGenre("drama television series"))
    }

    @Test fun wikiSearchParsing() {
        val json = JSONObject(
            """{"query":{"pages":[
              {"pageid":2,"title":"Interstellar","index":1,"description":"Hypothetical travel between stars","pageprops":{"wikibase_item":"Q1"}},
              {"pageid":1,"title":"Interstellar (film)","index":2,"description":"2014 film by Christopher Nolan",
               "thumbnail":{"source":"https://upload.wikimedia.org/x.jpg","width":250,"height":370},"pageprops":{"wikibase_item":"Q13417189"}},
              {"pageid":3,"title":"Interstellar (soundtrack)","index":3,"description":"2014 film score by Hans Zimmer","pageprops":{"wikibase_item":"Q3"}}
            ]}}""",
        )
        val hits = Wiki.parseSearch(json)
        assertEquals(1, hits.size)
        val h = hits[0]
        assertEquals("wd:Q13417189", h.id)
        assertEquals("Interstellar", h.name)
        assertEquals(2014, h.year)
        assertEquals(Kind.MOVIE, h.kind)
        assertEquals("https://upload.wikimedia.org/x.jpg", h.poster)
    }

    @Test fun wikidataFacts() {
        fun item(id: String, rank: String = "normal") = """{"rank":"$rank","mainsnak":{"datavalue":{"value":{"id":"$id"}}}}"""
        fun time(t: String) = """{"rank":"normal","mainsnak":{"datavalue":{"value":{"time":"$t"}}}}"""
        val e = JSONObject(
            """{"labels":{"en":{"value":"Interstellar"}},"claims":{
              "P57":[${item("Q25191")}],
              "P136":[${item("Q471839")},${item("Q130232")},${item("Q999", "deprecated")}],
              "P577":[${time("+2014-11-07T00:00:00Z")},${time("+2014-10-26T00:00:00Z")}],
              "P2047":[{"rank":"normal","mainsnak":{"datavalue":{"value":{"amount":"+169","unit":"http://www.wikidata.org/entity/Q7727"}}}}]
            }}""",
        )
        val f = Wiki.parseEntity(e)
        assertEquals("Interstellar", f.label)
        assertEquals(2014, f.year)
        assertEquals(listOf("Q25191"), f.directors)
        assertEquals(listOf("Q471839", "Q130232"), f.genres)
        assertEquals(169, f.runtime)
        assertEquals(null, f.seasons)
    }

    @Test fun oldSeasonKeyStillReads() {
        val o = Fixtures.watchInterstellar.toJson().put("season", "Ep 3").apply { remove("episodes") }
        assertEquals("Ep 3", Watch.fromJson(o).episodes)
    }

    @Test fun scopeText() {
        val w = Watch(titleId = "x")
        assertEquals("Season 2", Fmt.scope(w.copy(seasons = listOf(2))))
        assertEquals("Seasons 1–3", Fmt.scope(w.copy(seasons = listOf(1, 2, 3))))
        assertEquals("Seasons 1, 3", Fmt.scope(w.copy(seasons = listOf(1, 3))))
        assertEquals("Whole show · finale", Fmt.scope(w.copy(whole = true, episodes = "finale")))
        assertEquals("", Fmt.scope(w))
    }

    @Test fun showSeasonsAreNotRewatches() {
        Fixtures.seed()
        assertEquals(false, Store.isRewatch(Store.watch("w3")!!)) // season 2 after season 1
        val again = Watch(id = "w9", titleId = Fixtures.arcane.id, seasons = listOf(2), createdAt = 99)
        Store.merge(emptyList(), listOf(again))
        assertTrue(Store.isRewatch(Store.watch("w9")!!))
    }

    @Test fun undatedAndWatchingHaveNoYearNumber() {
        Fixtures.seed()
        assertEquals(0, Store.yearNumber(Store.watch("w7")!!))
        assertEquals(0, Store.yearNumber(Store.watch("w8")!!))
        assertEquals(0, Store.yearNumber(Store.watch("w6")!!))
        assertEquals(1, Store.watching().size)
    }

    @Test fun diaryGroups() {
        Fixtures.seed()
        val today = java.time.LocalDate.now()
        val labels = groupDiary(Store.diary().filter { !it.watching }, today).map { it.first }
        assertEquals("Earlier", labels.last())
        assertTrue("Sometime in 2019" in labels)
        val i2019 = labels.indexOf("Sometime in 2019")
        assertTrue(labels.take(i2019).none { it == "Earlier" })
        assertEquals(labels.size, labels.distinct().size)
    }

    @Test fun interstellarRoundTrips() {
        val t = Fixtures.interstellar
        assertEquals(t, Title.fromJson(JSONObject(t.toJson().toString())))
    }

    @Test fun imdbScan() {
        val bytes = java.io.ByteArrayOutputStream().also { bo ->
            java.util.zip.GZIPOutputStream(bo).use { it.write("tconst\taverageRating\tnumVotes\ntt0000001\t5.7\t2100\ntt0816692\t8.7\t2400000\ntt0119177\t7.7\t340000\n".toByteArray()) }
        }.toByteArray()
        assertEquals(mapOf("tt0816692" to "8.7", "tt0119177" to "7.7"), Imdb.scan(bytes.inputStream(), setOf("tt0816692", "tt0119177", "tt9999999")))
    }

    @Test fun extrasParsing() {
        fun score(v: String, by: String, date: String) =
            """{"rank":"normal","mainsnak":{"datavalue":{"value":"$v"}},"qualifiers":{"P447":[{"datavalue":{"value":{"id":"$by"}}}],"P585":[{"datavalue":{"value":{"time":"$date"}}}]}}"""
        val e = JSONObject(
            """{"claims":{
              "P444":[${score("70%", "Q105584", "+2015-01-01T00:00:00Z")},${score("73%", "Q105584", "+2020-01-01T00:00:00Z")},${score("85% (audience)", "Q105584", "+2021-01-01T00:00:00Z")},${score("74/100", "Q150248", "+2020-01-01T00:00:00Z")},${score("8.7/10", "Q37312", "+2020-01-01T00:00:00Z")}],
              "P1651":[{"rank":"normal","mainsnak":{"datavalue":{"value":"abc123"}}}],
              "P345":[{"rank":"normal","mainsnak":{"datavalue":{"value":"tt0816692"}}}]
            }}""",
        )
        val x = Extras.parse(e)
        // IMDb comes from IMDb's own file, not Wikidata.
        assertEquals(listOf(Score("Rotten Tomatoes", "73%"), Score("Metacritic", "74")), x.scores)
        assertEquals("abc123", x.trailer)
        assertEquals("tt0816692", x.imdb)
    }

    @Test fun premiseIsSetUpNotPlot() {
        assertEquals(
            "Set in a dystopian future where Earth is suffering from catastrophic blight and famine, the film follows a group of astronauts who travel through a wormhole near Saturn in search of a new home for mankind.",
            Wiki.premise(Fixtures.interstellar.overview),
        )
        assertEquals(
            "Cage plays an illegal arms dealer with similarities to post-Soviet arms dealer Viktor Bout.",
            Wiki.premise("Lord of War is a 2005 crime drama film written, produced and directed by Andrew Niccol. It stars Nicolas Cage, Jared Leto, Bridget Moynahan, Ethan Hawke and Ian Holm. Cage plays an illegal arms dealer with similarities to post-Soviet arms dealer Viktor Bout. The film was released on September 16, 2005."),
        )
        assertEquals("", Wiki.premise("X is a 2010 film. It stars A and B. It grossed \$5 million."))
        assertEquals(
            "In the film, detectives Park Doo-man (Song) and Seo Tae-yoon (Kim) lead an investigation into a string of rapes and murders taking place in Hwaseong in the late 1980s.",
            Wiki.premise("Memories of Murder is a 2003 South Korean crime thriller film directed by Bong Joon-ho. It stars Song Kang-ho and Kim Sang-kyung. In the film, detectives Park Doo-man (Song) and Seo Tae-yoon (Kim) lead an investigation into a string of rapes and murders taking place in Hwaseong in the late 1980s. It became a cult film."),
        )
    }
    @Test fun oldScoresAndSetupMigrate() {
        val o = JSONObject(
            """{"id":"w","titleId":"t","scores":{"STORY":8.5,"SOUND":10,"ENGAGEMENT":0},"setup":["UHD","SURROUND","DARK","ALONE"]}""",
        )
        val w = Watch.fromJson(o)
        assertEquals(mapOf("screenplay" to 8.5f, "score" to 10f, "engagement" to 1f), w.scores)
        assertEquals("8.5", Scores.text(8.5f))
        assertEquals("7.2", Scores.text(Scores.snap(7.24f))); assertEquals("8", Scores.text(Scores.snap(7.96f)))
        assertEquals(mapOf("screen" to "4K OLED TV", "sound" to "Surround", "light" to "Dark", "company" to "Alone"), w.context)
        // And the new shape round-trips as is.
        val again = Watch.fromJson(w.copy(wanted = "To think", effort = "Needs attention").toJson())
        assertEquals(w.copy(wanted = "To think", effort = "Needs attention"), again)
    }

    @Test fun axesKeepOrderAndPickUpNewOnes() {
        assertEquals(listOf("overall", "engagement", "memorable"), Axes.BUILT_IN.take(3).map { it.id })
        // Saved before 0.15: Overall arrives first and on, Memorable on right after Engagement, the rest at the end, off.
        val saved = listOf(AxisDef("visuals", "Visuals"), AxisDef("c:1", "Moral", custom = true), AxisDef("engagement", "Engagement", on = false))
        val m = Axes.merge(saved)
        assertEquals(listOf("overall", "visuals", "c:1", "engagement", "memorable"), m.take(5).map { it.id })
        assertTrue(m[0].on && m[4].on)
        assertEquals(Axes.BUILT_IN.size + 1, m.size)
        assertTrue(m.drop(5).none { it.on })
        assertEquals(AxisDef("c:1", "Moral", custom = true), AxisDef.fromJson(saved[1].toJson()))
        // Saved since: left alone.
        assertEquals(m, Axes.merge(m))
    }

    @Test fun presetsRoundTrip() {
        val p = Preset("My room", mapOf("screen" to "Laptop", "sound" to "Speaker", "light" to "Dark"))
        assertEquals(p, Preset.fromJson(p.toJson()))
    }

    @Test fun resamplesTo16kMono() {
        val out = java.io.ByteArrayOutputStream()
        val rs = To16k(48_000, 2, { b, n -> out.write(b, 0, n) })
        // 48 kHz stereo: 6 frames (L, R) = 2 output samples, each the average of 3 frames of (L+R)/2.
        val pcm = java.nio.ByteBuffer.allocate(6 * 2 * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        listOf(100, 300, 100, 300, 100, 300, 1000, 1000, 2000, 2000, 3000, 3000).forEach { pcm.putShort(it.toShort()) }
        pcm.flip()
        rs.push(pcm)
        val r = java.nio.ByteBuffer.wrap(out.toByteArray()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(4, out.size())
        assertEquals(200, r.short.toInt())
        assertEquals(2000, r.short.toInt())
    }

    @Test fun watchlistSections() {
        val today = java.time.LocalDate.of(2026, 12, 8)
        fun at(y: Int, m: Int) = java.time.LocalDate.of(y, m, 3).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val ts = listOf(
            Title(id = "a", kind = Kind.MOVIE, name = "Alpha", year = 1952, watchlistAt = at(2026, 12)),
            Title(id = "b", kind = Kind.MOVIE, name = "The Beta", year = 2017, watchlistAt = at(2026, 11)),
            Title(id = "c", kind = Kind.MOVIE, name = "Gamma", year = 2014, watchlistAt = at(2026, 3)),
            Title(id = "d", kind = Kind.MOVIE, name = "Delta", year = 2025, watchlistAt = at(2025, 6)),
        )
        assertEquals(
            listOf("This month", "Last month", "March", "June 2025"),
            sections(ts, ListSort.ADDED_NEW, today).map { it.first },
        )
        assertEquals(listOf("2020s", "2010s", "1950s"), sections(ts, ListSort.YEAR_NEW, today).map { it.first })
        assertEquals(listOf("Alpha", "The Beta", "Delta", "Gamma"), sections(ts, ListSort.TITLE, today).single().second.map { it.name })
    }

    @Test fun releaseDatePrefersIndia() {
        fun st(time: String, place: String?, precision: Int = 11) = JSONObject().put("rank", "normal").put(
            "mainsnak", JSONObject().put("datavalue", JSONObject().put("value", JSONObject().put("time", time).put("precision", precision))),
        ).apply {
            if (place != null) put("qualifiers", JSONObject().put("P291", org.json.JSONArray().put(JSONObject().put("datavalue", JSONObject().put("value", JSONObject().put("id", place))))))
        }
        fun entity(vararg s: JSONObject) = JSONObject().put("claims", JSONObject().put("P577", org.json.JSONArray().apply { s.forEach { put(it) } }))
        val festival = st("+2026-09-02T00:00:00Z", null)
        val us = st("+2026-11-26T00:00:00Z", "Q30")
        val india = st("+2026-11-27T00:00:00Z", "Q668")
        assertEquals("2026-11-27", Extras.parse(entity(festival, us, india)).released)
        assertEquals("2026-11-26", Extras.parse(entity(festival, us)).released)
        assertEquals("2026-09-02", Extras.parse(entity(festival)).released)
        assertEquals("2014", Extras.parse(entity(st("+2014-00-00T00:00:00Z", null, 9))).released)

        val t = Title(id = "x", kind = Kind.MOVIE, name = "X", year = 2026, released = "2026-11-27")
        assertEquals("Out 27 Nov 2026", Story.releaseLine(t, java.time.LocalDate.of(2026, 12, 1).minusDays(10)))
        assertEquals("Released 27 Nov 2026", Story.releaseLine(t, java.time.LocalDate.of(2026, 12, 8)))
        assertEquals("First aired Jan 2008", Story.releaseLine(t.copy(kind = Kind.TV, released = "2008-01"), java.time.LocalDate.of(2026, 12, 8)))
    }

    @Test fun rankingByVerdictThenHeadline() {
        val d = java.time.LocalDate.of(2026, 12, 1).toEpochDay()
        val ws = listOf(
            Watch(id = "a", titleId = "a", day = d, tier = Tier.GOOD, scores = mapOf("engagement" to 9f)),
            Watch(id = "b", titleId = "b", day = d, tier = Tier.ALL_TIME, scores = mapOf("engagement" to 7f)),
            Watch(id = "c", titleId = "c", day = d, tier = Tier.ALL_TIME, scores = mapOf("engagement" to 9.5f)),
            Watch(id = "d", titleId = "d", day = d, scores = mapOf("engagement" to 10f)),
            Watch(id = "e", titleId = "e", day = d, tier = Tier.GOOD),
        )
        val g = groupByRating(ws, "engagement")
        assertEquals(listOf("All-time", "Good", "No verdict"), g.map { it.first })
        assertEquals(listOf("c", "b"), g[0].second.map { it.id })
        assertEquals(listOf("a", "e"), g[1].second.map { it.id })
    }
}
