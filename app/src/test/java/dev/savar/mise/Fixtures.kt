package dev.savar.mise

import java.time.LocalDate

/** Sample journal for tests and screenshots. */
object Fixtures {
    private fun day(daysAgo: Long) = LocalDate.now().minusDays(daysAgo).toEpochDay()

    val interstellar = Title("wd:Q13417189", Kind.MOVIE, "Interstellar", 2014, qid = "Q13417189", credit = "Christopher Nolan", runtime = 169,
        genres = listOf("Adventure", "Drama", "Science Fiction"),
        overview = "The adventures of a group of explorers who make use of a newly discovered wormhole to surpass the limitations on human space travel.")
    val dunkirk = Title("wd:Q24053263", Kind.MOVIE, "Dunkirk", 2017, qid = "Q24053263", credit = "Christopher Nolan", runtime = 107)
    val sinners = Title("wd:Q116767453", Kind.MOVIE, "Sinners", 2025, qid = "Q116767453", credit = "Ryan Coogler", runtime = 138)
    val arcane = Title("wd:Q65047353", Kind.TV, "Arcane", 2021, qid = "Q65047353", credit = "Christian Linke, Alex Yee", seasons = 2)
    val shutter = Title("wd:Q210364", Kind.MOVIE, "Shutter Island", 2010, qid = "Q210364", credit = "Martin Scorsese", runtime = 138)
    val godfather = Title("wd:Q47703", Kind.MOVIE, "The Godfather", 1972, qid = "Q47703", credit = "Francis Ford Coppola", watchlistAt = 5)
    val odyssey = Title("wd:Q103474", Kind.MOVIE, "2001: A Space Odyssey", 1968, qid = "Q103474", credit = "Stanley Kubrick", watchlistAt = 4)
    val samurai = Title("wd:Q189540", Kind.MOVIE, "Seven Samurai", 1954, qid = "Q189540", credit = "Akira Kurosawa", watchlistAt = 3)
    val severance = Title("wd:Q105095427", Kind.TV, "Severance", 2022, qid = "Q105095427", credit = "Dan Erickson", watchlistAt = 2)
    val chinatown = Title("wd:Q471716", Kind.MOVIE, "Chinatown", 1974, qid = "Q471716", credit = "Roman Polanski", watchlistAt = 1)

    val andor = Title("wd:Q65088098", Kind.TV, "Andor", 2022, qid = "Q65088098", credit = "Tony Gilroy", seasons = 2)
    val poets = Title("wd:Q208263", Kind.MOVIE, "Dead Poets Society", 1989, qid = "Q208263", credit = "Peter Weir")
    val darkKnight = Title("wd:Q163872", Kind.MOVIE, "The Dark Knight", 2008, qid = "Q163872", credit = "Christopher Nolan")

    val titles = listOf(interstellar, dunkirk, sinners, arcane, shutter, godfather, odyssey, samurai, severance, chinatown, andor, poets, darkKnight)

    val watchInterstellar = Watch(
        id = "w1", titleId = interstellar.id, day = day(0), tier = Tier.ALL_TIME,
        scores = mapOf(Axis.DIRECTION to 9.5f, Axis.SOUND to 10f, Axis.ENGAGEMENT to 9f),
        setup = setOf(Setup.UHD, Setup.SURROUND, Setup.DARK, Setup.ALONE),
        mood = "Wiped out after placement prep, wanted something enormous",
        thoughts = "Third time and the docking scene still wrecks me. The organ does half the work. People who say the love speech ruins it are watching for the plot, not the film.",
        line = "Still the docking scene.",
        memos = listOf(Memo("none.m4a", 214_000, 0)),
        createdAt = 3,
    )

    val watches = listOf(
        Watch(id = "w0", titleId = interstellar.id, day = day(400), tier = Tier.ALL_TIME, createdAt = 1),
        watchInterstellar,
        Watch(id = "w2", titleId = sinners.id, day = day(3), tier = Tier.GREAT, setup = setOf(Setup.CINEMA), thoughts = "Loud, sweaty, alive.", createdAt = 2),
        Watch(id = "w3", titleId = arcane.id, day = day(9), seasons = listOf(2), tier = Tier.ALL_TIME, createdAt = 4),
        Watch(id = "w3a", titleId = arcane.id, day = day(30), seasons = listOf(1), tier = Tier.GREAT, createdAt = 3),
        Watch(id = "w6", titleId = andor.id, day = day(5), seasons = listOf(2), episodes = "Ep 1–6", watching = true, createdAt = 7),
        Watch(id = "w7", titleId = poets.id, day = java.time.LocalDate.of(2019, 1, 1).toEpochDay(), precision = Precision.YEAR, tier = Tier.GREAT, createdAt = 8),
        Watch(id = "w8", titleId = darkKnight.id, day = 0, precision = Precision.UNKNOWN, createdAt = 9),
        Watch(id = "w4", titleId = dunkirk.id, day = day(40), tier = Tier.GREAT, createdAt = 5),
        Watch(id = "w5", titleId = shutter.id, day = day(44), tier = Tier.GOOD, createdAt = 6),
    )

    val interstellarExtras = TitleExtras(
        trailer = "zSWdZVtXT7E",
        cast = listOf(
            Person("Q190794", "Matthew McConaughey", role = "Cooper"),
            Person("Q37876", "Anne Hathaway", role = "Brand"),
            Person("Q30875", "Jessica Chastain", role = "Murph"),
            Person("Q129591", "Michael Caine", role = "Professor Brand"),
            Person("Q211082", "Casey Affleck"),
        ),
        crew = listOf(
            Credit("Directed by", listOf("Christopher Nolan")),
            Credit("Written by", listOf("Jonathan Nolan", "Christopher Nolan")),
            Credit("Music", listOf("Hans Zimmer")),
            Credit("Cinematography", listOf("Hoyte van Hoytema")),
            Credit("Editing", listOf("Lee Smith")),
        ),
        countries = listOf("United States", "United Kingdom"),
        languages = listOf("English"),
        awards = listOf(AwardLine("Academy Awards", 1, 5), AwardLine("BAFTA", 1, 4)),
        wins = listOf("Academy Award for Best Visual Effects", "BAFTA Award for Best Special Visual Effects"),
        scores = listOf(Score("Rotten Tomatoes", "73%"), Score("Metacritic", "74"), Score("IMDb", "8.7")),
        budget = "$165M",
        boxOffice = "$758M",
        imdb = "tt0816692",
        letterboxd = "interstellar",
        moreBy = "Christopher Nolan",
        more = listOf(
            Related("Q116767451", "Oppenheimer", Kind.MOVIE, 2023),
            Related("Q63985561", "Tenet", Kind.MOVIE, 2020),
            Related("Q24053263", "Dunkirk", Kind.MOVIE, 2017),
            Related("Q163872", "The Dark Knight", Kind.MOVIE, 2008),
        ),
    )

    fun seed() {
        Images.offline = true
        Extras.seed(interstellar.qid, interstellarExtras)
        Store.seed(titles, watches)
    }
}
