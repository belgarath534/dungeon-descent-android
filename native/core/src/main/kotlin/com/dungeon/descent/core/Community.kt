package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * The Community Enemy Creator (CommunityEnemies.swift): players build an enemy,
 * it joins the shared "community_enemies" pool, and 12% of ordinary rooms
 * bring one out, announced with its creator's name.
 */
object CommunityEnemies {
    enum class Kind(val id: String, val label: String, val hp: IntRange, val atk: IntRange, val def: IntRange, val icon: String) {
        COMMON("common", "Common Enemy — floors 1-5, low stats", 20..60, 3..8, 0..2, "👤"),
        UNCOMMON("uncommon", "Uncommon Enemy — floors 3-7, medium stats", 50..110, 7..15, 1..4, "⚠️"),
        RARE("rare", "Rare Enemy — floors 6-9, high stats", 90..180, 13..24, 3..7, "💀"),
        ELITE("elite", "Elite Enemy — floor 10 guardian, boss-tier stats", 160..300, 20..38, 5..12, "👁️"),
        BOSS("boss", "Boss — can replace the dungeon boss", 280..600, 30..55, 8..18, "💀");

        companion object { fun of(id: String) = entries.firstOrNull { it.id == id } }
    }

    @Serializable
    data class Entry(
        var id: String = "",
        var name: String,
        var desc: String,
        var type: String,
        /** A dungeon's name, or "all". */
        var dungeon: String,
        var music: String? = null,
        var creator: String,
        var icon: String,
        var hp: Int,
        var atk: Int,
        var def: Int,
        var kills: Int = 0,
        /** 12.2: who made it (an account or device ID), so its maker can edit it. */
        var owner: String? = null,
        /** 12.4.1: regeneration, a choice not a number (0 none, 1 slow, 2 fast). */
        var regen: Int = 0,
    ) {
        fun ownedBy(o: String?) = copy(owner = o)
        fun withRegen(r: Int) = copy(regen = maxOf(0, minOf(2, r)))
    }

    data class Stats(val hp: Int, val atk: Int, val def: Int)

    /** ecRollStats. */
    fun roll(kind: Kind, dice: Dice) = Stats(dice.roll(kind.hp), dice.roll(kind.atk), dice.roll(kind.def))

    /**
     * 12.2: what its maker changes. Stats are never typed in: a new type rolls
     * fresh stats in that type's range, and Re-roll rolls again in the current one.
     * Returns the entry and the problem, if any.
     */
    fun edit(e: Entry, name: String, desc: String, kind: Kind, reroll: Boolean, dice: Dice): Pair<Entry, String?> {
        val n = name.trim(); val d = desc.trim()
        problem(n, d, e.creator)?.let { return e to it }
        var out = e.copy(name = n, desc = d)
        if (kind.id != e.type || reroll) {
            val s = roll(kind, dice)
            out = out.copy(type = kind.id, icon = kind.icon, hp = s.hp, atk = s.atk, def = s.def)
        }
        return out to null
    }

    /** Regeneration choices: the share of its max HP it heals each turn. */
    val regenChoices: List<Pair<String, Double>> = listOf(
        "None" to 0.0, "Slow: heals 2% of its health a turn" to 0.02, "Fast: heals 4% of its health a turn" to 0.04,
    )

    internal fun regenShare(level: Int) = regenChoices.getOrNull(level)?.second ?: 0.0

    /** At the start of its turn a regenerating community enemy heals. Returns the line for the log. */
    internal fun regenerate(run: Run): String? {
        val e = run.enemy ?: return null
        val share = e.number("regen") ?: return null
        if (e.isDead || share <= 0 || e.hp >= e.maxHp) return null
        val heal = minOf(e.maxHp - e.hp, maxOf(1, jsRound(e.maxHp * share)))
        e.hp += heal
        return "🩸 ${e.name} regenerates $heal HP."
    }

    /** The dungeons a creator can pick (the Shadow World is left out, as on the web). */
    val dungeons: List<String> get() = listOf("all") + GameData.dungeons.filter { it != "The Shadow World" }

    private val badWords = setOf("fuck", "shit", "ass", "bitch", "cunt", "dick", "cock", "pussy", "nigger", "nigga", "faggot",
        "fag", "retard", "whore", "slut", "bastard", "damn", "hell", "piss", "crap", "asshole", "motherfucker", "bullshit")

    /** ecContainsBadWord, by whole word ("Hellhound" and "Assassin" are fine). */
    fun hasBadWord(text: String): Boolean =
        text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).any { it in badWords }

    /** ecSubmit's checks: the problem, or null. */
    fun problem(name: String, desc: String, creator: String): String? {
        val n = name.trim(); val d = desc.trim(); val c = creator.trim()
        if (n.isEmpty()) return "Please give your enemy a name."
        if (d.isEmpty()) return "Please add a description."
        if (c.isEmpty()) return "Please enter your creator name."
        if (n.codePointCount(0, n.length) < 2) return "Enemy name is too short."
        if (c.codePointCount(0, c.length) < 2) return "Creator name is too short."
        if (hasBadWord(n) || hasBadWord(d) || hasBadWord(c)) return "Your submission contains inappropriate content. Please revise and try again."
        return null
    }

    /** The pool the dungeon draws from: loaded by the app, blocked creators and hidden enemies left out. */
    @Volatile var pool: List<Entry> = emptyList()

    /** getCommunityEnemy: 12% of ordinary rooms. */
    internal fun spawn(run: Run, dice: Dice): Enemy? {
        val eligible = pool.filter { it.dungeon == "all" || it.dungeon == run.dungeon }
        if (eligible.isEmpty() || !dice.chance(0.12)) return null
        return fight(eligible[dice.roll(0..eligible.size - 1)])
    }

    /** communityEnemyToFightData. */
    fun fight(ce: Entry): Enemy {
        val hp = maxOf(1, ce.hp)
        val lo = maxOf(1, (ce.atk * 0.8).toInt()); val hi = (ce.atk * 1.2).toInt()
        val e = Enemy(name = ce.name, icon = ce.icon.ifEmpty { "👤" }, hp = hp, maxHp = hp, atk = lo..maxOf(lo, hi), gold = (hp / 4)..(hp / 4))
        e.desc = ce.desc
        e.setMechanic("communityId", JsonPrimitive(ce.id))
        e.setMechanic("creator", JsonPrimitive(ce.creator))
        if (!ce.music.isNullOrEmpty()) e.setMechanic("music", JsonPrimitive(ce.music))
        if (regenShare(ce.regen) > 0) e.setMechanic("regen", JsonPrimitive(regenShare(ce.regen)))
        return e
    }

    fun id(e: Enemy): String? = e.mechanics["communityId"].asString()?.takeIf { it.isNotEmpty() }

    /** "A creature stirs — X, unleashed by Y." */
    fun announcement(e: Enemy): String? {
        if (e.mechanics["communityId"] == null) return null
        val c = e.mechanics["creator"].asString() ?: return null
        return "A creature stirs — ${e.name}, unleashed by $c."
    }

    fun music(e: Enemy): String? = e.mechanics["music"].asString()
}

/**
 * 12.1 COMMUNITY DUNGEONS (CommunityDungeons.swift): a player builds a dungeon
 * on top of one of the game's own, names it, picks up to four community
 * enemies that roam it, one of them (or none) as the floor 10 boss, one
 * special rule and its music. Others play it like a Challenge.
 */
object CommunityDungeons {
    @Serializable
    data class Dungeon(
        val id: String, var name: String, var desc: String, var creator: String,
        /** The game dungeon it's built on. */
        var base: String,
        /** Community enemy ids that roam it (up to [MAX_ENEMIES]). */
        var enemies: List<String>,
        /** A community enemy id for the floor 10 boss; null keeps the base boss. */
        var boss: String? = null,
        /** A run modifier id, always on in this dungeon. */
        var rule: String? = null,
        var music: String? = null,
        var likes: Int = 0, var plays: Int = 0, var clears: Int = 0,
        var createdAt: Double = 0.0, var approved: Boolean = true,
    ) {
        private fun plural(n: Int, w: String) = "$n $w${if (n == 1) "" else "s"}"
        val summary get() = "$name, by $creator. Built on $base. ${plural(plays, "play")}, ${plural(clears, "clear")}, ${plural(likes, "like")}."
    }

    const val MAX_ENEMIES = 4
    const val NAME_LIMIT = 30
    const val DESC_LIMIT = 160
    /** How often a fight is one of its community enemies. */
    const val ENEMY_SHARE = 0.45

    /** Name, description and creator checks, plus the base dungeon and the enemy count. */
    fun problem(d: Dungeon, known: List<String>): String? {
        CommunityEnemies.problem(d.name, d.desc, d.creator)?.let { return it }
        if (d.name.codePointCount(0, d.name.length) > NAME_LIMIT) return "The name can be up to $NAME_LIMIT letters."
        if (d.desc.codePointCount(0, d.desc.length) > DESC_LIMIT) return "The description can be up to $DESC_LIMIT letters."
        if (d.base !in GameData.dungeons) return "Choose a dungeon to build on."
        if (d.enemies.size > MAX_ENEMIES) return "Choose up to $MAX_ENEMIES enemies."
        if (d.enemies.isEmpty()) return "Choose at least one enemy to roam your dungeon."
        d.boss?.let { if (it !in known) return "Choose the boss from the enemies list." }
        d.rule?.let { if (RunModifiers.modifier(it) == null) return "Choose a rule from the list." }
        return null
    }

    /** The run starts in the base dungeon with the rule on. */
    fun start(run: Run, d: Dungeon) {
        run.communityDungeon = d
        run.dungeon = d.base
    }

    internal fun roster(d: Dungeon) = d.enemies.mapNotNull { id -> CommunityEnemies.pool.firstOrNull { it.id == id } }

    /** A normal enemy of the base dungeon wearing a community enemy's look, in [ENEMY_SHARE] of fights. */
    internal fun dress(e: Enemy, run: Run, dice: Dice) {
        val d = run.communityDungeon ?: return
        val list = roster(d)
        if (list.isEmpty() || !dice.chance(ENEMY_SHARE)) return
        wear(e, list[dice.roll(0..list.size - 1)])
    }

    /** The base dungeon's boss as the chosen community enemy. */
    internal fun dressBoss(b: Enemy, run: Run) {
        val id = run.communityDungeon?.boss ?: return
        val ce = CommunityEnemies.pool.firstOrNull { it.id == id } ?: return
        wear(b, ce)
    }

    internal fun wear(e: Enemy, ce: CommunityEnemies.Entry) {
        e.name = ce.name
        e.icon = ce.icon.ifEmpty { "👤" }
        e.desc = ce.desc
        e.setMechanic("communityId", JsonPrimitive(ce.id))
        e.setMechanic("creator", JsonPrimitive(ce.creator))
    }

    /** Its floors' music, when the creator chose one. */
    fun music(run: Run): String? = run.communityDungeon?.music
}
