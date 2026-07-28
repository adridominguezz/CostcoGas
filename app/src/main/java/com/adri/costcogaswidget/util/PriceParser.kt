package com.adri.costcogaswidget.util

/**
 * Extracts a gasoline price from the free-form text of a Telegram message.
 *
 * The exact wording/format used by the source channel is not known with
 * certainty yet, so this is intentionally permissive and easy to tweak.
 * Expected examples this should match:
 *   "1,679 €/L"
 *   "1.679€/l"
 *   "Precio actual: 1,679 €"
 *   "Gasolina 95: 1,679€/L"
 *
 * The regex looks for a decimal number (comma or dot as separator) that is
 * immediately followed - allowing optional whitespace - by an euro sign
 * and/or a per-liter unit ("/L", "/l", "€/L"...). Adjust PRICE_REGEX below
 * if the real message format turns out to differ.
 */
object PriceParser {

    private val PRICE_REGEX = Regex(
        """(\d{1,3}[.,]\d{2,3})\s*€?\s*/?\s*[lL]?""",
        RegexOption.IGNORE_CASE
    )

    private val EURO_NEARBY_REGEX = Regex(
        """(\d{1,3}[.,]\d{2,3})\s*€"""
    )

    /**
     * Returns the extracted price as a normalized string (e.g. "1,679 €/L"),
     * or null if no price-looking substring was found in [text].
     */
    fun extractPrice(text: String?): String? {
        if (text.isNullOrBlank()) return null

        val match = EURO_NEARBY_REGEX.find(text) ?: PRICE_REGEX.find(text)
        val rawNumber = match?.groupValues?.get(1) ?: return null

        return "$rawNumber €/L"
    }
}
