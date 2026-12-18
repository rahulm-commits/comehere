package com.example.model

enum class PlatoGameType(
    val id: String,
    val title: String,
    val subtitle: String,
    val playersLabel: String,
    val badge: String,
    val category: String
) {
    CARROMS("carroms", "Carroms", "Flick striker & sink coins", "2–4 Players", "Classic", "Board"),
    LUDO("ludo", "Ludo", "Roll 6 & race tokens home", "2 Players", "Popular", "Board"),
    OCHO("ocho", "Ocho", "Match color or value cards", "2 Players", "Card", "Card"),
    CHESS("chess", "Chess", "Checkmate on 8x8 board", "2 Players", "Strategy", "Strategy"),
    CHECKERS("checkers", "Checkers", "Diagonal jumps & kings", "2 Players", "Classic", "Board"),
    FOUR_IN_A_ROW("four_in_a_row", "4 in a Row", "Drop discs, connect 4", "2 Players", "Quick", "Strategy"),
    REVERSI("reversi", "Reversi", "Flip & capture corners", "2 Players", "Tactical", "Strategy"),
    SEA_BATTLE("sea_battle", "Sea Battle", "Sink the hidden fleet", "2 Players", "Naval", "Strategy"),
    DOTS_AND_BOXES("dots_and_boxes", "Dots & Boxes", "Claim boxes with lines", "2 Players", "Brainy", "Board"),
    BANKROLL("bankroll", "Bankroll", "Buy tiles & collect rent", "2 Players", "Tycoon", "Party"),
    WORD_GUESS("word_guess", "Word Guess", "Guess the 5-letter word", "Solo / Duel", "Word", "Party");

    companion object {
        fun fromId(id: String): PlatoGameType =
            entries.firstOrNull { it.id == id } ?: CARROMS
    }
}

object StarterCatalog {
    val INTEREST_SUGGESTIONS = listOf(
        "Photography", "Indie Music", "Coffee", "Cinema", "Travel",
        "Gaming", "Guitar", "Co-working", "Art", "Fitness",
        "Podcasts", "35mm Film", "Tech", "Cooking", "Night Walks"
    )

    val STARTER_PROFILES: List<PublicProfile> = listOf(
        PublicProfile(
            uid = "community_richa",
            displayName = "Richa",
            username = "richa_v",
            age = 20,
            location = "Bengaluru, IN",
            bio = "Design student, iced matcha enthusiast, always down for late-night voice rooms and film recs.",
            socialHandle = "richa.frames",
            socialPlatform = "instagram",
            photoUrl = "res://portrait_1",
            photos = listOf("res://portrait_1", "res://portrait_3"),
            interests = listOf("Photography", "Indie Music", "Coffee"),
            isDiscoverable = true,
            isBoosted = true,
            isStarter = true
        ),
        PublicProfile(
            uid = "community_lucas",
            displayName = "Lucas",
            username = "lucas_sky",
            age = 22,
            location = "London, UK",
            bio = "Rooftop sunsets, indie gigs, and debating terrible movie endings in live audio rooms.",
            socialHandle = "lucas.rooftop",
            socialPlatform = "instagram",
            photoUrl = "res://portrait_2",
            photos = listOf("res://portrait_2", "res://portrait_6"),
            interests = listOf("Cinema", "Travel", "Live Debates"),
            isDiscoverable = true,
            isBoosted = false,
            isStarter = true
        ),
        PublicProfile(
            uid = "community_hana",
            displayName = "Hana",
            username = "hana_studio",
            age = 21,
            location = "Seoul, KR",
            bio = "Making lo-fi beats and sketching late at night. Jump into a game room if you want to hang out.",
            socialHandle = "hanabeats",
            socialPlatform = "snapchat",
            photoUrl = "res://portrait_3",
            photos = listOf("res://portrait_3", "res://portrait_5"),
            interests = listOf("Music Prod", "Art", "Co-working"),
            isDiscoverable = true,
            isBoosted = true,
            isStarter = true
        ),
        PublicProfile(
            uid = "community_malik",
            displayName = "Malik",
            username = "malik_sound",
            age = 23,
            location = "Toronto, CA",
            bio = "Podcasting, guitar loops, and late-night trivia lives. Say hi without being awkward.",
            socialHandle = "malikwaves",
            socialPlatform = "instagram",
            photoUrl = "res://portrait_4",
            photos = listOf("res://portrait_4", "res://portrait_2"),
            interests = listOf("Guitar", "Podcasts", "Gaming"),
            isDiscoverable = true,
            isBoosted = false,
            isStarter = true
        ),
        PublicProfile(
            uid = "community_claire",
            displayName = "Claire",
            username = "claire_coast",
            age = 20,
            location = "Santa Cruz, US",
            bio = "Coastal walks, film photography, and finding new playlists from friends online.",
            socialHandle = "claire.35mm",
            socialPlatform = "snapchat",
            photoUrl = "res://portrait_5",
            photos = listOf("res://portrait_5", "res://portrait_1"),
            interests = listOf("35mm Film", "Surf", "Playlists"),
            isDiscoverable = true,
            isBoosted = false,
            isStarter = true
        ),
        PublicProfile(
            uid = "community_noah",
            displayName = "Noah",
            username = "noah_street",
            age = 24,
            location = "Dublin, IE",
            bio = "Night street walks, espresso, and hosting random Q&A live streams.",
            socialHandle = "noah.dub",
            socialPlatform = "instagram",
            photoUrl = "res://portrait_6",
            photos = listOf("res://portrait_6", "res://portrait_4"),
            interests = listOf("Street Photo", "Tech", "Coffee"),
            isDiscoverable = true,
            isBoosted = false,
            isStarter = true
        )
    )

    val STARTER_PORTRAIT_KEYS = listOf(
        "res://portrait_1",
        "res://portrait_2",
        "res://portrait_3",
        "res://portrait_4",
        "res://portrait_5",
        "res://portrait_6"
    )
}
