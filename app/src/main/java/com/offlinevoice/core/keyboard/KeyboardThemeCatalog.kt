package com.offlinevoice.core.keyboard

enum class ThemeCategory(val label: String) {
    SOLID_MINIMAL("Solid & Minimal"),
    GRADIENT("Modern Gradients"),
    RGB_GAMING("RGB & Gaming"),
    GLASS_MATERIAL("Glass & Material You"),
    LUXURY_TEXTURE("Luxury & Textured")
}

enum class ThemeSurfaceStyle {
    SOLID,
    GRADIENT,
    RGB_GLOW,
    RGB_ANIMATED,
    GLASS,
    CARBON,
    BRUSHED_METAL,
    WOOD,
    MARBLE,
    TYPEWRITER
}

/**
 * Platform-independent theme specification using ARGB Long hex values so both
 * Android IME Canvas renderers and Jetpack Compose previews render identically.
 */
data class KeyboardThemeSpec(
    val id: String,
    val name: String,
    val category: ThemeCategory,
    val bgStart: Long,
    val bgEnd: Long = bgStart,
    val keyBg: Long,
    val keyPressedBg: Long,
    val functionalKeyBg: Long,
    val keyBorder: Long,
    val keyText: Long,
    val keySubText: Long,
    val accent: Long,
    val toolbarBg: Long,
    val isDark: Boolean = true,
    val surfaceStyle: ThemeSurfaceStyle = ThemeSurfaceStyle.SOLID
)

/**
 * Curated catalog of 105 distinct keyboard themes across 5 design categories.
 */
object KeyboardThemeCatalog {

    val allThemes: List<KeyboardThemeSpec> by lazy {
        solidMinimalThemes + gradientThemes + rgbGamingThemes + glassMaterialThemes + luxuryTextureThemes
    }

    fun findById(id: String): KeyboardThemeSpec {
        return allThemes.firstOrNull { it.id == id } ?: allThemes.first()
    }

    fun byCategory(category: ThemeCategory): List<KeyboardThemeSpec> {
        return allThemes.filter { it.category == category }
    }

    // -------------------------------------------------------------------------
    // 1. Solid & Minimalist (20 themes)
    // -------------------------------------------------------------------------
    private val solidMinimalThemes: List<KeyboardThemeSpec> = listOf(
        solid("solid_amoled_black", "Pure AMOLED Black", 0xFF000000, 0xFF141414, 0xFF262626, 0xFF1C1C1C, 0xFF2C2C2C, 0xFFF5F5F5, 0xFF8A8A8A, 0xFF34D399),
        solid("solid_pitch_dark", "Pitch Dark", 0xFF0E1116, 0xFF1B2028, 0xFF2D3542, 0xFF141920, 0xFF2A323F, 0xFFE6EDF3, 0xFF8B949E, 0xFF58A6FF),
        solid("solid_crisp_white", "Crisp White", 0xFFECEEF2, 0xFFFFFFFF, 0xFFDCE3ED, 0xFFE0E5EC, 0xFFD0D7E2, 0xFF171C24, 0xFF637082, 0xFF0B6E4F, isDark = false),
        solid("solid_soft_slate", "Soft Slate", 0xFF1E242B, 0xFF2B333D, 0xFF3D4856, 0xFF242B33, 0xFF3A4452, 0xFFF0F4F8, 0xFF9BA7B4, 0xFF38BDF8),
        solid("solid_midnight_navy", "Midnight Navy", 0xFF0A1628, 0xFF132642, 0xFF1F3B63, 0xFF0F1E35, 0xFF223D66, 0xFFEAF2FF, 0xFF8BA6CE, 0xFF60A5FA),
        solid("solid_bengal_emerald", "Bengal Emerald", 0xFF091B16, 0xFF113128, 0xFF1C4F40, 0xFF0D251E, 0xFF1F4B3E, 0xFFEBF7F3, 0xFF8EB8AA, 0xFF34D399),
        solid("solid_deep_crimson", "Deep Crimson", 0xFF1E0B0E, 0xFF331419, 0xFF4F1F27, 0xFF291014, 0xFF57222B, 0xFFFCEEEF, 0xFFC8939B, 0xFFFB7185),
        solid("solid_warm_paper", "Warm Paper", 0xFFF3EFE6, 0xFFFFFDF9, 0xFFE6DEC9, 0xFFEAE3D2, 0xFFD6CCB6, 0xFF26211A, 0xFF7B7060, 0xFF0B6E4F, isDark = false),
        solid("solid_nord_frost", "Nord Frost", 0xFF2E3440, 0xFF3B4252, 0xFF4C566A, 0xFF343B49, 0xFF4C566A, 0xFFECEFF4, 0xFFA5B1C2, 0xFF88C0D0),
        solid("solid_charcoal_ink", "Charcoal Ink", 0xFF18181B, 0xFF27272A, 0xFF3F3F46, 0xFF202024, 0xFF3A3A40, 0xFFFAFAFA, 0xFFA1A1AA, 0xFFF59E0B),
        solid("solid_espresso_roast", "Espresso Roast", 0xFF1B1410, 0xFF2C211B, 0xFF45342A, 0xFF241B16, 0xFF4A382E, 0xFFF5EBE4, 0xFFB89E8E, 0xFFD97706),
        solid("solid_forest_pine", "Forest Pine", 0xFF0F1D15, 0xFF1A3024, 0xFF294A38, 0xFF15271D, 0xFF2C4D3B, 0xFFEBF5EE, 0xFF93B7A2, 0xFF4ADE80),
        solid("solid_royal_indigo", "Royal Indigo", 0xFF14122B, 0xFF211E47, 0xFF332E6B, 0xFF1A1838, 0xFF383273, 0xFFEEECFF, 0xFFA19BD1, 0xFF818CF8),
        solid("solid_terracotta", "Terracotta Clay", 0xFFF4E8E1, 0xFFFFF8F4, 0xFFEAD2C5, 0xFFEBD7CC, 0xFFD7B9A8, 0xFF3A1F16, 0xFF855A4B, 0xFFC2410C, isDark = false),
        solid("solid_sage_mist", "Sage Mist", 0xFFE8EFEA, 0xFFF8FCF9, 0xFFD4E3D8, 0xFFDCE7DF, 0xFFC2D4C7, 0xFF17281E, 0xFF5A7364, 0xFF047857, isDark = false),
        solid("solid_lavender_haze", "Lavender Haze", 0xFFEEEAF7, 0xFFFAF8FF, 0xFFDFD6F2, 0xFFE4DDF4, 0xFFCCC1E8, 0xFF241A3B, 0xFF6B5D8F, 0xFF7C3AED, isDark = false),
        solid("solid_graphite_pro", "Graphite Pro", 0xFF22252A, 0xFF30343B, 0xFF454B55, 0xFF292C33, 0xFF434952, 0xFFF1F3F5, 0xFF9AA1AB, 0xFF22D3EE),
        solid("solid_cobalt_steel", "Cobalt Steel", 0xFF101C2E, 0xFF1C2F4C, 0xFF2C4873, 0xFF16253D, 0xFF2E4B78, 0xFFEDF4FF, 0xFF8FAAD1, 0xFF3B82F6),
        solid("solid_obsidian_mint", "Obsidian Mint", 0xFF0D1414, 0xFF172424, 0xFF243B3B, 0xFF121C1C, 0xFF264040, 0xFFEAF7F7, 0xFF85ADAD, 0xFF2DD4BF),
        solid("solid_sandstorm", "Sandstorm", 0xFFEFE7D6, 0xFFFCF8EE, 0xFFE4D6BA, 0xFFE6DAC1, 0xFFD1C09E, 0xFF2D2415, 0xFF7B6B4F, 0xFFB45309, isDark = false)
    )

    // -------------------------------------------------------------------------
    // 2. Modern Gradients (25 themes)
    // -------------------------------------------------------------------------
    private val gradientThemes: List<KeyboardThemeSpec> = listOf(
        grad("grad_sunset_glow", "Sunset Glow", 0xFF2A1026, 0xFF6B2138, 0x44FFFFFF, 0x77FF7B54, 0x33000000, 0x55FFB26B, 0xFFFFFFFF, 0xFFFFD6BA, 0xFFFF7B54),
        grad("grad_cyber_neon", "Cyber Neon", 0xFF0E0B29, 0xFF2E0B4F, 0x3820D3EE, 0x66F43F5E, 0x4009061C, 0x6622D3EE, 0xFFF0FDFF, 0xFF99E9F2, 0xFFF43F5E),
        grad("grad_ocean_breeze", "Ocean Breeze", 0xFF08203E, 0xFF1B4F72, 0x38FFFFFF, 0x6638BDF8, 0x33051529, 0x507DD3FC, 0xFFF0F9FF, 0xFFBAE6FD, 0xFF38BDF8),
        grad("grad_royal_purple", "Royal Purple", 0xFF1E1038, 0xFF4C1D95, 0x38FFFFFF, 0x66C084FC, 0x33110824, 0x50C4B5FD, 0xFFFAF5FF, 0xFFD8B4FE, 0xFFC084FC),
        grad("grad_aurora_borealis", "Aurora Borealis", 0xFF072227, 0xFF1B4D3E, 0x3534D399, 0x6610B981, 0x3805171A, 0x556EE7B7, 0xFFECFDF5, 0xFFA7F3D0, 0xFF34D399),
        grad("grad_golden_hour", "Golden Hour", 0xFF3D1C02, 0xFF8C4A08, 0x38FFFFFF, 0x66FBBF24, 0x38241001, 0x55FDE68A, 0xFFFFFBEB, 0xFFFDE68A, 0xFFFBBF24),
        grad("grad_sakura_dusk", "Sakura Dusk", 0xFF3B152C, 0xFF832E5B, 0x38FFFFFF, 0x66F472B6, 0x33210B18, 0x55FBCFE8, 0xFFFDF2F8, 0xFFFBCFE8, 0xFFF472B6),
        grad("grad_tropical_lagoon", "Tropical Lagoon", 0xFF06323B, 0xFF0D7377, 0x38FFFFFF, 0x662DD4BF, 0x35042026, 0x5599F6E4, 0xFFF0FDFA, 0xFFCCFBF1, 0xFF2DD4BF),
        grad("grad_velvet_rose", "Velvet Rose", 0xFF2D0A1B, 0xFF701A3B, 0x38FFFFFF, 0x66FB7185, 0x351C0611, 0x55FDA4AF, 0xFFFFF1F2, 0xFFFECDD3, 0xFFFB7185),
        grad("grad_arctic_dawn", "Arctic Dawn", 0xFFDDECF8, 0xFFF5E6F4, 0xCCFFFFFF, 0xFFBAE6FD, 0x99E2EBF6, 0x8094A3B8, 0xFF1E293B, 0xFF64748B, 0xFF0284C7, isDark = false),
        grad("grad_mango_sorbet", "Mango Sorbet", 0xFFFFEDD5, 0xFFFECACA, 0xCCFFFFFF, 0xFFFDBA74, 0x99FDE2C4, 0x80EA580C, 0xFF431407, 0xFF9A3412, 0xFFEA580C, isDark = false),
        grad("grad_cosmic_violet", "Cosmic Violet", 0xFF130B2E, 0xFF3B0764, 0x38E879F9, 0x66A855F7, 0x3B0A051A, 0x55D8B4FE, 0xFFFAF5FF, 0xFFE9D5FF, 0xFFE879F9),
        grad("grad_emerald_tide", "Emerald Tide", 0xFF062925, 0xFF0B6E4F, 0x38FFFFFF, 0x6634D399, 0x33041A17, 0x556EE7B7, 0xFFECFDF5, 0xFFA7F3D0, 0xFF34D399),
        grad("grad_crimson_horizon", "Crimson Horizon", 0xFF24090C, 0xFF7F1D1D, 0x38FFFFFF, 0x66F87171, 0x38170608, 0x55FCA5A5, 0xFFFEF2F2, 0xFFFECACA, 0xFFEF4444),
        grad("grad_mint_lemonade", "Mint Lemonade", 0xFFD1FAE5, 0xFFFEF9C3, 0xCCFFFFFF, 0xFF6EE7B7, 0x99D9F5E3, 0x8010B981, 0xFF064E3B, 0xFF047857, 0xFF059669, isDark = false),
        grad("grad_twilight_harbor", "Twilight Harbor", 0xFF1E1B4B, 0xFF312E81, 0x38FFFFFF, 0x66818CF8, 0x38131133, 0x55A5B4FC, 0xFFEEF2FF, 0xFFC7D2FE, 0xFF818CF8),
        grad("grad_peach_fuzz", "Peach Fuzz", 0xFFFEE2E2, 0xFFFFEDD5, 0xCCFFFFFF, 0xFFFDBA74, 0x99FBD6D0, 0x80F97316, 0xFF431407, 0xFF9A3412, 0xFFEA580C, isDark = false),
        grad("grad_electric_sky", "Electric Sky", 0xFF0C2D48, 0xFF145DA0, 0x38FFFFFF, 0x6638BDF8, 0x35071C2E, 0x557DD3FC, 0xFFF0F9FF, 0xFFBAE6FD, 0xFF38BDF8),
        grad("grad_deep_space", "Deep Space", 0xFF050714, 0xFF1E293B, 0x35FFFFFF, 0x666366F1, 0x4003040A, 0x4564748B, 0xFFF8FAFC, 0xFF94A3B8, 0xFF6366F1),
        grad("grad_copper_sunset", "Copper Sunset", 0xFF2B170B, 0xFF7C2D12, 0x38FFFFFF, 0x66FB923C, 0x381C0E06, 0x55FDBA74, 0xFFFFF7ED, 0xFFFED7AA, 0xFFFB923C),
        grad("grad_glacier_blue", "Glacier Blue", 0xFFE0F2FE, 0xFFCFFAFE, 0xCCFFFFFF, 0xFF7DD3FC, 0x99CCEBFB, 0x800284C7, 0xFF0C4A6E, 0xFF0369A1, 0xFF0284C7, isDark = false),
        grad("grad_berry_blast", "Berry Blast", 0xFF3B0764, 0xFF9D174D, 0x38FFFFFF, 0x66F472B6, 0x3824043D, 0x55F9A8D4, 0xFFFDF2F8, 0xFFFBCFE8, 0xFFF472B6),
        grad("grad_neon_lime", "Neon Lime", 0xFF0A2411, 0xFF1E5128, 0x38A3E635, 0x6684CC16, 0x3806170B, 0x55BEF264, 0xFFF7FEE7, 0xFFD9F99D, 0xFFA3E635),
        grad("grad_desert_mirage", "Desert Mirage", 0xFF451A03, 0xFFB45309, 0x38FFFFFF, 0x66FBBF24, 0x382E1102, 0x55FDE68A, 0xFFFFFBEB, 0xFFFDE68A, 0xFFF59E0B),
        grad("grad_starlight_indigo", "Starlight Indigo", 0xFF0F172A, 0xFF3730A3, 0x38FFFFFF, 0x66818CF8, 0x38090E1A, 0x55818CF8, 0xFFEEF2FF, 0xFFC7D2FE, 0xFF818CF8)
    )

    // -------------------------------------------------------------------------
    // 3. RGB & Gaming Glow (15 themes)
    // -------------------------------------------------------------------------
    private val rgbGamingThemes: List<KeyboardThemeSpec> = listOf(
        rgb("rgb_spectrum_wave", "RGB Spectrum Wave", 0xFF07080D, 0xFF131520, 0xFF00F5D4, 0xFFFF2A85, animated = true),
        rgb("rgb_neon_matrix", "Neon Matrix", 0xFF040D07, 0xFF0C1C11, 0xFF00FF66, 0xFF00FF66, animated = false),
        rgb("rgb_cyberpunk_duo", "Cyberpunk Pink/Cyan", 0xFF0D061A, 0xFF1A0F2E, 0xFFFF2A85, 0xFF00F0FF, animated = true),
        rgb("rgb_carbon_red", "Carbon Fiber Red", 0xFF0D0D10, 0xFF1A1A20, 0xFFFF1E42, 0xFFFF1E42, style = ThemeSurfaceStyle.CARBON),
        rgb("rgb_plasma_violet", "Plasma Violet", 0xFF0E081A, 0xFF1C1130, 0xFFC026D3, 0xFF818CF8, animated = true),
        rgb("rgb_volt_yellow", "Volt Gaming Yellow", 0xFF0C0C08, 0xFF1B1B12, 0xFFFACC15, 0xFFFACC15, animated = false),
        rgb("rgb_hyper_ice", "Hyper Ice Glow", 0xFF050E17, 0xFF0D1D2E, 0xFF38BDF8, 0xFF22D3EE, animated = false),
        rgb("rgb_laser_magenta", "Laser Magenta", 0xFF140514, 0xFF260D26, 0xFFF43F5E, 0xFFE879F9, animated = false),
        rgb("rgb_toxic_venom", "Toxic Venom", 0xFF080F06, 0xFF142410, 0xFF84CC16, 0xFF22C55E, animated = false),
        rgb("rgb_stealth_rgb", "Stealth Carbon RGB", 0xFF080A0C, 0xFF14181D, 0xFF34D399, 0xFF38BDF8, animated = true, style = ThemeSurfaceStyle.CARBON),
        rgb("rgb_nitro_blue", "Nitro Blue Pulse", 0xFF060B1A, 0xFF101B38, 0xFF3B82F6, 0xFF60A5FA, animated = false),
        rgb("rgb_arcade_synth", "Arcade Synthwave", 0xFF160826, 0xFF271042, 0xFFFB7185, 0xFFF59E0B, animated = true),
        rgb("rgb_crimson_core", "Crimson Overclock", 0xFF120608, 0xFF240F13, 0xFFEF4444, 0xFFFB923C, animated = false),
        rgb("rgb_quantum_teal", "Quantum Teal", 0xFF041214, 0xFF0B2428, 0xFF14B8A6, 0xFF2DD4BF, animated = false),
        rgb("rgb_ember_pulse", "Ember Pulse", 0xFF140A05, 0xFF26140A, 0xFFF97316, 0xFFFBBF24, animated = true)
    )

    // -------------------------------------------------------------------------
    // 4. Glassmorphism & Material You (20 themes)
    // -------------------------------------------------------------------------
    private val glassMaterialThemes: List<KeyboardThemeSpec> = listOf(
        glass("glass_frosted_snow", "Frosted Snow Glass", 0xFFE6ECF5, 0xFFF4F7FC, 0xB8FFFFFF, 0xFFD9E6F7, 0x99E3EBF6, 0x99FFFFFF, 0xFF182230, 0xFF64748B, 0xFF0B6E4F, isDark = false),
        glass("glass_smoked_obsidian", "Smoked Obsidian Glass", 0xFF0F141A, 0xFF1C2630, 0x42FFFFFF, 0x6E38BDF8, 0x2EFFFFFF, 0x45FFFFFF, 0xFFF1F5F9, 0xFF94A3B8, 0xFF38BDF8, isDark = true),
        glass("glass_material_emerald", "Material You Emerald", 0xFFD7F2E7, 0xFFEBF9F3, 0xCCFFFFFF, 0xFFA7F3D0, 0xA0C7E9DA, 0x90059669, 0xFF063827, 0xFF2F6F58, 0xFF0B6E4F, isDark = false),
        glass("glass_material_cobalt", "Material You Cobalt", 0xFFDCE8FA, 0xFFEEF4FD, 0xCCFFFFFF, 0xFFBFDBFE, 0xA0CADBF5, 0x902563EB, 0xFF102A54, 0xFF476391, 0xFF2563EB, isDark = false),
        glass("glass_pastel_peach", "Pastel Peach Glass", 0xFFFDE6D8, 0xFFFFF3EC, 0xCCFFFFFF, 0xFFFED7AA, 0xA0F8D7C4, 0x90FB923C, 0xFF4A210B, 0xFF8C5336, 0xFFEA580C, isDark = false),
        glass("glass_pastel_mint", "Pastel Mint Glass", 0xFFD5F5EA, 0xFFECFCF6, 0xCCFFFFFF, 0xFFA7F3D0, 0xA0C3ECDD, 0x9010B981, 0xFF064E3B, 0xFF3B7A67, 0xFF059669, isDark = false),
        glass("glass_pastel_lilac", "Pastel Lilac Glass", 0xFFE9E2FA, 0xFFF6F2FF, 0xCCFFFFFF, 0xFFDDD6FE, 0xA0D9CEF5, 0x908B5CF6, 0xFF2E1065, 0xFF6D5899, 0xFF7C3AED, isDark = false),
        glass("glass_rose_quartz", "Rose Quartz Glass", 0xFFFBE2EB, 0xFFFFF2F7, 0xCCFFFFFF, 0xFFFBCFE8, 0xA0F5D0DF, 0x90EC4899, 0xFF500724, 0xFF9D4B6C, 0xFFDB2777, isDark = false),
        glass("glass_sky_glass", "Sky Frosted Glass", 0xFFD8EFFD, 0xFFEDF8FF, 0xCCFFFFFF, 0xFFBAE6FD, 0xA0C4E4F8, 0x900EA5E9, 0xFF0C4A6E, 0xFF467796, 0xFF0284C7, isDark = false),
        glass("glass_amber_frost", "Amber Frost Glass", 0xFFFEF0C7, 0xFFFFF9E6, 0xCCFFFFFF, 0xFFFDE68A, 0xA0F8E3AB, 0x90D97706, 0xFF451A03, 0xFF8C5A1E, 0xFFD97706, isDark = false),
        glass("glass_translucent_slate", "Translucent Slate", 0xFF1A222C, 0xFF2B3745, 0x3CFFFFFF, 0x66818CF8, 0x26FFFFFF, 0x45CBD5E1, 0xFFF8FAFC, 0xFF94A3B8, 0xFF818CF8, isDark = true),
        glass("glass_crystal_teal", "Crystal Teal Glass", 0xFF0A2A2E, 0xFF15474D, 0x3DFFFFFF, 0x662DD4BF, 0x29FFFFFF, 0x4D5EEAD4, 0xFFF0FDFA, 0xFF99F6E4, 0xFF2DD4BF, isDark = true),
        glass("glass_blush_frosted", "Blush Frosted", 0xFF331524, 0xFF54233C, 0x3BFFFFFF, 0x66F472B6, 0x26FFFFFF, 0x4DF9A8D4, 0xFFFDF2F8, 0xFFFBCFE8, 0xFFF472B6, isDark = true),
        glass("glass_sage_glass", "Sage Botanical Glass", 0xFF162920, 0xFF244234, 0x3BFFFFFF, 0x664ADE80, 0x26FFFFFF, 0x4D86EFAC, 0xFFECFDF5, 0xFFA7F3D0, 0xFF4ADE80, isDark = true),
        glass("glass_periwinkle", "Periwinkle Glass", 0xFFE0E7FF, 0xFFF0F4FF, 0xCCFFFFFF, 0xFFC7D2FE, 0xA0CFD9FC, 0x906366F1, 0xFF1E1B4B, 0xFF52568E, 0xFF4F46E5, isDark = false),
        glass("glass_cream_frost", "Cream Frost", 0xFFF5EFE3, 0xFFFCF9F2, 0xCCFFFFFF, 0xFFE7DBC5, 0xA0EAE0CE, 0x90A18862, 0xFF2B2113, 0xFF786852, 0xFFB45309, isDark = false),
        glass("glass_ocean_glass", "Deep Ocean Glass", 0xFF0A1D37, 0xFF163861, 0x3BFFFFFF, 0x6638BDF8, 0x26FFFFFF, 0x4D7DD3FC, 0xFFF0F9FF, 0xFFBAE6FD, 0xFF38BDF8, isDark = true),
        glass("glass_coral_mist", "Coral Mist Glass", 0xFFFEE4E2, 0xFFFFF4F3, 0xCCFFFFFF, 0xFFFECACA, 0xA0F9D3D0, 0x90F87171, 0xFF541414, 0xFF944C4C, 0xFFEF4444, isDark = false),
        glass("glass_midnight_frost", "Midnight Frost", 0xFF111322, 0xFF222742, 0x3BFFFFFF, 0x66A5B4FC, 0x26FFFFFF, 0x4DC7D2FE, 0xFFEEF2FF, 0xFFA5B4FC, 0xFF818CF8, isDark = true),
        glass("glass_dynamic_you", "Dynamic Adaptive You", 0xFF12231F, 0xFF1E3A33, 0x40FFFFFF, 0x7034D399, 0x2AFFFFFF, 0x556EE7B7, 0xFFECFDF5, 0xFFA7F3D0, 0xFF34D399, isDark = true)
    )

    // -------------------------------------------------------------------------
    // 5. Luxury & Textured Designs (25 themes -> 105 total!)
    // -------------------------------------------------------------------------
    private val luxuryTextureThemes: List<KeyboardThemeSpec> = listOf(
        lux("lux_brushed_titanium", "Brushed Titanium", 0xFF2B3038, 0xFF3E4550, 0xFF4B5360, 0xFF636D7D, 0xFF373E48, 0xFF758091, 0xFFF8FAFC, 0xFFCBD5E1, 0xFF38BDF8, ThemeSurfaceStyle.BRUSHED_METAL),
        lux("lux_brushed_gold", "Brushed Gold", 0xFF2E2412, 0xFF4F3E1E, 0xFF3F3117, 0xFF6B5327, 0xFF2A200E, 0xFFD4AF37, 0xFFFFF7D6, 0xFFE5C878, 0xFFD4AF37, ThemeSurfaceStyle.BRUSHED_METAL),
        lux("lux_dark_walnut", "Dark Walnut Wood", 0xFF24160E, 0xFF3D2518, 0xFF4B2F1F, 0xFF6B442D, 0xFF331F14, 0xFF7C5138, 0xFFFBF3EC, 0xFFD4B59E, 0xFFD97706, ThemeSurfaceStyle.WOOD),
        lux("lux_oak_grain", "Natural Oak Grain", 0xFFD9B991, 0xFFC7A174, 0xFFF5E6D3, 0xFFE6CBA8, 0xFFE3C8A8, 0xFFB0895E, 0xFF301F10, 0xFF6E4E30, 0xFF9A3412, ThemeSurfaceStyle.WOOD, isDark = false),
        lux("lux_carrara_marble", "Carrara White Marble", 0xFFECEEF0, 0xFFDDE2E7, 0xE6FFFFFF, 0xFFD8E0E8, 0xCCE2E7EC, 0xFFB8C2CC, 0xFF1E242B, 0xFF64707D, 0xFF0B6E4F, ThemeSurfaceStyle.MARBLE, isDark = false),
        lux("lux_nero_marble", "Nero Black Marble", 0xFF0F1114, 0xFF1D2126, 0xD820252C, 0xFF333B46, 0xD8171B20, 0xFF47505C, 0xFFF3F6F9, 0xFF9BA6B2, 0xFFD4AF37, ThemeSurfaceStyle.MARBLE),
        lux("lux_gold_black", "Gold & Black Luxury", 0xFF0A0908, 0xFF1A1610, 0xFF171410, 0xFF2D261A, 0xFF12100C, 0xFFD4AF37, 0xFFFCE9B0, 0xFFB89B5E, 0xFFEAB308, ThemeSurfaceStyle.BRUSHED_METAL),
        lux("lux_retro_typewriter", "Retro Typewriter Ivory", 0xFFDDD5C4, 0xFFC9BEA8, 0xFFFAF6EC, 0xFFE7DEC9, 0xFFC4B89F, 0xFF8C7D65, 0xFF231D15, 0xFF6B5E4B, 0xFFB91C1C, ThemeSurfaceStyle.TYPEWRITER, isDark = false),
        lux("lux_vintage_mech", "Vintage Mechanical", 0xFF2B2A27, 0xFF1F1E1C, 0xFF42403C, 0xFF5C5953, 0xFF363431, 0xFF6E6A63, 0xFFF2EFE9, 0xFFAFA99E, 0xFFEA580C, ThemeSurfaceStyle.TYPEWRITER),
        lux("lux_leather_saddle", "Saddle Leather", 0xFF2D1910, 0xFF47281A, 0xFF3E2317, 0xFF5E3725, 0xFF2B170E, 0xFF8C5A3C, 0xFFF8EDE3, 0xFFCAA58C, 0xFFD97706, ThemeSurfaceStyle.WOOD),
        lux("lux_rose_gold_velvet", "Rose Gold Velvet", 0xFF2A181D, 0xFF42252D, 0xFF3A2128, 0xFF59343F, 0xFF2E191F, 0xFFE0A3A8, 0xFFFDF2F4, 0xFFD4A5AC, 0xFFF472B6, ThemeSurfaceStyle.BRUSHED_METAL),
        lux("lux_champagne_silk", "Champagne Silk", 0xFFF1E8DA, 0xFFE3D4BE, 0xFFFDF9F2, 0xFFEADBC4, 0xFFE9DCC8, 0xFFC4AE8D, 0xFF2E2417, 0xFF7A6850, 0xFFB45309, ThemeSurfaceStyle.MARBLE, isDark = false),
        lux("lux_platinum_carbon", "Platinum Carbon", 0xFF15181C, 0xFF23282F, 0xFF292F38, 0xFF3D4654, 0xFF1E232A, 0xFF5A6678, 0xFFF1F5F9, 0xFF94A3B8, 0xFF94A3B8, ThemeSurfaceStyle.CARBON),
        lux("lux_copper_patina", "Copper Patina", 0xFF162B2B, 0xFF2C4A47, 0xFF233E3C, 0xFF375E5B, 0xFF1B3130, 0xFFC27D52, 0xFFF2F7F6, 0xFFA2C4C0, 0xFFD97706, ThemeSurfaceStyle.BRUSHED_METAL),
        lux("lux_emerald_velvet", "Emerald Velvet Gold", 0xFF071F19, 0xFF0F382E, 0xFF0E2F26, 0xFF194F41, 0xFF0A241D, 0xFFC9A227, 0xFFECFDF5, 0xFF96C7B7, 0xFFD4AF37, ThemeSurfaceStyle.MARBLE),
        lux("lux_obsidian_chrome", "Obsidian Chrome", 0xFF0B0C0E, 0xFF1C1F24, 0xFF1B1E23, 0xFF30353E, 0xFF14161A, 0xFF7B8594, 0xFFFFFFFF, 0xFF9EA7B5, 0xFFE2E8F0, ThemeSurfaceStyle.BRUSHED_METAL),
        lux("lux_slate_stone", "Slate Stone", 0xFF262D34, 0xFF37414B, 0xFF343E48, 0xFF4A5764, 0xFF2B333C, 0xFF5D6C7B, 0xFFF1F5F9, 0xFFA4B1BE, 0xFF38BDF8, ThemeSurfaceStyle.MARBLE),
        lux("lux_sand_linen", "Sand Linen", 0xFFEBE4D5, 0xFFDDD3BF, 0xFFFAF6EE, 0xFFE6DCC8, 0xFFE5DBC7, 0xFFC2B49B, 0xFF29231B, 0xFF706556, 0xFF0B6E4F, ThemeSurfaceStyle.TYPEWRITER, isDark = false),
        lux("lux_mahogany_classic", "Mahogany Classic", 0xFF2A1111, 0xFF4A1D1D, 0xFF421A1A, 0xFF632828, 0xFF331414, 0xFF9E5A47, 0xFFFCF0EE, 0xFFD4A39D, 0xFFEAB308, ThemeSurfaceStyle.WOOD),
        lux("lux_silver_mist", "Silver Mist Metal", 0xFFDDE2E8, 0xFFCBD2DC, 0xFFF5F7FA, 0xFFDCE3EC, 0xFFE0E5EC, 0xFFA5B0BF, 0xFF1A2029, 0xFF5A6675, 0xFF2563EB, ThemeSurfaceStyle.BRUSHED_METAL, isDark = false),
        lux("lux_imperial_ruby", "Imperial Ruby Gold", 0xFF21080E, 0xFF3D0F1A, 0xFF330D16, 0xFF521624, 0xFF260910, 0xFFD4AF37, 0xFFFFF1F2, 0xFFD49AA5, 0xFFD4AF37, ThemeSurfaceStyle.MARBLE),
        lux("lux_sapphire_silk", "Sapphire Silk", 0xFF09142B, 0xFF142954, 0xFF12244A, 0xFF1E3C7A, 0xFF0D1B38, 0xFF60A5FA, 0xFFEFF6FF, 0xFF93B8E8, 0xFF60A5FA, ThemeSurfaceStyle.MARBLE),
        lux("lux_onyx_diamond", "Onyx Diamond", 0xFF070709, 0xFF14151A, 0xFF16171C, 0xFF282A33, 0xFF101115, 0xFFB8C4D4, 0xFFFAFAFC, 0xFF98A0AD, 0xFF38BDF8, ThemeSurfaceStyle.CARBON),
        lux("lux_bamboo_natural", "Bamboo Natural", 0xFFE5DFC5, 0xFFD5CCA8, 0xFFFAF7EC, 0xFFE7DFC3, 0xFFE5DEC2, 0xFFB4A77A, 0xFF282414, 0xFF6E6748, 0xFF047857, ThemeSurfaceStyle.WOOD, isDark = false),
        lux("lux_bronze_atelier", "Bronze Atelier", 0xFF211711, 0xFF38271C, 0xFF322319, 0xFF4F3727, 0xFF261B13, 0xFFCD7F32, 0xFFFAF0E6, 0xFFC7A489, 0xFFCD7F32, ThemeSurfaceStyle.BRUSHED_METAL)
    )

    private fun solid(
        id: String,
        name: String,
        bg: Long,
        keyBg: Long,
        keyPressed: Long,
        funcBg: Long,
        border: Long,
        text: Long,
        subText: Long,
        accent: Long,
        isDark: Boolean = true
    ) = KeyboardThemeSpec(
        id = id,
        name = name,
        category = ThemeCategory.SOLID_MINIMAL,
        bgStart = bg,
        bgEnd = bg,
        keyBg = keyBg,
        keyPressedBg = keyPressed,
        functionalKeyBg = funcBg,
        keyBorder = border,
        keyText = text,
        keySubText = subText,
        accent = accent,
        toolbarBg = bg,
        isDark = isDark,
        surfaceStyle = ThemeSurfaceStyle.SOLID
    )

    private fun grad(
        id: String,
        name: String,
        bgStart: Long,
        bgEnd: Long,
        keyBg: Long,
        keyPressed: Long,
        funcBg: Long,
        border: Long,
        text: Long,
        subText: Long,
        accent: Long,
        isDark: Boolean = true
    ) = KeyboardThemeSpec(
        id = id,
        name = name,
        category = ThemeCategory.GRADIENT,
        bgStart = bgStart,
        bgEnd = bgEnd,
        keyBg = keyBg,
        keyPressedBg = keyPressed,
        functionalKeyBg = funcBg,
        keyBorder = border,
        keyText = text,
        keySubText = subText,
        accent = accent,
        toolbarBg = bgStart,
        isDark = isDark,
        surfaceStyle = ThemeSurfaceStyle.GRADIENT
    )

    private fun rgb(
        id: String,
        name: String,
        bg: Long,
        keyBg: Long,
        glowBorder: Long,
        accent: Long,
        animated: Boolean = false,
        style: ThemeSurfaceStyle = if (animated) ThemeSurfaceStyle.RGB_ANIMATED else ThemeSurfaceStyle.RGB_GLOW
    ) = KeyboardThemeSpec(
        id = id,
        name = name,
        category = ThemeCategory.RGB_GAMING,
        bgStart = bg,
        bgEnd = bg,
        keyBg = keyBg,
        keyPressedBg = (0x55000000L or (accent and 0x00FFFFFFL)),
        functionalKeyBg = bg,
        keyBorder = glowBorder,
        keyText = 0xFFF8FAFC,
        keySubText = accent,
        accent = accent,
        toolbarBg = bg,
        isDark = true,
        surfaceStyle = if (animated && style != ThemeSurfaceStyle.CARBON) ThemeSurfaceStyle.RGB_ANIMATED else style
    )

    private fun glass(
        id: String,
        name: String,
        bgStart: Long,
        bgEnd: Long,
        keyBg: Long,
        keyPressed: Long,
        funcBg: Long,
        border: Long,
        text: Long,
        subText: Long,
        accent: Long,
        isDark: Boolean
    ) = KeyboardThemeSpec(
        id = id,
        name = name,
        category = ThemeCategory.GLASS_MATERIAL,
        bgStart = bgStart,
        bgEnd = bgEnd,
        keyBg = keyBg,
        keyPressedBg = keyPressed,
        functionalKeyBg = funcBg,
        keyBorder = border,
        keyText = text,
        keySubText = subText,
        accent = accent,
        toolbarBg = bgStart,
        isDark = isDark,
        surfaceStyle = ThemeSurfaceStyle.GLASS
    )

    private fun lux(
        id: String,
        name: String,
        bgStart: Long,
        bgEnd: Long,
        keyBg: Long,
        keyPressed: Long,
        funcBg: Long,
        border: Long,
        text: Long,
        subText: Long,
        accent: Long,
        style: ThemeSurfaceStyle,
        isDark: Boolean = true
    ) = KeyboardThemeSpec(
        id = id,
        name = name,
        category = ThemeCategory.LUXURY_TEXTURE,
        bgStart = bgStart,
        bgEnd = bgEnd,
        keyBg = keyBg,
        keyPressedBg = keyPressed,
        functionalKeyBg = funcBg,
        keyBorder = border,
        keyText = text,
        keySubText = subText,
        accent = accent,
        toolbarBg = bgStart,
        isDark = isDark,
        surfaceStyle = style
    )
}
