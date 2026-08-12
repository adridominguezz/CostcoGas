package com.adri.costcogaswidget.util

/**
 * Extracts the price of a single fuel type at a single Costco station from
 * the multi-station price-list message posted in the channel. Real message
 * format:
 *
 *   ⛽ PRECIOS COMBUSTIBLE SOCIOS
 *   Actualización: 30/07/2026 11:07
 *   @costco_gasolineras
 *
 *   SESTAO · Bizkaia
 *   ⛽ Diesel Plus          · 1.629 € ⬆️
 *   ⛽ Gas95 E5 Plus    · 1.579 €
 *   ⛽ Gas98 E5 Plus    · 1.699 €
 *
 *   SEVILLA · Sevilla
 *   ⛽ Diesel Plus          · 1.585 €
 *   ⛽ Gas95 E5 Plus    · 1.489 €
 *
 *   ZARAGOZA · Zaragoza
 *   ...
 *
 * Each station's block starts with a "<CITY> · <Province>" line and is
 * followed by one "⛽ <fuel> · <price> €" line per fuel type, until the next
 * blank line. To track a different station/fuel, change TARGET_STATION /
 * TARGET_FUEL_REGEX below - this is the only place that needs touching.
 */
object PriceParser {

    private const val TARGET_STATION = "SEVILLA"
    private val TARGET_FUEL_REGEX = Regex("""Gas\s*95\s*E5\s*Plus""", RegexOption.IGNORE_CASE)
    private val PRICE_REGEX = Regex("""(\d{1,3}[.,]\d{2,3})\s*€""")

    /**
     * Returns the extracted price as a normalized string (e.g. "1,489 €/L"),
     * or null if [text] doesn't contain a TARGET_FUEL price line inside
     * TARGET_STATION's block.
     */
    fun extractPrice(text: String?): String? {
        if (text.isNullOrBlank()) return null

        val lines = text.lines()
        val stationLineIndex = lines.indexOfFirst { it.trim().startsWith(TARGET_STATION, ignoreCase = true) }
        if (stationLineIndex == -1) return null

        for (i in (stationLineIndex + 1) until lines.size) {
            val line = lines[i]
            if (line.isBlank()) break // end of this station's block

            if (!TARGET_FUEL_REGEX.containsMatchIn(line)) continue
            val rawNumber = PRICE_REGEX.find(line)?.groupValues?.get(1) ?: continue
            return "$rawNumber €/L"
        }
        return null
    }
}
