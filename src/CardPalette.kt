package net.stellafield.lumintap

internal data class CardPalette(val start: Int, val end: Int, val accent: Int) {
    companion object {
        private val themes =
            listOf(
                CardPalette(0xFF005A50.toInt(), 0xFF0B2F2B.toInt(), 0xFF8EF5E4.toInt()),
                CardPalette(0xFF1F4E79.toInt(), 0xFF0D253D.toInt(), 0xFF9FCAFF.toInt()),
                CardPalette(0xFF3E5A2C.toInt(), 0xFF1B2B12.toInt(), 0xFFC5E8A2.toInt()),
                CardPalette(0xFF7D3B2B.toInt(), 0xFF3C1B14.toInt(), 0xFFFFB5A0.toInt()),
                CardPalette(0xFF6B4E16.toInt(), 0xFF332308.toInt(), 0xFFFAD27C.toInt()),
                CardPalette(0xFF5A335C.toInt(), 0xFF281529.toInt(), 0xFFEDB8F0.toInt()),
                CardPalette(0xFF34416E.toInt(), 0xFF171E38.toInt(), 0xFFB8C6FF.toInt()),
                CardPalette(0xFF2F3837.toInt(), 0xFF151919.toInt(), 0xFFB7CBC8.toInt()),
            )

        operator fun get(id: Int) = themes[Math.floorMod(id, themes.size)]
    }
}
