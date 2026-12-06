package com.dungeon.descent.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The Shadow Realm (ShadowRealm.swift): the secret mode that opens once you
 * clear the Shadow World. Endless waves, one shadow at a time, stronger every
 * 5 waves and a Shadow Sovereign every 10. Three potions, a little HP back
 * after each wave, and the ten best runs kept in "dd_shadow_leaderboard".
 */
object ShadowRealm {
    internal const val unlockKey = "dd_shadow_realm_unlocked"

    fun unlocked(store: GameStore) = store.getItem(unlockKey) == "true"

    /** Clearing the Shadow World opens it. True the first time. */
    fun unlock(after: String, store: GameStore): Boolean {
        if (after != ShadowWorld.name || unlocked(store)) return false
        store.setItem(unlockKey, "true")
        return true
    }

    data class State(
        var name: String,
        var cls: String,
        var wave: Int = 1,
        var kills: Int = 0,
        var hp: Int,
        var maxHp: Int,
        var atk: Int,
        var def: Int,
        var potions: Int = 3,
        var defending: Boolean = false,
        var enemy: Enemy? = null,
    )

    /** startShadowRealm: class HP plus 15 a level, 10 attack plus 2 a level, and your saved weapon and armor. */
    fun start(ch: PlayerCharacter, weapon: Item?, armor: Item?): State {
        val lvl = maxOf(1, ch.persistLevel ?: 1)
        val maxHp = GameData.classInfo(ch.cls).maxHp + (lvl - 1) * 15
        var atk = 10 + (lvl - 1) * 2
        if (weapon != null) atk += (weapon.weaponAttack.first + weapon.weaponAttack.last) / 2
        return State(name = ch.name, cls = ch.cls.ifEmpty { "Adventurer" }, hp = maxHp, maxHp = maxHp, atk = atk, def = armor?.armorDefense ?: 0)
    }

    /** getShadowEnemies: the next wave's shadow. */
    fun spawn(s: State, dice: Dice): String {
        val w = s.wave
        val e: Enemy
        if (w % 10 == 0) {
            val hp = 200 + w * 8
            e = Enemy(name = "Shadow Sovereign", icon = "👑", hp = hp, maxHp = hp, atk = (12 + w)..(20 + w), gold = 0..0)
            e.isBoss = true
            e.desc = "The ruler of this place. It knows you are here."
        } else {
            val t = (w - 1) / 5
            data class B(val name: String, val icon: String, val hp: Int, val atk: IntRange, val desc: String)
            val base = listOf(
                B("Shadow Wisp", "🌑", 30 + t * 12, (4 + t * 2)..(8 + t * 3), "A flicker of dark energy."),
                B("Void Stalker", "👤", 45 + t * 15, (5 + t * 2)..(10 + t * 3), "It moves without sound."),
                B("Shade Wraith", "👻", 60 + t * 18, (6 + t * 3)..(12 + t * 4), "Passes through walls. Not through you."),
                B("Dark Sentinel", "🗿", 80 + t * 20, (7 + t * 3)..(14 + t * 4), "Ancient. Patient. Violent."),
                B("Nightmare Hound", "🐺", 55 + t * 16, (8 + t * 3)..(15 + t * 4), "Runs on shadow and hunger."),
                B("Corruption Core", "💜", 100 + t * 25, (9 + t * 4)..(17 + t * 5), "A collapsed star of pure shadow."),
            )
            val b = base[dice.roll(0..base.size - 1)]
            e = Enemy(name = b.name, icon = b.icon, hp = b.hp, maxHp = b.hp, atk = b.atk, gold = 0..0)
            e.desc = b.desc
        }
        s.enemy = e
        s.defending = false
        return (if (e.isBoss) "👑 BOSS — " else "") + "${e.name} emerges from the shadow. Wave $w."
    }

    enum class Action { attack, heavy, defend }

    class Turn {
        val lines: MutableList<String> = mutableListOf()
        var killed = false
        var died = false
    }

    /** shadowAttack, then shadowEnemyAttack if it still stands. */
    fun act(s: State, action: Action, dice: Dice): Turn {
        val t = Turn()
        val e = s.enemy ?: return t
        if (e.isDead || s.hp <= 0) return t
        s.defending = false
        when (action) {
            Action.attack -> {
                val d = s.atk + dice.roll(0..5)
                e.hp = maxOf(0, e.hp - d)
                t.lines.add("⚔ You hit ${e.name} for $d damage.")
            }
            Action.heavy -> {
                val d = jsRound((s.atk + dice.roll(0..7)) * 1.6)
                if (dice.chance(0.25)) {
                    t.lines.add("💨 Heavy strike misses — the shadow steps aside.")
                } else {
                    e.hp = maxOf(0, e.hp - d)
                    t.lines.add("💥 Heavy strike! $d damage to ${e.name}.")
                }
            }
            Action.defend -> {
                s.defending = true
                val d = (s.atk + dice.roll(0..3)) / 2
                e.hp = maxOf(0, e.hp - d)
                t.lines.add("🛡 You brace yourself, striking back for $d damage.")
            }
        }
        if (e.isDead) {
            s.kills += 1
            val heal = maxOf(5, s.maxHp / 20)
            s.hp = minOf(s.maxHp, s.hp + heal)
            t.killed = true
            t.lines.add("💀 ${e.name} is consumed by its own shadow. Wave ${s.wave} cleared!")
            t.lines.add("✨ The silence heals you slightly. +$heal HP.")
            return t
        }
        val raw = dice.roll(e.atk)
        val dmg = maxOf(1, raw - s.def - (if (s.defending) s.atk * 3 / 10 else 0))
        s.hp = maxOf(0, s.hp - dmg)
        t.lines.add("${e.icon} ${e.name} hits you for $dmg damage." + (if (s.defending) " (Blocked some!)" else ""))
        t.died = s.hp <= 0
        return t
    }

    /** shadowUsePotion: 40% of your HP. It doesn't cost a turn. */
    fun drink(s: State): String? {
        if (s.potions <= 0) return null
        s.potions -= 1
        val heal = s.maxHp * 40 / 100
        s.hp = minOf(s.maxHp, s.hp + heal)
        return "🧪 You drink a potion. +$heal HP. ${s.potions} remaining."
    }

    @Serializable
    data class Record(val name: String, val cls: String, val wave: Int, val kills: Int, val date: String)

    private val records = ListSerializer(Record.serializer())

    fun board(store: GameStore): List<Record> =
        store.getItem("dd_shadow_leaderboard")?.let { runCatching { GameJson.decodeFromString(records, it) }.getOrNull() } ?: emptyList()

    /** shadowDie: onto the board, best wave first, ten kept. */
    fun record(s: State, store: GameStore, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<Record> {
        val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).format(Instant.ofEpochMilli(now).atZone(zone))
        val b = (board(store) + Record(s.name, s.cls, s.wave, s.kills, date))
            .sortedWith(compareByDescending<Record> { it.wave }.thenByDescending { it.kills }).take(10)
        store.setItem("dd_shadow_leaderboard", GameJson.encodeToString(records, b))
        return b
    }
}
