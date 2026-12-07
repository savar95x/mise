package dev.savar.mise

import java.time.LocalDate

/** Sample journal for tests and screenshots. */
object Fixtures {
    private fun day(daysAgo: Long) = LocalDate.now().minusDays(daysAgo).toEpochDay()

    val interstellar = Title("wd:Q13417189", Kind.MOVIE, "Interstellar", 2014, qid = "Q13417189", credit = "Christopher Nolan", runtime = 169,
        scores = listOf(Score("Rotten Tomatoes", "73%"), Score("Metacritic", "74")), trailer = "zSWdZVtXT7E", imdb = "tt0816692",
        detailsAt = Long.MAX_VALUE / 2, detailsV = Wiki.DETAILS_V, tagline = "Mankind was born on Earth. It was never meant to die here.",
        genres = listOf("Adventure", "Drama", "Science Fiction"),
        overview = "Interstellar is a 2014 epic science fiction film directed by Christopher Nolan. It stars Matthew McConaughey, Anne Hathaway and Jessica Chastain. Set in a dystopian future where Earth is suffering from catastrophic blight and famine, the film follows a group of astronauts who travel through a wormhole near Saturn in search of a new home for mankind. Cooper eventually sacrifices himself in the black hole.")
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
        scores = mapOf("engagement" to 9f, "direction" to 9.5f, "score" to 10f),
        context = mapOf("screen" to "4K OLED TV", "sound" to "Headphones", "light" to "Dark", "company" to "Alone", "attention" to "Uninterrupted"),
        wanted = "To be blown away", energy = "Tired", effort = "Demanding, worth it", bestWith = "A cinema",
        mood = "Wiped out after placement prep, wanted something enormous",
        thoughts = "Third time and the docking scene still wrecks me. The organ does half the work. People who say the love speech ruins it are watching for the plot, not the film.",
        line = "Still the docking scene.",
        memos = listOf(Memo("none.m4a", 214_000, 0), Memo("none2.m4a", 61_000, 1)),
        createdAt = 3,
    )

    val watches = listOf(
        Watch(id = "w0", titleId = interstellar.id, day = day(400), tier = Tier.ALL_TIME, createdAt = 1),
        watchInterstellar,
        Watch(id = "w2", titleId = sinners.id, day = day(3), tier = Tier.GREAT, context = mapOf("screen" to "Cinema", "sound" to "Cinema", "company" to "Friends"), line = "Go in loud.", thoughts = "Loud, sweaty, alive.", createdAt = 2),
        Watch(id = "w3", titleId = arcane.id, day = day(9), seasons = listOf(2), tier = Tier.ALL_TIME, createdAt = 4),
        Watch(id = "w3a", titleId = arcane.id, day = day(30), seasons = listOf(1), tier = Tier.GREAT, createdAt = 3),
        Watch(id = "w6", titleId = andor.id, day = day(5), seasons = listOf(2), episodes = "Ep 1–6", watching = true, createdAt = 7),
        Watch(id = "w7", titleId = poets.id, day = java.time.LocalDate.of(2019, 1, 1).toEpochDay(), precision = Precision.YEAR, tier = Tier.GREAT, createdAt = 8),
        Watch(id = "w8", titleId = darkKnight.id, day = 0, precision = Precision.UNKNOWN, createdAt = 9),
        Watch(id = "w4", titleId = dunkirk.id, day = day(40), tier = Tier.GREAT, createdAt = 5),
        Watch(id = "w5", titleId = shutter.id, day = day(44), tier = Tier.GOOD, createdAt = 6),
    )

    fun seed() {
        Images.offline = true
        Images.fake = null
        Imdb.seed(mapOf("tt0816692" to "8.7"))
        Store.seed(titles, watches)
    }
}
