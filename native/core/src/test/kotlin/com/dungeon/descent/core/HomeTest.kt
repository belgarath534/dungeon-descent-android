package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports HomeTests, SkillOrbTests and DeathPenaltyTests. */
class HomeTest {
    private fun newRun() = Run(PlayerCharacter.create("Ivy", "Warrior", "Human", "Blacksmith", "Crypt of Malachar", Difficulty.WANDERER))
    private fun trap() = Item(name = "Soul Trap", icon = "🪤", type = "soul-trap", desc = "")

    @Test fun buyHomeBedAndSafe() {
        val store = MemoryStore(mapOf("dd_global_gold" to "600"))
        val w = Wallet(store)
        assertTrue(Home.buyHome(store, w))
        assertTrue(Home.owned(store))
        assertEquals(100, w.gold)
        assertTrue(Home.buyBed(store, w))
        assertFalse(Home.buyBed(store, w))
        assertTrue(Home.deposit(20, store, w))
        assertEquals(20, Home.safe(store))
        assertFalse(Home.withdraw(21, store, w))
        assertTrue(Home.withdraw(5, store, w))
        assertEquals(10, w.gold)
    }

    @Test fun sleepNeedsFiveRoomsAndDreamBuffsNextRun() {
        val store = MemoryStore()
        val r = newRun()
        val dice = SeededDice(3u)
        r.hp = 1
        r.totalRooms = 4
        assertNull(Home.sleep(r, store, dice))
        r.totalRooms = 5
        assertNotNull(Home.sleep(r, store, dice))
        assertEquals(r.maxHp, r.hp)
        assertEquals(5, Home.roomsBeforeSleep(r, store))
        val next = newRun()
        val atk = next.atkBonus
        assertNotNull(Home.applyDream("warriors-dream", next))
        assertEquals(atk + 3, next.atkBonus)
        assertNull(Home.applyDream("void-lore", next))
    }

    @Test fun skillUpgradeCostsAndCooldown() {
        val store = MemoryStore(mapOf("dd_global_gold" to "5000"))
        val w = Wallet(store)
        assertEquals("Shield Bash upgraded to level 2.", Home.upgradeSkill("Warrior", "Shield Bash", store, w, now = 0.0))
        assertEquals(4920, w.gold)
        assertEquals(2, Home.skillLevels(store)["Warrior_Shield_Bash"])
        repeat(4) { Home.upgradeSkill("Warrior", "Cleave", store, w, now = 0.0) }
        assertEquals(180, Home.skillCooldownLeft(store, now = 0.0))
        assertEquals("On cooldown.", Home.upgradeSkill("Warrior", "Cleave", store, w, now = 10.0))
        assertEquals("Cleave is maxed.", Home.upgradeSkill("Warrior", "Cleave", store, w, now = 200.0))
        // Whole numbers are saved the way Swift saves them.
        assertTrue(store.getItem("dd_home")!!.contains("\"Warrior_Shield_Bash\":2"))
    }

    @Test fun soulTrapCapturesAndMinionFights() {
        val store = MemoryStore()
        val r = newRun()
        val e = Enemy.spawn(Bestiary.crypt.t1[0], floor = 1, playerLevel = 1)
        Combat.begin(r, e.copy())
        assertEquals(Home.CaptureResult.NoTrap, Home.capture(r, store))
        r.inventory = mutableListOf(trap())
        val m = assertIs<Home.CaptureResult.Captured>(Home.capture(r, store)).minion
        assertEquals(maxOf(1, (e.atk.last * 0.60).toInt()), m.atk)
        assertTrue(r.inventory.isEmpty())
        assertNull(r.enemy)
        assertEquals(1, r.kills)
        r.inventory = mutableListOf(trap())
        Combat.begin(r, e.copy())
        assertEquals(Home.CaptureResult.Duplicate, Home.capture(r, store))
        assertEquals(1, r.inventory.size)
        Combat.begin(r, e.copy(isElite = true, name = "Elite Shade"))
        assertEquals("elite", assertIs<Home.CaptureResult.Captured>(Home.capture(r, store)).minion.tier)
        Home.setActive(m.id, store)
        assertEquals(m.name, Home.activeMinion(store)?.name)
        Home.release(m.id, store)
        assertNull(Home.activeMinion(store))

        // The minion adds its hit to every round.
        val big = Enemy.spawn(Bestiary.crypt.t1[0], floor = 1, playerLevel = 1)
        big.hp = 10_000; big.maxHp = 10_000
        Combat.begin(r, big)
        r.minion = Minion("x", "Rat", "🐀", 50, "common", 0.0)
        val t = Combat.takeTurn(r, PlayerAction.defend, SeededDice(5u))
        assertTrue(t.log.any { it.startsWith("👾 Rat attacks for ") })
        assertTrue(r.enemy!!.hp <= 10_000 - 50)
    }

    @Test fun bossCannotBeCaptured() {
        val r = newRun()
        Combat.begin(r, Enemy.spawnBoss(Bestiary.crypt.bosses[0], playerLevel = 1, playerMaxAtk = 16))
        r.inventory = mutableListOf(trap())
        assertEquals(Home.CaptureResult.Boss, Home.capture(r, MemoryStore()))
    }

    @Test fun fallenCharacterLeavesOrbsForSameClass() {
        val store = MemoryStore(mapOf("dd_global_gold" to "1000"))
        val w = Wallet(store)
        repeat(2) { Home.upgradeSkill("Warrior", "Shield Bash", store, w, now = 0.0) }
        assertEquals(1, Home.makeSkillOrbs("Brom", store))
        assertTrue(Home.skillLevels(store).isEmpty())
        val orb = Home.skillOrbs(store).first()
        assertEquals("Shield Bash", orb.skillName)
        assertEquals("Warrior", orb.className)
        assertEquals(3, orb.level)
        assertFalse(Home.useSkillOrb(0, "Mage", store).first)
        assertTrue(Home.useSkillOrb(0, "Warrior", store).first)
        assertEquals(3, Home.skillLevels(store)["Warrior_Shield_Bash"])
        assertTrue(Home.skillOrbs(store).isEmpty())
        assertEquals(1, Home.makeSkillOrbs("Brom", store))
    }

    @Test fun losingARunCostsHalfTheCarriedGoldNotTheSafe() {
        val store = MemoryStore()
        val wallet = Wallet(store)
        wallet.addGold(1000)
        assertTrue(Home.deposit(400, store, wallet))
        val r = newRun()
        r.gold = wallet.gold
        assertEquals(300, DeathPenalty.apply(r, wallet))
        assertEquals(300, wallet.gold)
        assertEquals(400, Home.safe(store))
        assertTrue(DeathPenalty.line(300, 400).contains("400 gold in your Home safe"))
    }
}
