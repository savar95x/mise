package dev.savar.mise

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
        assertEquals(setOf("other.m4a", "none.m4a"), merged.memos.map { it.file }.toSet())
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
}
