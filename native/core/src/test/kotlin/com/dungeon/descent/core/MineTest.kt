package com.dungeon.descent.core

import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports MineTests, MineGearTests, DeepMineTests and the Mine's parts of the gun, ruby and Mountainbreaker tests. */
class MineTest {
    private fun miner(cls: String = "Warrior", level: Int = 1): MineRun {
        val ch = PlayerCharacter.create("Digger", cls, "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        ch.persistLevel = level
        return Mine.start(ch)
    }

    private fun foe(name: String) = Mine.enemies.first { it.name == name }.copy()

    @Test fun startDigAndCarryLimit() {
        val m = miner(level = 6)
        assertEquals((GameData.classInfo("Warrior").maxHp * 1.2).toInt(), m.maxHp)
        val dice = SeededDice(1u)
        var found = 0
        var fights = 0
        repeat(300) {
            if (m.inCombat) { m.enemy = null; fights += 1; return@repeat }
            when (val d = Mine.dig(m, dice)) {
                is Mine.Dig.Found -> found += d.items.size
                Mine.Dig.HandsFull -> {
                    assertEquals(Mine.maxCarry, m.hand.size)
                    if (Mine.stash(m) == 0) m.hand = emptyList()
                }
                else -> {}
            }
            if (m.depth < 3 && m.digs > 20) Mine.descend(m)
        }
        assertTrue(found > 20)
        assertTrue(fights > 5)
        assertTrue(m.hand.size <= Mine.maxCarry)
        assertTrue(m.hasChest)
    }

    @Test fun milestoneBossAndSpecials() {
        val m = miner()
        m.depth = 9
        assertEquals("The Foreman's Ghost", Mine.descend(m)?.name)
        assertTrue(m.inCombat)
        // The Stone Golem shrugs off the first hit.
        m.enemy = foe("Stone Golem")
        val dice = SeededDice(2u)
        val t = Mine.act(m, Mine.Action.attack, dice)
        assertTrue(t.log.any { it.contains("shrugs off") })
        assertEquals(m.enemy?.maxHp, m.enemy?.hp)
        // The Vein Horror heals from its hits.
        m.enemy = foe("Vein Horror").also { it.hp = 10; it.atk = 20..20 }
        m.hp = 1000; m.maxHp = 1000
        Mine.act(m, Mine.Action.defend, dice)
        assertTrue(m.enemy!!.hp > 10)
        assertEquals(42, Mine.enemies.first { it.name == "Vein Horror" }.hp, "the table itself is untouched")
    }

    @Test fun defeatLosesHandKeepsChest() {
        val m = miner()
        m.depth = 3
        m.hasChest = true
        m.chest = listOf(Mine.healthPotion)
        m.hand = listOf(Mine.healthPotion)
        m.enemy = foe("Cave Troll").also { it.atk = 9999..9999 }
        val t = Mine.act(m, Mine.Action.defend, SeededDice(3u))
        assertTrue(t.playerDied)
        assertTrue(m.hand.isEmpty())
        assertEquals(1, Mine.surface(m, defeated = true).potions.size)
    }

    @Test fun surfaceHaulAndParts() {
        val m = miner()
        val t0 = Mine.tables[0].second
        m.hand = listOf(t0[0], t0[0], t0[1], t0[3])
        m.chest = listOf(Mine.tables[2].second[0])
        val h = Mine.surface(m, defeated = false)
        assertEquals(30, h.gold)
        assertEquals(1, h.coins)
        assertEquals(2, h.diamonds)
        assertEquals(1, h.parts["barrel"])
        val store = MemoryStore()
        Mine.storeParts(h, store)
        assertEquals("""{"barrel":1}""", store.getItem("dd_gun_parts"))
    }

    @Test fun fightToTheEnd() {
        val dice = SeededDice(9u)
        for (seed in 0 until 30) {
            val m = miner("Paladin", level = 5)
            m.enemy = Mine.enemies[seed % Mine.enemies.size].copy()
            var turns = 0
            while (m.inCombat && turns < 200) {
                val t = Mine.act(m, if (turns % 4 == 3) Mine.Action.heavy else Mine.Action.attack, dice)
                if (t.playerDied || t.enemyDied) break
                turns += 1
            }
            assertTrue(turns < 200)
        }
    }

    @Test fun aGunShotInTheMine() {
        val ch = PlayerCharacter.create("M", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        ch.persistLevel = 1
        val m = Mine.start(ch)
        m.enemy = Mine.enemies[0].copy()
        assertTrue(Mine.shoot(m, Guns.gun("sniper")!!, SeededDice(3u)).enemyDied)
    }

    @Test fun gearComesAlong() {
        val ch = PlayerCharacter.create("M", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        val r = Run(ch)
        r.equippedWeapon = Item(name = "Big Sword", icon = "⚔", type = "weapon", desc = "", atkBase = listOf(20, 30))
        r.equippedArmor = Item(name = "Mail", icon = "🛡", type = "armor", desc = "", defBase = 10)
        val plain = Mine.start(ch)
        val geared = Mine.start(ch, r)
        assertTrue(geared.maxHp >= plain.maxHp)
        assertEquals(r.totalDef, geared.def)
        assertEquals(maxOf(0, r.totalAtkBonus), geared.gearAtk)
        // An older saved trip (no gear fields) still loads.
        val obj = GameJson.encodeToJsonElement(MineRun.serializer(), plain) as JsonObject
        GameJson.decodeFromJsonElement(MineRun.serializer(), JsonObject(obj - "gearAtk" - "def"))
    }

    @Test fun theMineHasRubies() {
        val deep = Mine.tables.last().second
        assertTrue(deep.any { it.type == "mine-ruby" })
        val m = MineRun(name = "T", cls = "Warrior", level = 1, skills = emptyList(), hp = 100, maxHp = 100)
        m.chest = deep.filter { it.type == "mine-ruby" }
        assertEquals(4, Mine.surface(m, defeated = false).rubies)
    }

    private fun deepMiner() = miner(level = 50)

    @Test fun deeperBossesAndTheUnendingDark() {
        val m = deepMiner()
        m.depth = 74
        assertEquals("The Lantern Widow", Mine.descend(m)?.name)
        for ((d, name) in listOf(150 to "The Hollow Drill", 200 to "The Bone Seam", 300 to "The Pale Queen", 500 to "The First Stone")) {
            m.enemy = null; m.depth = d - 1
            assertEquals(name, Mine.descend(m)?.name)
        }
        m.enemy = null; m.depth = 599
        val dark = Mine.descend(m)
        assertEquals("The Unending Dark", dark?.name)
        m.enemy = null; m.depth = 699
        assertTrue((Mine.descend(m)?.hp ?: 0) > (dark?.hp ?: 0))
        m.enemy = null; m.depth = 649
        assertNull(Mine.descend(m))
        assertNotNull(Mine.milestones.first { it.milestone == 500 }.special?.contains("Resists 20%"))
    }

    @Test fun deepBossesDropMoreDiamonds() {
        val m = deepMiner()
        m.depth = 299
        m.enemy = Mine.descend(m)!!.also { it.hp = 1 }
        val t = Mine.act(m, Mine.Action.attack, LoadedDice(listOf(999, 999, 999), listOf(false, false, false)))
        assertTrue(t.enemyDied)
        assertTrue(t.loot.any { it.name == "Diamonds ×12" })
    }

    @Test fun deepBossDropsAShardAndItSurfaces() {
        val m = deepMiner()
        m.depth = 99
        m.enemy = Mine.descend(m)!!.also { it.hp = 1 }
        val t = Mine.act(m, Mine.Action.attack, LoadedDice(listOf(999, 999, 999), listOf(false, false, false)))
        assertTrue(t.loot.any { it.type == "mine-heartstone" })
        assertEquals(1, Mine.surface(m, defeated = false).heartstones)
    }
}
