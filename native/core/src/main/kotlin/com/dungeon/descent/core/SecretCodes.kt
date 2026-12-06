package com.dungeon.descent.core

import java.time.Instant
import java.time.ZoneId

/** 12.1 (SecretCodes.swift): the web version's secret console codes, typed in the Command Center. */
object SecretCodes {
    /** Chaos Mode: set by the app from dd_chaos_mode. */
    @Volatile var chaos = false

    fun isChaos(store: GameStore) = store.getItem("dd_chaos_mode") == "1"

    fun setChaos(on: Boolean, store: GameStore) {
        if (on) store.setItem("dd_chaos_mode", "1") else store.removeItem("dd_chaos_mode")
        chaos = on
    }

    /** What a code does, or null when it isn't one. [now] is milliseconds since 1970. */
    fun run(raw: String, store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String? {
        val code = raw.uppercase().filter { !it.isWhitespace() }
        val date = Instant.ofEpochMilli(now).atZone(zone)
        fun minion(id: String, name: String, icon: String, atk: Int): String {
            val list = Home.minions(store).toMutableList()
            if (list.any { it.id == id }) return "$name is already one of your minions."
            if (list.size >= Home.maxMinions) return "You already have ${Home.maxMinions} minions. Release one at Home first."
            list += Minion(id, name, icon, atk, "elite", now.toDouble())
            Home.saveMinions(list, store)
            return "$icon $name joins your minions."
        }
        return when (code) {
            "UUDDLRLRBA", "KONAMI" -> {
                setChaos(true, store)
                "THE KONAMI CODE. You know the old ways. CHAOS MODE ACTIVATED. Nothing is safe. Everything is possible. Enemies and gold are unpredictable. Type CHAOS to turn it off."
            }
            "CHAOS" -> {
                val on = !isChaos(store)
                setChaos(on, store)
                if (on) "CHAOS MODE ACTIVATED. Enemies and gold are unpredictable." else "Chaos mode disabled."
            }
            "JULIO" -> "... He was never really gone. JULIO has been spotted."
            "WITNESS" -> "It was always watching. " + minion("the-witness", "The Witness", "🦈", 12)
            "4" -> if (date.monthValue != 7 || date.dayOfMonth != 4) "This code only works on the Fourth of July."
                else "Happy Fourth of July. A patriot answers your call. " + minion("liberty-eagle", "Liberty Eagle", "🦅", 18)
            "BRAZIL" -> if (date.monthValue != 9 || date.dayOfMonth != 7) "This code only works on September 7th, Brazil Independence Day."
                else "🇧🇷 INDEPENDÊNCIA DO BRASIL! 7 de Setembro de 1822. Ordem e Progresso."
            "IAMLEO", "GIVEGOLD", "TROPHIES", "ABYSSAL", "INFERNAL" -> "That code belongs to the old console. It doesn't work here."
            "SECRETS", "CODES" -> "Some codes are famous. Some are personal. Some are obvious. Some only work on certain days."
            else -> null
        }
    }

    /** Chaos gold for one kill. */
    fun gold(g: Int, dice: Dice): Int {
        if (!chaos) return g
        return if (dice.chance(0.5)) maxOf(1, g / 100) else g * 20
    }

    /** Chaos strength for one enemy (not bosses). */
    fun shape(e: Enemy, dice: Dice) {
        if (!chaos || e.isBoss) return
        val r = dice.roll(0..2)
        val m = if (r == 0) 0.3 else if (r == 1) 1.0 else 3.0
        if (m == 1.0) return
        e.hp = maxOf(1, jsRound(e.hp * m))
        e.maxHp = e.hp
        val lo = maxOf(1, jsRound(e.atk.first * m)); val hi = maxOf(1, jsRound(e.atk.last * m))
        e.atk = lo..maxOf(lo, hi)
    }
}
