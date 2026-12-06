package com.dungeon.descent.core

/**
 * Text for a speech engine (SpeechText.swift): every number is written out in
 * words first, the way a person would say it ("Floor 21" → "Floor twenty one").
 */
object SpeechText {
    private val pattern = Regex("""(?<![\d.,])(-)?(\d{1,3}(?:,\d{3})+|\d+)(\.\d+)?(%|st|nd|rd|th)?""")

    fun spellNumbers(raw: String): String {
        // A range between numbers ("20-35 damage") is "twenty to thirty five".
        var text = raw.replace(Regex("""(\d)\s*[-–]\s*(\d)"""), "$1 to $2")
        // Gold written short ("+95g", "1,200g").
        text = text.replace(Regex("""(\d)g(?![A-Za-z])"""), "$1 gold")
        val out = StringBuilder()
        var last = 0
        for (m in pattern.findAll(text)) {
            out.append(text, last, m.range.first)
            fun part(i: Int): String? = m.groups[i]?.value
            val digits = (part(2) ?: "").replace(",", "")
            var words = say(digits.toIntOrNull() ?: 0)
            val suffix = part(4)
            if (suffix != null && suffix != "%") words = ordinal(words)
            part(3)?.let { frac -> words += " point " + frac.drop(1).map { say(it.digitToInt()) }.joinToString(" ") }
            // A minus sign, not a dash between words ("HP -5", but "2-3 turns").
            if (part(1) != null) {
                val before = if (m.range.first > 0) text[m.range.first - 1] else ' '
                words = (if (before == ' ' || before == '(') "minus " else "") + words
            }
            if (suffix == "%") words += " percent"
            // Glued to letters ("x1.5", "Lv5", "3x"): a space either side.
            val start = m.range.first
            val end = m.range.last + 1
            if (start > 0 && text[start - 1].isLetter()) words = " $words"
            if (end < text.length && text[end].isLetter()) words += " "
            out.append(words)
            last = end
        }
        out.append(text, last, text.length)
        return out.toString()
    }

    private val ones = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
    private val tens = listOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

    /** A whole number in words ("three thousand eighty two"), without hyphens. */
    fun say(n: Int): String = say(n.toLong())

    private fun say(n: Long): String {
        if (n < 0) return "minus " + say(-n)
        if (n < 20) return ones[n.toInt()]
        if (n < 100) return tens[(n / 10).toInt()] + (if (n % 10 > 0) " " + ones[(n % 10).toInt()] else "")
        if (n < 1000) return ones[(n / 100).toInt()] + " hundred" + (if (n % 100 > 0) " " + say(n % 100) else "")
        for ((size, name) in listOf(1_000_000_000_000L to "trillion", 1_000_000_000L to "billion", 1_000_000L to "million", 1000L to "thousand")) {
            if (n >= size) return say(n / size) + " " + name + (if (n % size > 0) " " + say(n % size) else "")
        }
        return n.toString()
    }

    /** "twenty one" → "twenty first". */
    internal fun ordinal(words: String): String {
        val w = words.split(" ").toMutableList()
        if (w.isEmpty()) return words
        val lastWord = w.removeAt(w.size - 1)
        val special = mapOf("one" to "first", "two" to "second", "three" to "third", "five" to "fifth", "eight" to "eighth",
            "nine" to "ninth", "twelve" to "twelfth")
        val o = special[lastWord] ?: (if (lastWord.endsWith("y")) lastWord.dropLast(1) + "ieth" else lastWord + "th")
        return (w + o).joinToString(" ")
    }
}
