package com.dungeon.descent.core

import java.text.Normalizer

/**
 * 12.1 VOICE COMMANDS IN FIGHTS (VoiceCommands.swift): what was heard, matched
 * to one of the moves on screen. The longest phrase whose words were all heard
 * wins; among equals, the first.
 */
object VoiceCommands {
    data class Option(val phrase: String, val action: String)

    internal fun words(s: String): List<String> {
        val plain = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        return plain.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    }

    fun match(heard: String, options: List<Option>): String? {
        val said = words(heard).toSet()
        if (said.isEmpty()) return null
        val ordered = options.withIndex().sortedWith(compareByDescending<IndexedValue<Option>> { words(it.value.phrase).size }.thenBy { it.index })
        for ((_, o) in ordered) {
            val need = words(o.phrase)
            if (need.isNotEmpty() && need.all { it in said }) return o.action
        }
        return null
    }

    /** The basic moves every fight has (solo and co-op share the action names). */
    val basics: List<Option> = listOf(
        Option("heavy", "heavy"), Option("heavy attack", "heavy"), Option("heavy strike", "heavy"), Option("smash", "heavy"),
        Option("attack", "attack"), Option("hit", "attack"), Option("strike", "attack"), Option("fight", "attack"),
        Option("defend", "defend"), Option("block", "defend"), Option("guard", "defend"), Option("shield", "defend"),
        Option("potion", "potion"), Option("drink", "potion"), Option("heal me", "potion"),
        Option("shoot", "gun"), Option("gun", "gun"), Option("fire", "gun"),
    )
}
