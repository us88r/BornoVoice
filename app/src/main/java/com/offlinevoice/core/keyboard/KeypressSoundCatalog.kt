package com.offlinevoice.core.keyboard

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pure-Kotlin catalog of 100 distinct, pleasant procedurally synthesized keypress sound styles
 * across 10 acoustic categories (plus support for a user-imported custom audio file).
 * Zero external asset bloat and zero Android imports.
 */
enum class KeypressSoundCategory(val label: String) {
    MECHANICAL("Mechanical"),
    TYPEWRITER("Typewriter"),
    BUBBLE_POP("Bubble & Pop"),
    WOOD_ORGANIC("Wood & Organic"),
    WATER_NATURE("Water & Nature"),
    SCIFI_CYBER("Sci-Fi & Cyber"),
    RETRO_8BIT("Retro & 8-Bit"),
    MUSICAL_CHIME("Musical & Chime"),
    MINIMAL_MODERN("Minimal & Modern"),
    ASMR_TACTILE("ASMR & Tactile")
}

enum class KeypressWaveform {
    SINE,
    TRIANGLE,
    SQUARE,
    SAW,
    FM_BELL,
    NOISE_CLICK,
    WOOD_RESONATOR,
    WATER_DROP
}

data class KeypressSoundProfile(
    val id: String,
    val index: Int,
    val name: String,
    val category: KeypressSoundCategory,
    val description: String,
    val waveform: KeypressWaveform,
    val startFreqHz: Float,
    val endFreqHz: Float,
    val durationMs: Int,
    val decayRate: Float,
    val harmonicRatio: Float = 2.0f,
    val harmonicMix: Float = 0.25f,
    val clickNoiseMix: Float = 0.15f,
    val secondaryTapDelayMs: Int = 0,
    val secondaryTapGain: Float = 0.0f
)

object KeypressSoundCatalog {

    const val DEFAULT_STYLE_ID = "modern_material_tap"
    const val CUSTOM_STYLE_ID = "custom_user_sound"
    const val SAMPLE_RATE_HZ = 44100

    val allStyles: List<KeypressSoundProfile> = listOf(
        // 1..10: Mechanical Switches
        KeypressSoundProfile("mech_blue_click", 1, "Blue Switch Click", KeypressSoundCategory.MECHANICAL, "Crisp clicky tactile snap", KeypressWaveform.NOISE_CLICK, 1950f, 880f, 36, 13f, 2.35f, 0.30f, 0.65f, 11, 0.42f),
        KeypressSoundProfile("mech_brown_tactile", 2, "Brown Tactile Bump", KeypressSoundCategory.MECHANICAL, "Warm mid tactile feedback", KeypressWaveform.WOOD_RESONATOR, 780f, 410f, 40, 12f, 1.85f, 0.25f, 0.35f, 12, 0.28f),
        KeypressSoundProfile("mech_red_linear", 3, "Red Linear Thock", KeypressSoundCategory.MECHANICAL, "Smooth bottom-out thock", KeypressWaveform.SINE, 460f, 195f, 38, 14f, 1.50f, 0.22f, 0.28f, 0, 0f),
        KeypressSoundProfile("mech_black_heavy", 4, "Heavy Black Linear", KeypressSoundCategory.MECHANICAL, "Deep weighted switch thud", KeypressWaveform.SINE, 330f, 140f, 44, 11f, 1.40f, 0.20f, 0.30f, 0, 0f),
        KeypressSoundProfile("mech_holy_panda", 5, "Holy Panda Thock", KeypressSoundCategory.MECHANICAL, "Rounded resonant custom thock", KeypressWaveform.WOOD_RESONATOR, 620f, 290f, 46, 10.5f, 1.68f, 0.34f, 0.32f, 13, 0.25f),
        KeypressSoundProfile("mech_topre_cup", 6, "Topre Electro-Cup", KeypressSoundCategory.MECHANICAL, "Velvety deep rubber dome", KeypressWaveform.TRIANGLE, 410f, 175f, 48, 10f, 1.50f, 0.18f, 0.18f, 0, 0f),
        KeypressSoundProfile("mech_green_stiff", 7, "Green Heavy Click", KeypressSoundCategory.MECHANICAL, "Sharp authoritative click bar", KeypressWaveform.NOISE_CLICK, 2400f, 1100f, 34, 14f, 2.60f, 0.35f, 0.72f, 10, 0.48f),
        KeypressSoundProfile("mech_silver_speed", 8, "Silver Speed Tap", KeypressSoundCategory.MECHANICAL, "Ultra-fast light linear tap", KeypressWaveform.SINE, 890f, 480f, 24, 18f, 1.90f, 0.16f, 0.26f, 0, 0f),
        KeypressSoundProfile("mech_box_jade", 9, "Box Jade Snap", KeypressSoundCategory.MECHANICAL, "Thick bright click-bar pop", KeypressWaveform.FM_BELL, 1650f, 760f, 40, 12.5f, 2.20f, 0.32f, 0.55f, 9, 0.44f),
        KeypressSoundProfile("mech_silent_alpaca", 10, "Silent Alpaca Soft", KeypressSoundCategory.MECHANICAL, "Whisper-quiet dampened pad", KeypressWaveform.SINE, 290f, 130f, 32, 15f, 1.25f, 0.10f, 0.12f, 0, 0f),

        // 11..20: Typewriter
        KeypressSoundProfile("type_classic_remington", 11, "Classic Remington", KeypressSoundCategory.TYPEWRITER, "Vintage hammer strike & ring", KeypressWaveform.NOISE_CLICK, 1480f, 520f, 54, 9.5f, 2.75f, 0.36f, 0.78f, 14, 0.38f),
        KeypressSoundProfile("type_royal_vintage", 12, "Vintage Royal 1950", KeypressSoundCategory.TYPEWRITER, "Snappy striker & paper thwack", KeypressWaveform.WOOD_RESONATOR, 1120f, 390f, 50, 10.5f, 2.40f, 0.32f, 0.70f, 12, 0.32f),
        KeypressSoundProfile("type_olympia_crisp", 13, "Olympia Desk Strike", KeypressSoundCategory.TYPEWRITER, "Balanced mechanical clack", KeypressWaveform.NOISE_CLICK, 1680f, 640f, 44, 11.5f, 2.10f, 0.28f, 0.68f, 11, 0.34f),
        KeypressSoundProfile("type_ibm_selectric", 14, "IBM Selectric Ball", KeypressSoundCategory.TYPEWRITER, "Tight electromechanical snap", KeypressWaveform.SAW, 920f, 340f, 36, 13.5f, 1.90f, 0.24f, 0.58f, 8, 0.30f),
        KeypressSoundProfile("type_underwood_heavy", 15, "Underwood Heavy", KeypressSoundCategory.TYPEWRITER, "Deep iron lever impact", KeypressWaveform.WOOD_RESONATOR, 640f, 210f, 58, 9f, 2.20f, 0.30f, 0.72f, 15, 0.35f),
        KeypressSoundProfile("type_brass_striker", 16, "Brass Key Striker", KeypressSoundCategory.TYPEWRITER, "Warm metallic chime click", KeypressWaveform.FM_BELL, 2150f, 1380f, 52, 9.5f, 2.85f, 0.40f, 0.45f, 13, 0.26f),
        KeypressSoundProfile("type_telegraph_key", 17, "Telegraph Clicker", KeypressSoundCategory.TYPEWRITER, "Spring-loaded brass tick", KeypressWaveform.NOISE_CLICK, 2300f, 1250f, 30, 15f, 2.50f, 0.26f, 0.62f, 10, 0.46f),
        KeypressSoundProfile("type_carriage_tick", 18, "Carriage Escapement", KeypressSoundCategory.TYPEWRITER, "Crisp double-ratchet tick", KeypressWaveform.NOISE_CLICK, 1850f, 940f, 42, 12f, 2.30f, 0.22f, 0.60f, 16, 0.52f),
        KeypressSoundProfile("type_antique_wood", 19, "Antique Desk Clack", KeypressSoundCategory.TYPEWRITER, "Hollow wooden desk resonance", KeypressWaveform.WOOD_RESONATOR, 760f, 280f, 56, 8.8f, 1.75f, 0.34f, 0.52f, 14, 0.28f),
        KeypressSoundProfile("type_mini_portable", 20, "Portable Travel Keys", KeypressSoundCategory.TYPEWRITER, "Light crisp compact clack", KeypressWaveform.NOISE_CLICK, 2550f, 1420f, 28, 16f, 2.20f, 0.24f, 0.58f, 9, 0.30f),

        // 21..30: Bubble & Pop
        KeypressSoundProfile("pop_soft_bubble", 21, "Soft Soap Bubble", KeypressSoundCategory.BUBBLE_POP, "Gentle upward bubble pop", KeypressWaveform.WATER_DROP, 360f, 980f, 46, 9.5f, 2.0f, 0.10f, 0.04f, 0, 0f),
        KeypressSoundProfile("pop_water_bloop", 22, "Water Bloop", KeypressSoundCategory.BUBBLE_POP, "Playful rising liquid bloop", KeypressWaveform.WATER_DROP, 440f, 1280f, 52, 8.8f, 2.0f, 0.12f, 0.03f, 0, 0f),
        KeypressSoundProfile("pop_mouth_pop", 23, "Crisp Lip Pop", KeypressSoundCategory.BUBBLE_POP, "Short resonant hollow pop", KeypressWaveform.WATER_DROP, 520f, 1180f, 34, 13f, 1.5f, 0.14f, 0.08f, 0, 0f),
        KeypressSoundProfile("pop_cork_mini", 24, "Mini Cork Pop", KeypressSoundCategory.BUBBLE_POP, "Punchy hollow upward snap", KeypressWaveform.WATER_DROP, 260f, 840f, 44, 10.5f, 1.8f, 0.18f, 0.12f, 0, 0f),
        KeypressSoundProfile("pop_jelly_bounce", 25, "Jelly Bounce", KeypressSoundCategory.BUBBLE_POP, "Elastic soft upward chirp", KeypressWaveform.SINE, 320f, 760f, 56, 8.2f, 2.0f, 0.16f, 0.02f, 0, 0f),
        KeypressSoundProfile("pop_soda_fizz", 26, "Soda Fizz Pop", KeypressSoundCategory.BUBBLE_POP, "Bright sparkling micro-pop", KeypressWaveform.WATER_DROP, 720f, 1680f, 32, 13.5f, 2.2f, 0.14f, 0.22f, 0, 0f),
        KeypressSoundProfile("pop_marshmallow", 27, "Marshmallow Squish", KeypressSoundCategory.BUBBLE_POP, "Ultra-soft warm low pop", KeypressWaveform.SINE, 240f, 460f, 48, 10f, 1.5f, 0.08f, 0.03f, 0, 0f),
        KeypressSoundProfile("pop_balloon_tap", 28, "Balloon Finger Tap", KeypressSoundCategory.BUBBLE_POP, "Bouncy resonant tone", KeypressWaveform.TRIANGLE, 290f, 520f, 54, 8.5f, 1.6f, 0.20f, 0.06f, 0, 0f),
        KeypressSoundProfile("pop_dew_plop", 29, "Morning Dew Plop", KeypressSoundCategory.BUBBLE_POP, "High delicate droplet pop", KeypressWaveform.WATER_DROP, 880f, 1920f, 40, 11f, 2.0f, 0.10f, 0.02f, 0, 0f),
        KeypressSoundProfile("pop_gummy_click", 30, "Gummy Button Pop", KeypressSoundCategory.BUBBLE_POP, "Cute rounded mid pop", KeypressWaveform.WATER_DROP, 410f, 820f, 38, 11.8f, 1.7f, 0.15f, 0.06f, 0, 0f),

        // 31..40: Wood & Organic
        KeypressSoundProfile("wood_bamboo_tap", 31, "Bamboo Clack", KeypressSoundCategory.WOOD_ORGANIC, "Hollow bamboo resonance", KeypressWaveform.WOOD_RESONATOR, 980f, 740f, 46, 10f, 2.76f, 0.35f, 0.16f, 0, 0f),
        KeypressSoundProfile("wood_marimba_note", 32, "Warm Marimba Tap", KeypressSoundCategory.WOOD_ORGANIC, "Short wooden mallet note", KeypressWaveform.WOOD_RESONATOR, 587f, 560f, 64, 7.5f, 3.98f, 0.24f, 0.08f, 0, 0f),
        KeypressSoundProfile("wood_oak_knock", 33, "Oak Wood Knock", KeypressSoundCategory.WOOD_ORGANIC, "Solid warm timber knock", KeypressWaveform.WOOD_RESONATOR, 480f, 290f, 44, 11f, 2.15f, 0.28f, 0.22f, 0, 0f),
        KeypressSoundProfile("wood_teak_tick", 34, "Teak Pencil Tick", KeypressSoundCategory.WOOD_ORGANIC, "Dry crisp wooden tick", KeypressWaveform.WOOD_RESONATOR, 1420f, 920f, 28, 16f, 2.60f, 0.30f, 0.24f, 0, 0f),
        KeypressSoundProfile("wood_kalimba_pluck", 35, "Kalimba Tine", KeypressSoundCategory.WOOD_ORGANIC, "Gentle thumb-piano pluck", KeypressWaveform.FM_BELL, 784f, 768f, 72, 6.8f, 2.92f, 0.28f, 0.06f, 0, 0f),
        KeypressSoundProfile("wood_claves_hit", 36, "Studio Claves", KeypressSoundCategory.WOOD_ORGANIC, "Focused rosewood click", KeypressWaveform.WOOD_RESONATOR, 1860f, 1680f, 38, 12.5f, 2.52f, 0.32f, 0.14f, 0, 0f),
        KeypressSoundProfile("wood_pebble_click", 37, "River Pebble Click", KeypressSoundCategory.WOOD_ORGANIC, "Smooth stone-on-stone tap", KeypressWaveform.WOOD_RESONATOR, 1620f, 1180f, 32, 14.5f, 2.84f, 0.34f, 0.28f, 0, 0f),
        KeypressSoundProfile("wood_mahogany_thud", 38, "Mahogany Thud", KeypressSoundCategory.WOOD_ORGANIC, "Rich low hardwood resonance", KeypressWaveform.WOOD_RESONATOR, 340f, 180f, 52, 9.5f, 1.95f, 0.26f, 0.18f, 0, 0f),
        KeypressSoundProfile("wood_coconut_shell", 39, "Hollow Shell Tap", KeypressSoundCategory.WOOD_ORGANIC, "Cupped percussive knock", KeypressWaveform.WOOD_RESONATOR, 690f, 540f, 48, 9.8f, 2.42f, 0.34f, 0.18f, 0, 0f),
        KeypressSoundProfile("wood_chess_piece", 40, "Chess Piece Set", KeypressSoundCategory.WOOD_ORGANIC, "Weighted wooden board tap", KeypressWaveform.WOOD_RESONATOR, 520f, 260f, 46, 10.5f, 2.10f, 0.24f, 0.24f, 10, 0.22f),

        // 41..50: Water & Nature
        KeypressSoundProfile("water_drop_clear", 41, "Clear Water Drop", KeypressSoundCategory.WATER_NATURE, "Pure rising droplet tone", KeypressWaveform.WATER_DROP, 620f, 1520f, 48, 9.2f, 2.0f, 0.08f, 0.02f, 0, 0f),
        KeypressSoundProfile("water_raindrop_leaf", 42, "Raindrop on Leaf", KeypressSoundCategory.WATER_NATURE, "Delicate muted leaf splash", KeypressWaveform.WATER_DROP, 520f, 940f, 38, 12f, 1.8f, 0.10f, 0.16f, 0, 0f),
        KeypressSoundProfile("water_cave_drip", 43, "Cavern Echo Drip", KeypressSoundCategory.WATER_NATURE, "Deep droplet with soft echo", KeypressWaveform.WATER_DROP, 420f, 1180f, 68, 7.2f, 2.0f, 0.12f, 0.02f, 22, 0.30f),
        KeypressSoundProfile("water_glass_ripple", 44, "Glass Water Ripple", KeypressSoundCategory.WATER_NATURE, "Shimmering liquid ping", KeypressWaveform.FM_BELL, 1140f, 1480f, 54, 8.5f, 2.5f, 0.22f, 0.03f, 0, 0f),
        KeypressSoundProfile("water_brook_plip", 45, "Mountain Brook Plip", KeypressSoundCategory.WATER_NATURE, "Fast bright stream drop", KeypressWaveform.WATER_DROP, 780f, 1840f, 34, 13f, 2.0f, 0.08f, 0.04f, 0, 0f),
        KeypressSoundProfile("water_icicle_tink", 46, "Icicle Crystal Tink", KeypressSoundCategory.WATER_NATURE, "High glassy winter ping", KeypressWaveform.FM_BELL, 2280f, 2120f, 58, 8.2f, 3.12f, 0.28f, 0.05f, 0, 0f),
        KeypressSoundProfile("water_ceramic_drop", 47, "Ceramic Basin Drop", KeypressSoundCategory.WATER_NATURE, "Porcelain basin drop ring", KeypressWaveform.WATER_DROP, 960f, 2060f, 50, 9f, 2.4f, 0.18f, 0.04f, 0, 0f),
        KeypressSoundProfile("water_mist_tick", 48, "Soft Mist Tick", KeypressSoundCategory.WATER_NATURE, "Airy whisper-light tap", KeypressWaveform.SINE, 1180f, 820f, 24, 18f, 1.5f, 0.08f, 0.18f, 0, 0f),
        KeypressSoundProfile("water_pond_blup", 49, "Quiet Pond Blup", KeypressSoundCategory.WATER_NATURE, "Low mellow water blup", KeypressWaveform.WATER_DROP, 310f, 790f, 54, 8.6f, 1.9f, 0.10f, 0.02f, 0, 0f),
        KeypressSoundProfile("water_fountain_spark", 50, "Fountain Sparkle", KeypressSoundCategory.WATER_NATURE, "Bright harmonic droplet", KeypressWaveform.WATER_DROP, 1080f, 2320f, 44, 10.2f, 2.6f, 0.20f, 0.05f, 0, 0f),

        // 51..60: Sci-Fi & Cyber
        KeypressSoundProfile("scifi_holo_tap", 51, "Holo-Panel Tap", KeypressSoundCategory.SCIFI_CYBER, "Clean holographic glass blip", KeypressWaveform.FM_BELL, 1320f, 1760f, 38, 12f, 2.0f, 0.30f, 0.06f, 0, 0f),
        KeypressSoundProfile("scifi_cyber_click", 52, "Cyberdeck Click", KeypressSoundCategory.SCIFI_CYBER, "Sharp neon digital snap", KeypressWaveform.SAW, 1640f, 680f, 28, 16f, 2.5f, 0.32f, 0.30f, 0, 0f),
        KeypressSoundProfile("scifi_laser_pip", 53, "Micro Laser Pip", KeypressSoundCategory.SCIFI_CYBER, "Fast downward laser chirp", KeypressWaveform.SINE, 2400f, 520f, 36, 12.5f, 2.0f, 0.20f, 0.05f, 0, 0f),
        KeypressSoundProfile("scifi_hud_beep", 54, "Starship HUD Beep", KeypressSoundCategory.SCIFI_CYBER, "Crisp futuristic console ping", KeypressWaveform.SINE, 1480f, 1480f, 32, 13.5f, 3.0f, 0.18f, 0.04f, 0, 0f),
        KeypressSoundProfile("scifi_plasma_tick", 55, "Plasma Switch", KeypressSoundCategory.SCIFI_CYBER, "High-tech filtered pulse", KeypressWaveform.FM_BELL, 980f, 1960f, 34, 13f, 3.4f, 0.36f, 0.18f, 0, 0f),
        KeypressSoundProfile("scifi_quantum_pulse", 56, "Quantum Pulse", KeypressSoundCategory.SCIFI_CYBER, "Tight harmonic sine pulse", KeypressWaveform.FM_BELL, 860f, 640f, 46, 10.5f, 2.75f, 0.34f, 0.08f, 12, 0.26f),
        KeypressSoundProfile("scifi_sonar_mini", 57, "Mini Sonar Ping", KeypressSoundCategory.SCIFI_CYBER, "Subtle radar glass ping", KeypressWaveform.SINE, 1760f, 1740f, 64, 7.6f, 2.0f, 0.12f, 0.02f, 0, 0f),
        KeypressSoundProfile("scifi_neon_glass", 58, "Neon Glass Key", KeypressSoundCategory.SCIFI_CYBER, "Bright crystalline synth key", KeypressWaveform.FM_BELL, 1980f, 1620f, 44, 10.8f, 2.9f, 0.30f, 0.08f, 0, 0f),
        KeypressSoundProfile("scifi_droid_chirp", 59, "Droid Micro Chirp", KeypressSoundCategory.SCIFI_CYBER, "Playful dual-tone blip", KeypressWaveform.TRIANGLE, 1120f, 2140f, 42, 11f, 2.0f, 0.22f, 0.04f, 14, 0.35f),
        KeypressSoundProfile("scifi_airlock_latch", 60, "Airlock Micro Latch", KeypressSoundCategory.SCIFI_CYBER, "Solid metallic synth latch", KeypressWaveform.SAW, 420f, 180f, 42, 11.5f, 2.2f, 0.28f, 0.42f, 10, 0.32f),

        // 61..70: Retro & 8-Bit
        KeypressSoundProfile("retro_8bit_blip", 61, "8-Bit Square Blip", KeypressSoundCategory.RETRO_8BIT, "Classic chiptune soft blip", KeypressWaveform.SQUARE, 880f, 1180f, 30, 14.5f, 2.0f, 0.18f, 0.04f, 0, 0f),
        KeypressSoundProfile("retro_gameboy_tap", 62, "Handheld Menu Tap", KeypressSoundCategory.RETRO_8BIT, "Crisp retro cursor click", KeypressWaveform.SQUARE, 1320f, 990f, 26, 16f, 2.0f, 0.16f, 0.05f, 0, 0f),
        KeypressSoundProfile("retro_arcade_btn", 63, "Arcade Microswitch", KeypressSoundCategory.RETRO_8BIT, "Snappy cabinet button click", KeypressWaveform.NOISE_CLICK, 1720f, 780f, 34, 13.5f, 2.1f, 0.25f, 0.62f, 9, 0.38f),
        KeypressSoundProfile("retro_coin_mini", 64, "Mini Coin Spark", KeypressSoundCategory.RETRO_8BIT, "Upbeat tiny arcade chime", KeypressWaveform.SQUARE, 1046f, 1568f, 48, 9.5f, 2.0f, 0.20f, 0.02f, 16, 0.42f),
        KeypressSoundProfile("retro_dos_key", 65, "1990s PC Keyboard", KeypressSoundCategory.RETRO_8BIT, "Buckling-spring beige clack", KeypressWaveform.NOISE_CLICK, 1520f, 610f, 42, 11.5f, 2.4f, 0.30f, 0.68f, 11, 0.40f),
        KeypressSoundProfile("retro_dial_click", 66, "Rotary Phone Tick", KeypressSoundCategory.RETRO_8BIT, "Mechanical gear ratchet tick", KeypressWaveform.NOISE_CLICK, 2100f, 1040f, 24, 17.5f, 2.3f, 0.24f, 0.56f, 0, 0f),
        KeypressSoundProfile("retro_cassette_btn", 67, "Cassette Deck Click", KeypressSoundCategory.RETRO_8BIT, "Solid plastic deck latch", KeypressWaveform.WOOD_RESONATOR, 540f, 230f, 44, 11f, 1.8f, 0.26f, 0.48f, 12, 0.34f),
        KeypressSoundProfile("retro_synth_pluck", 68, "Analog Synth Pluck", KeypressSoundCategory.RETRO_8BIT, "Warm sawtooth damped tap", KeypressWaveform.SAW, 660f, 440f, 46, 10.5f, 2.0f, 0.22f, 0.06f, 0, 0f),
        KeypressSoundProfile("retro_pixel_hop", 69, "Pixel Hop", KeypressSoundCategory.RETRO_8BIT, "Tiny triangle wave chirp", KeypressWaveform.TRIANGLE, 640f, 1380f, 34, 13f, 2.0f, 0.14f, 0.02f, 0, 0f),
        KeypressSoundProfile("retro_pager_pip", 70, "Classic Pager Pip", KeypressSoundCategory.RETRO_8BIT, "Clean short digital pip", KeypressWaveform.SQUARE, 2048f, 2048f, 26, 16.5f, 1.5f, 0.10f, 0.02f, 0, 0f),

        // 71..80: Musical & Chime
        KeypressSoundProfile("music_piano_felt", 71, "Felt Piano Hammer", KeypressSoundCategory.MUSICAL_CHIME, "Warm muted felt key note", KeypressWaveform.SINE, 523f, 518f, 68, 7.2f, 2.0f, 0.26f, 0.08f, 0, 0f),
        KeypressSoundProfile("music_glass_bell", 72, "Tiny Glass Bell", KeypressSoundCategory.MUSICAL_CHIME, "Delicate crystalline chime", KeypressWaveform.FM_BELL, 1760f, 1752f, 76, 6.4f, 2.76f, 0.34f, 0.02f, 0, 0f),
        KeypressSoundProfile("music_xylophone_tap", 73, "Toy Xylophone", KeypressSoundCategory.MUSICAL_CHIME, "Bright clean mallet ping", KeypressWaveform.WOOD_RESONATOR, 1046f, 1020f, 58, 8.2f, 3.0f, 0.28f, 0.08f, 0, 0f),
        KeypressSoundProfile("music_musicbox_pin", 74, "Music Box Pin", KeypressSoundCategory.MUSICAL_CHIME, "Sweet delicate steel pluck", KeypressWaveform.FM_BELL, 1568f, 1560f, 78, 6.2f, 3.50f, 0.30f, 0.03f, 0, 0f),
        KeypressSoundProfile("music_harp_pluck", 75, "Mini Harp Pluck", KeypressSoundCategory.MUSICAL_CHIME, "Warm mellow string pluck", KeypressWaveform.TRIANGLE, 659f, 654f, 72, 6.8f, 2.0f, 0.28f, 0.04f, 0, 0f),
        KeypressSoundProfile("music_glockenspiel", 76, "Glockenspiel Spark", KeypressSoundCategory.MUSICAL_CHIME, "Silvery resonant bar ping", KeypressWaveform.FM_BELL, 2093f, 2085f, 70, 6.8f, 2.71f, 0.32f, 0.04f, 0, 0f),
        KeypressSoundProfile("music_celesta_drop", 77, "Celesta Soft Key", KeypressSoundCategory.MUSICAL_CHIME, "Dreamy bell-piano tone", KeypressWaveform.FM_BELL, 1175f, 1170f, 74, 6.5f, 2.0f, 0.24f, 0.03f, 0, 0f),
        KeypressSoundProfile("music_rhodes_tine", 78, "Electric Piano Tine", KeypressSoundCategory.MUSICAL_CHIME, "Warm vintage bell tone", KeypressWaveform.FM_BELL, 587f, 584f, 74, 6.6f, 3.0f, 0.22f, 0.04f, 0, 0f),
        KeypressSoundProfile("music_finger_snap", 79, "Crisp Studio Snap", KeypressSoundCategory.MUSICAL_CHIME, "Tight dry percussive snap", KeypressWaveform.NOISE_CLICK, 2150f, 1280f, 30, 15.5f, 2.1f, 0.20f, 0.72f, 0, 0f),
        KeypressSoundProfile("music_rimshot_soft", 80, "Soft Rim Click", KeypressSoundCategory.MUSICAL_CHIME, "Clean acoustic snare rim", KeypressWaveform.WOOD_RESONATOR, 1340f, 820f, 36, 13.5f, 2.45f, 0.30f, 0.44f, 0, 0f),

        // 81..90: Minimal & Modern Mobile
        KeypressSoundProfile("modern_ios_click", 81, "Crisp Phone Tock", KeypressSoundCategory.MINIMAL_MODERN, "Classic clean mobile tock", KeypressWaveform.WOOD_RESONATOR, 1180f, 540f, 24, 18.5f, 2.1f, 0.22f, 0.42f, 0, 0f),
        KeypressSoundProfile("modern_material_tap", 82, "Material Soft Tap", KeypressSoundCategory.MINIMAL_MODERN, "Clean subtle modern click", KeypressWaveform.SINE, 820f, 360f, 26, 17f, 1.8f, 0.18f, 0.26f, 0, 0f),
        KeypressSoundProfile("modern_velvet_tick", 83, "Velvet Micro Tick", KeypressSoundCategory.MINIMAL_MODERN, "Ultra-gentle warm tick", KeypressWaveform.SINE, 540f, 260f, 24, 18f, 1.5f, 0.12f, 0.14f, 0, 0f),
        KeypressSoundProfile("modern_glass_tap", 84, "Gorilla Glass Tap", KeypressSoundCategory.MINIMAL_MODERN, "Clean fingertip-on-glass tap", KeypressWaveform.WOOD_RESONATOR, 1560f, 880f, 22, 19.5f, 2.4f, 0.20f, 0.30f, 0, 0f),
        KeypressSoundProfile("modern_silicone_pad", 85, "Silicone Key Pad", KeypressSoundCategory.MINIMAL_MODERN, "Soft cushioned key thump", KeypressWaveform.SINE, 360f, 170f, 30, 15f, 1.4f, 0.12f, 0.16f, 0, 0f),
        KeypressSoundProfile("modern_ceramic_click", 86, "Ceramic Tile Click", KeypressSoundCategory.MINIMAL_MODERN, "Crisp polished micro-snap", KeypressWaveform.WOOD_RESONATOR, 1920f, 1140f, 26, 17f, 2.6f, 0.26f, 0.34f, 0, 0f),
        KeypressSoundProfile("modern_carbon_tap", 87, "Carbon Fiber Tap", KeypressSoundCategory.MINIMAL_MODERN, "Tight high-density click", KeypressWaveform.NOISE_CLICK, 1380f, 690f, 22, 19f, 2.2f, 0.20f, 0.46f, 0, 0f),
        KeypressSoundProfile("modern_paper_flick", 88, "Paper Page Flick", KeypressSoundCategory.MINIMAL_MODERN, "Light organic dry brush", KeypressWaveform.NOISE_CLICK, 940f, 480f, 28, 15.5f, 1.6f, 0.14f, 0.54f, 0, 0f),
        KeypressSoundProfile("modern_camera_shutter", 89, "Micro Shutter Click", KeypressSoundCategory.MINIMAL_MODERN, "Precision optical click", KeypressWaveform.NOISE_CLICK, 2250f, 960f, 32, 14.5f, 2.5f, 0.28f, 0.64f, 8, 0.36f),
        KeypressSoundProfile("modern_watch_crown", 90, "Swiss Watch Tick", KeypressSoundCategory.MINIMAL_MODERN, "Fine horological gear tick", KeypressWaveform.FM_BELL, 2650f, 1850f, 20, 21f, 2.8f, 0.24f, 0.38f, 0, 0f),

        // 91..100: ASMR & Tactile
        KeypressSoundProfile("asmr_rain_tin", 91, "Tin Roof Drop", KeypressSoundCategory.ASMR_TACTILE, "Soft metallic raindrop tap", KeypressWaveform.FM_BELL, 1380f, 980f, 44, 10.8f, 2.65f, 0.30f, 0.22f, 0, 0f),
        KeypressSoundProfile("asmr_bubble_wrap", 92, "Mini Bubble Wrap", KeypressSoundCategory.ASMR_TACTILE, "Crisp satisfying air pop", KeypressWaveform.NOISE_CLICK, 1180f, 2100f, 28, 15.5f, 1.9f, 0.20f, 0.60f, 0, 0f),
        KeypressSoundProfile("asmr_pen_click", 93, "Ballpoint Pen Click", KeypressSoundCategory.ASMR_TACTILE, "Clean retractable pen snap", KeypressWaveform.NOISE_CLICK, 2120f, 1120f, 34, 14f, 2.4f, 0.26f, 0.62f, 11, 0.44f),
        KeypressSoundProfile("asmr_nail_tap", 94, "Acrylic Nail Tap", KeypressSoundCategory.ASMR_TACTILE, "Bright smooth rhythmic click", KeypressWaveform.WOOD_RESONATOR, 2320f, 1480f, 24, 18.5f, 2.7f, 0.28f, 0.36f, 0, 0f),
        KeypressSoundProfile("asmr_domino_clack", 95, "Domino Tile Clack", KeypressSoundCategory.ASMR_TACTILE, "Clean ivory tile clack", KeypressWaveform.WOOD_RESONATOR, 1740f, 1120f, 36, 13f, 2.82f, 0.34f, 0.30f, 9, 0.28f),
        KeypressSoundProfile("asmr_mahjong_tap", 96, "Mahjong Tile Tap", KeypressSoundCategory.ASMR_TACTILE, "Crisp resonant tile click", KeypressWaveform.WOOD_RESONATOR, 1520f, 940f, 42, 11.5f, 2.94f, 0.36f, 0.26f, 0, 0f),
        KeypressSoundProfile("asmr_zippo_tick", 97, "Pocket Metal Tick", KeypressSoundCategory.ASMR_TACTILE, "Bright compact metal click", KeypressWaveform.FM_BELL, 2480f, 1920f, 42, 11f, 3.15f, 0.38f, 0.40f, 10, 0.32f),
        KeypressSoundProfile("asmr_dice_tap", 98, "Dice Table Tap", KeypressSoundCategory.ASMR_TACTILE, "Hard resin double bounce", KeypressWaveform.WOOD_RESONATOR, 1380f, 760f, 46, 10.5f, 2.48f, 0.30f, 0.34f, 15, 0.40f),
        KeypressSoundProfile("asmr_chalk_dot", 99, "Chalkboard Dot", KeypressSoundCategory.ASMR_TACTILE, "Soft dry earthy chalk tap", KeypressWaveform.NOISE_CLICK, 880f, 520f, 30, 14.5f, 1.7f, 0.16f, 0.48f, 0, 0f),
        KeypressSoundProfile("asmr_whisper_puff", 100, "Air Whisper Tap", KeypressSoundCategory.ASMR_TACTILE, "Ultra-quiet soft tactile puff", KeypressWaveform.SINE, 420f, 220f, 28, 16f, 1.3f, 0.08f, 0.22f, 0, 0f)
    )

    private val byIdMap: Map<String, KeypressSoundProfile> = allStyles.associateBy { it.id }

    fun findById(id: String?): KeypressSoundProfile {
        return byIdMap[id] ?: byIdMap[DEFAULT_STYLE_ID] ?: allStyles.first()
    }

    fun byCategory(category: KeypressSoundCategory): List<KeypressSoundProfile> {
        return allStyles.filter { it.category == category }
    }

    /**
     * Procedurally synthesizes a crisp, zero-clipping 16-bit mono PCM buffer for [profile].
     * Pure Kotlin DSP (deterministic PRNG noise, phase-continuous frequency sweep, attack/decay envelope).
     */
    fun synthesizePcm16(
        profile: KeypressSoundProfile,
        sampleRate: Int = SAMPLE_RATE_HZ,
        pitchMultiplier: Float = 1.0f
    ): ShortArray {
        val coreMs = profile.durationMs + if (profile.secondaryTapDelayMs > 0) profile.secondaryTapDelayMs else 0
        // Pad to at least 75ms with a clean tail so SoundPool & AudioTrack HALs never truncate short clicks
        val totalMs = maxOf(75, coreMs + 28)
        val sampleCount = ((totalMs * sampleRate) / 1000).coerceIn(3300, sampleRate / 2)
        val buffer = FloatArray(sampleCount)

        renderTap(
            out = buffer,
            offsetSamples = 0,
            profile = profile,
            sampleRate = sampleRate,
            pitchMultiplier = pitchMultiplier,
            gain = 1.0f,
            seed = profile.index * 7919 + 17
        )

        if (profile.secondaryTapDelayMs > 0 && profile.secondaryTapGain > 0.01f) {
            val delaySamples = (profile.secondaryTapDelayMs * sampleRate) / 1000
            renderTap(
                out = buffer,
                offsetSamples = delaySamples,
                profile = profile,
                sampleRate = sampleRate,
                pitchMultiplier = pitchMultiplier * 1.14f,
                gain = profile.secondaryTapGain,
                seed = profile.index * 4211 + 91
            )
        }

        // Soft saturation & full-headroom peak normalization so every sound is crisp and audible
        var peak = 0.001f
        for (i in buffer.indices) {
            val a = kotlin.math.abs(buffer[i])
            if (a > peak) peak = a
        }
        val norm = (0.95f / peak).coerceAtMost(2.4f)
        val pcm = ShortArray(sampleCount)
        for (i in buffer.indices) {
            val shaped = tanh((buffer[i] * norm).toDouble()).toFloat()
            pcm[i] = (shaped * 31500f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return pcm
    }

    /**
     * Wraps a 16-bit mono PCM waveform in a standard 44-byte RIFF/WAVE header for zero-latency SoundPool playback.
     */
    fun encodeWavBytes(pcm16: ShortArray, sampleRate: Int = SAMPLE_RATE_HZ): ByteArray {
        val dataBytes = pcm16.size * 2
        val byteRate = sampleRate * 2
        val out = ByteArray(44 + dataBytes)

        fun writeAscii(offset: Int, text: String) {
            for (i in text.indices) out[offset + i] = text[i].code.toByte()
        }

        fun writeIntLE(offset: Int, value: Int) {
            out[offset] = (value and 0xFF).toByte()
            out[offset + 1] = ((value ushr 8) and 0xFF).toByte()
            out[offset + 2] = ((value ushr 16) and 0xFF).toByte()
            out[offset + 3] = ((value ushr 24) and 0xFF).toByte()
        }

        fun writeShortLE(offset: Int, value: Int) {
            out[offset] = (value and 0xFF).toByte()
            out[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        }

        writeAscii(0, "RIFF")
        writeIntLE(4, 36 + dataBytes)
        writeAscii(8, "WAVE")
        writeAscii(12, "fmt ")
        writeIntLE(16, 16) // PCM chunk size
        writeShortLE(20, 1) // AudioFormat = PCM
        writeShortLE(22, 1) // Mono
        writeIntLE(24, sampleRate)
        writeIntLE(28, byteRate)
        writeShortLE(32, 2) // BlockAlign = 2 bytes
        writeShortLE(34, 16) // BitsPerSample = 16
        writeAscii(36, "data")
        writeIntLE(40, dataBytes)

        var pos = 44
        for (sample in pcm16) {
            val v = sample.toInt()
            out[pos++] = (v and 0xFF).toByte()
            out[pos++] = ((v ushr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun renderTap(
        out: FloatArray,
        offsetSamples: Int,
        profile: KeypressSoundProfile,
        sampleRate: Int,
        pitchMultiplier: Float,
        gain: Float,
        seed: Int
    ) {
        val durSamples = ((profile.durationMs * sampleRate) / 1000).coerceAtLeast(160)
        val attackSamples = (sampleRate * 0.0015f).toInt().coerceAtLeast(12)
        val f0 = (profile.startFreqHz * pitchMultiplier).coerceIn(80f, 6500f)
        val f1 = (profile.endFreqHz * pitchMultiplier).coerceIn(80f, 6500f)

        var phase = 0.0
        var harmPhase = 0.0
        var modPhase = 0.0
        var rng = seed
        var lpNoise = 0f

        for (i in 0 until durSamples) {
            val targetIdx = offsetSamples + i
            if (targetIdx >= out.size) break

            val progress = i.toFloat() / durSamples.toFloat()
            val attack = if (i < attackSamples) i.toFloat() / attackSamples.toFloat() else 1f
            val env = attack * exp((-profile.decayRate * progress).toDouble()).toFloat()

            // Exponential or smooth pitch glide depending on waveform family
            val instantFreq = when (profile.waveform) {
                KeypressWaveform.WATER_DROP -> f0 + (f1 - f0) * (progress * progress)
                else -> f0 + (f1 - f0) * progress
            }

            phase += (2.0 * PI * instantFreq) / sampleRate
            harmPhase += (2.0 * PI * instantFreq * profile.harmonicRatio) / sampleRate
            modPhase += (2.0 * PI * instantFreq * 1.414) / sampleRate

            val osc = when (profile.waveform) {
                KeypressWaveform.SINE -> sin(phase).toFloat()
                KeypressWaveform.WATER_DROP -> sin(phase).toFloat()
                KeypressWaveform.TRIANGLE -> {
                    val p = ((phase / (2.0 * PI)) % 1.0 + 1.0) % 1.0
                    (4.0 * kotlin.math.abs(p - 0.5) - 1.0).toFloat()
                }
                KeypressWaveform.SQUARE -> {
                    val s = sin(phase)
                    tanh(s * 2.8).toFloat() // warm anti-aliased soft square
                }
                KeypressWaveform.SAW -> {
                    val p = ((phase / (2.0 * PI)) % 1.0 + 1.0) % 1.0
                    ((2.0 * p - 1.0) * 0.75 + sin(phase) * 0.25).toFloat()
                }
                KeypressWaveform.FM_BELL -> {
                    val modIndex = 1.4 * exp((-progress * 6.0)).toFloat()
                    sin(phase + modIndex * sin(modPhase)).toFloat()
                }
                KeypressWaveform.WOOD_RESONATOR -> {
                    (sin(phase) * 0.72 + sin(harmPhase) * 0.28 * exp((-progress * 5.0))).toFloat()
                }
                KeypressWaveform.NOISE_CLICK -> {
                    (sin(phase) * 0.55 + sin(harmPhase) * 0.25).toFloat()
                }
            }

            val harm = sin(harmPhase).toFloat() * profile.harmonicMix * exp((-progress * 4.5)).toFloat()

            // Deterministic crisp transient click noise burst (decays fast in first ~8ms)
            rng = rng * 1664525 + 1013904223
            val white = ((rng ushr 16) and 0x7FFF) / 16384f - 1f
            lpNoise = lpNoise * 0.45f + white * 0.55f
            val noiseEnv = exp((-progress * 26.0)).toFloat()
            val clickNoise = lpNoise * profile.clickNoiseMix * noiseEnv

            val sample = ((osc + harm) * env + clickNoise * attack) * gain
            out[targetIdx] += sample
        }
    }
}
