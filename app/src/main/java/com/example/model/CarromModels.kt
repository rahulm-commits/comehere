package com.example.model

import androidx.compose.ui.graphics.Color
import com.google.firebase.Timestamp

enum class CarromRuleset(val raw: String, val label: String) {
    OFFICIAL("official", "Official ICF"),
    CASUAL("casual", "Casual");

    companion object {
        fun fromRaw(raw: String?): CarromRuleset =
            if (raw == "casual") CASUAL else OFFICIAL
    }
}

enum class CarromMode(val raw: String, val label: String) {
    PRACTICE("practice", "Practice vs AI"),
    QUICK_1V1("quick_1v1", "Quick 1v1"),
    DOUBLES("doubles", "Doubles 2v2"),
    FRIENDS("friends", "Pass & Play 1v1")
}

enum class CoinKind {
    WHITE, BLACK, QUEEN, STRIKER
}

data class CarromCoin(
    val id: String,
    val kind: CoinKind,
    val x: Float,
    val y: Float,
    val vx: Float = 0f,
    val vy: Float = 0f,
    val radius: Float,
    val pocketed: Boolean = false
)

data class CarromProfileDoc(
    val uid: String = "",
    val displayName: String = "",
    val username: String = "",
    val photoUrl: String = "",
    val xp: Int = 0,
    val level: Int = 1,
    val elo: Int = 1000,
    val wins: Int = 0,
    val losses: Int = 0,
    val matchesPlayed: Int = 0,
    val coinsPocketed: Int = 0,
    val queensCovered: Int = 0,
    val winStreak: Int = 0,
    val bestStreak: Int = 0,
    val equippedStriker: String = "ivory_star",
    val equippedBoard: String = "classic_birch",
    val badges: List<String> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class CarromVaultDoc(
    val uid: String = "",
    val virtualCoins: Int = 250,
    val unlockedStrikers: List<String> = listOf("ivory_star"),
    val unlockedBoards: List<String> = listOf("classic_birch"),
    val lastDailyClaimDate: String = "",
    val dailyStreak: Int = 0,
    val blockedUids: List<String> = emptyList(),
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class CarromMatchHistoryDoc(
    val id: String = "",
    val matchId: String = "",
    val mode: String = "practice",
    val ruleset: String = "official",
    val participantUids: List<String> = emptyList(),
    val winnerUid: String = "",
    val winnerName: String = "",
    val shotsCount: Int = 0,
    val durationSec: Int = 0,
    val summary: String = "",
    val createdAt: Timestamp? = null
)

data class CarromReportItem(
    val id: String = "",
    val reporterUid: String = "",
    val targetUid: String = "",
    val matchId: String = "",
    val reason: String = "",
    val createdAt: Timestamp? = null
)

data class CarromBoardThemeSpec(
    val id: String,
    val name: String,
    val price: Int,
    val subtitle: String,
    val frameDark: Color,
    val frameMid: Color,
    val bedCenter: Color,
    val bedEdge: Color,
    val lineStroke: Color,
    val accentFill: Color,
    val compassPrimary: Color
)

data class CarromStrikerSkinSpec(
    val id: String,
    val name: String,
    val price: Int,
    val subtitle: String,
    val fillLight: Color,
    val fillEdge: Color,
    val rimStroke: Color,
    val emblemFill: Color
)

data class CarromAchievementSpec(
    val id: String,
    val name: String,
    val description: String
)

object CarromCatalog {
    val DAILY_REWARD_AMOUNTS = listOf(50, 75, 100, 125, 160, 200, 300)

    val BOARD_THEMES = listOf(
        CarromBoardThemeSpec(
            id = "classic_birch",
            name = "Classic Walnut & Birch",
            price = 0,
            subtitle = "Traditional tournament honey birch",
            frameDark = Color(0xFF231006),
            frameMid = Color(0xFF432210),
            bedCenter = Color(0xFFEBC69B),
            bedEdge = Color(0xFFC99660),
            lineStroke = Color(0xFF644127),
            accentFill = Color(0xFFE07C53),
            compassPrimary = Color(0xFFCB523A)
        ),
        CarromBoardThemeSpec(
            id = "royal_rosewood",
            name = "Royal Rosewood",
            price = 250,
            subtitle = "Deep crimson rails & champagne maple",
            frameDark = Color(0xFF1C090A),
            frameMid = Color(0xFF4A181C),
            bedCenter = Color(0xFFF2DFC6),
            bedEdge = Color(0xFFCBA779),
            lineStroke = Color(0xFF4D231E),
            accentFill = Color(0xFFC84B3C),
            compassPrimary = Color(0xFF9F2B2B)
        ),
        CarromBoardThemeSpec(
            id = "emerald_club",
            name = "Emerald Club",
            price = 450,
            subtitle = "Forest baize trim with pale ash deck",
            frameDark = Color(0xFF061B15),
            frameMid = Color(0xFF0F3D31),
            bedCenter = Color(0xFFEEE2CC),
            bedEdge = Color(0xFFC7B089),
            lineStroke = Color(0xFF1D4C3E),
            accentFill = Color(0xFF2E856E),
            compassPrimary = Color(0xFFC04436)
        ),
        CarromBoardThemeSpec(
            id = "midnight_obsidian",
            name = "Midnight Obsidian",
            price = 700,
            subtitle = "Ebony slate rails & brushed gold rings",
            frameDark = Color(0xFF0A0C12),
            frameMid = Color(0xFF1C2230),
            bedCenter = Color(0xFFE6D9C7),
            bedEdge = Color(0xFFB9A385),
            lineStroke = Color(0xFF252B3B),
            accentFill = Color(0xFFD1933A),
            compassPrimary = Color(0xFFB83932)
        )
    )

    val STRIKER_SKINS = listOf(
        CarromStrikerSkinSpec(
            id = "ivory_star",
            name = "Ivory Star",
            price = 0,
            subtitle = "Standard tournament acrylic",
            fillLight = Color(0xFFFFFDF7),
            fillEdge = Color(0xFFA97D3E),
            rimStroke = Color(0xFF9D692B),
            emblemFill = Color(0xFFC94B38)
        ),
        CarromStrikerSkinSpec(
            id = "jade_compass",
            name = "Jade Compass",
            price = 180,
            subtitle = "Emerald pearl core",
            fillLight = Color(0xFFF0FFF9),
            fillEdge = Color(0xFF1E7A56),
            rimStroke = Color(0xFF166345),
            emblemFill = Color(0xFFFBBF24)
        ),
        CarromStrikerSkinSpec(
            id = "crimson_lotus",
            name = "Crimson Lotus",
            price = 320,
            subtitle = "Ruby lacquer inlay",
            fillLight = Color(0xFFFFF1F2),
            fillEdge = Color(0xFF9F1239),
            rimStroke = Color(0xFF881337),
            emblemFill = Color(0xFFF59E0B)
        ),
        CarromStrikerSkinSpec(
            id = "cobalt_bolt",
            name = "Cobalt Bolt",
            price = 480,
            subtitle = "Sapphire anodized ring",
            fillLight = Color(0xFFEFF6FF),
            fillEdge = Color(0xFF1D4ED8),
            rimStroke = Color(0xFF1E40AF),
            emblemFill = Color(0xFFFDE047)
        ),
        CarromStrikerSkinSpec(
            id = "solar_crown",
            name = "Solar Crown",
            price = 750,
            subtitle = "24k tournament gold finish",
            fillLight = Color(0xFFFFFBEB),
            fillEdge = Color(0xFFB45309),
            rimStroke = Color(0xFF92400E),
            emblemFill = Color(0xFFDC2626)
        )
    )

    val ACHIEVEMENTS = listOf(
        CarromAchievementSpec("first_win", "First Strike", "Win your first Carrom match"),
        CarromAchievementSpec("queen_slayer", "Royal Cover", "Cover the Red Queen 3 times"),
        CarromAchievementSpec("streak_3", "Hot Hand", "Reach a 3-match win streak"),
        CarromAchievementSpec("collector_50", "Sharp Shooter", "Pocket 50 coins across matches"),
        CarromAchievementSpec("veteran_10", "Club Regular", "Play 10 Carrom matches"),
        CarromAchievementSpec("fashionista", "Custom Kit", "Unlock any board theme or striker")
    )

    fun getBoardTheme(id: String?): CarromBoardThemeSpec =
        BOARD_THEMES.firstOrNull { it.id == id } ?: BOARD_THEMES.first()

    fun getStrikerSkin(id: String?): CarromStrikerSkinSpec =
        STRIKER_SKINS.firstOrNull { it.id == id } ?: STRIKER_SKINS.first()

    fun levelFromXp(xp: Int): Pair<Int, Int> {
        val safe = xp.coerceAtLeast(0)
        return (safe / 250 + 1) to (safe % 250)
    }
}
