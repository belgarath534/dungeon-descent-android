package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The last Swift tests found by the parity audit, from several classes. */
class StragglersTest {
    private fun hero(dungeon: String = "Crypt of Malachar", prof: String = "Blacksmith", diff: Difficulty = Difficulty.WANDERER) =
        Run(PlayerCharacter.create("Ivy", "Warrior", "Human", prof, dungeon, diff))

    /** CoinShopTests.testEmberWardSoulSurgeAndAncientKnowledge */
    @Test fun emberWardSoulSurgeAndAncientKnowledge() {
        val plain = hero()
        val warded = hero()
        warded.coinUpgrades = setOf("cu-ember-ward")
        val e = Enemy(name = "Rat", icon = "🐀", hp = 500, maxHp = 500, atk = 20..20, gold = 1..2)
        Combat.begin(plain, e.copy())
        Combat.begin(warded, e.copy())
        val a = Combat.takeTurn(plain, PlayerAction.defend, LoadedDice())
        val b = Combat.takeTurn(warded, PlayerAction.defend, LoadedDice())
        assertEquals((a.enemyDamage ?: 0) - 2, b.enemyDamage)

        val s = hero()
        val skill = Skills.all(s.cls).first { it.spCost > 1 }
        val before = Skills.cost(skill, s)
        s.coinUpgrades = setOf("cu-soul-surge")
        assertEquals(before - 1, Skills.cost(skill, s))

        val x = hero()
        x.coinUpgrades = setOf("cu-xp-boost")
        Progression.gainXP(x, 20)
        assertEquals(23, x.xp)
    }

    /** CoinShopTests.testTheNewCoinUpgrades */
    @Test fun theNewCoinUpgrades() {
        val r = hero(prof = "Thief")
        val base = hero(prof = "Thief")
        CoinShop.apply(setOf("cu-war-banner", "cu-stoneheart", "cu-mana-well", "cu-field-medic", "cu-deep-pockets", "cu-swift-feet"),
            r, SeededDice(1u), Wallet(MemoryStore()))
        assertEquals(base.atkBonus + 2, r.atkBonus)
        assertEquals(base.maxHp + 25, r.maxHp)
        assertEquals(base.maxSp + 15, r.maxSp)
        assertEquals(base.potionMult * 1.15, r.potionMult, 0.001)
        assertEquals(base.luckBonus + 0.10, r.luckBonus, 0.001)
        assertTrue(CoinShop.isEndless(CoinShop.upgrades.first { it.id == "cu-endless-edge" }))
    }

    /** InventoryTests.testGlobalInventoryKeepsGearAndKeepTypes */
    @Test fun globalInventoryKeepsGearAndKeepTypes() {
        fun item(name: String) = (ItemTables.cryptShop + ItemTables.cryptLoot).first { it.name == name }
        val g = GlobalInventory(MemoryStore())
        val r = hero(prof = "Thief")
        r.inventory = mutableListOf(item("Health Potion"), item("Rune of Strength"), item("Battle Axe"), item("Battle Axe"))
        r.equippedArmor = item("Chain Mail")
        g.keep(r)
        assertEquals(listOf("Rune of Strength", "Battle Axe"), g.items.map { it.name })
        val next = hero(prof = "Thief")
        g.loadInto(next)
        assertEquals("Chain Mail", next.equippedArmor?.name)
        assertEquals(2, next.inventory.size)
    }

    /** EndlessTests.testFloorTwentyEndlessSpawnsOne */
    @Test fun floorTwentyEndlessSpawnsOne() {
        val r = hero(prof = "Thief", diff = Difficulty.ENDLESS)
        r.floor = 19
        assertNull(EndlessExclusive.encounter(r, LoadedDice(listOf(0), listOf(true))))
        r.floor = 20
        val e = EndlessExclusive.encounter(r, LoadedDice(listOf(0), listOf(true)))
        assertEquals("The Hydra", e?.name)
        assertEquals(Math.round(95 * 2.14).toInt(), e?.hp)
        assertEquals(28..36, e?.gold)
    }

    /** AchievementTests.testStuckAchievementsNowCount */
    @Test fun stuckAchievementsNowCount() {
        val store = MemoryStore()
        val book = AchievementBook(store, Wallet(store))
        val r = hero("The Infernal Descent", "Thief")
        r.unlockedSkills = listOf("a", "b", "c", "d", "e")
        book.record(GameEvent.RunWon(r, true, 9999.0))
        assertTrue("ach-infernal-trial" in book.unlockedIDs)
        assertTrue("ach-skills" in book.unlockedIDs)
    }

    /** GamblerTests.testOnlyThisFloorsGoldIsAtStake */
    @Test fun onlyThisFloorsGoldIsAtStake() {
        val r = hero(prof = "Thief")
        r.gold = 1_000_000
        r.floorStats = FloorStats(goldStart = 1_000_000)
        assertEquals(0, Gambler.stake(r))
        r.gold += 300
        assertEquals(300, Gambler.stake(r))
        assertEquals(300, Gambler.change(300, true))
        assertEquals(-150, Gambler.change(300, false))
        r.gold += 100_000
        assertEquals(Gambler.MAX_STAKE, Gambler.stake(r))
    }

    /** EventTests.testBonusesApplyInRuns */
    @Test fun bonusesApplyInRuns() {
        val r = hero(prof = "Thief")
        r.event = "xpweekend"
        val xp = r.xp
        Progression.gainXP(r, 10)
        assertEquals(20, r.xp - xp)
        r.event = "halloween"
        val dice = SeededDice(3u)
        var seasonal = 0
        repeat(200) { if (Combat.nextEnemy(r, dice).mechanics["seasonal"] != null) seasonal++ }
        assertTrue(seasonal in 20..70, "$seasonal")
    }

    /** SkyRuinsTests.testEveryClassConquersTheSkyRuins */
    @Test fun everyClassConquersTheSkyRuins() {
        val problems = mutableListOf<String>()
        var conquered = 0
        for ((i, c) in GameData.classes.withIndex()) {
            val dice = SeededDice((100 + i).toULong())
            val r = Run(PlayerCharacter.create("Bot", c.id, listOf("Human", "Goliath", "Aarakocra")[i % 3], "Thief", SkyRuins.name, Difficulty.WANDERER))
            r.unlockedSkills = Skills.all(r.cls).map { it.effect }
            for (floor in 1..9) {
                r.floor = floor
                SkyRuins.newFloor(r)
                r.hp = r.maxHp; r.sp = r.maxSp
                Combat.begin(r, Combat.nextEnemy(r, dice))
                Bot.playOne(r, dice)?.let { problems.add("${c.id} floor $floor: $it") }
            }
            r.floor = 10
            r.maxHp = maxOf(r.maxHp, 400)
            r.hp = r.maxHp; r.sp = r.maxSp
            r.inventory.add(SkyRuins.rootTorch.copy())
            Combat.begin(r, Combat.nextBoss(r, dice))
            val achievements = mutableListOf<String>()
            for (turn in 0 until 400) {
                val e = r.enemy
                if (!r.inCombat || e == null) break
                if ((e.flag("skyWarned") || e.flag("skyPhase3")) && !e.flag("skyBurned")) {
                    val t = r.inventory.indexOfFirst { it.name == "Root Torch" }
                    if (t >= 0) Inventory.use(r, t, dice)
                }
                r.hp = r.maxHp
                r.sky?.poison = 0
                val res = Combat.takeTurn(r, if (turn % 3 == 0) PlayerAction.heavy else PlayerAction.attack, dice)
                achievements += res.achievements
                Bot.brokenState(r)?.let { problems.add("${c.id} vs Verdana: $it") }
                if (problems.isNotEmpty()) break
            }
            if ("skyVerdanaKills" in achievements) {
                conquered++
                assertTrue(r.inventory.any { it.name == "Seed of the Undying" }, "${c.id}: no seed")
            } else if (problems.size < 3) {
                problems.add("${c.id} didn't beat Verdana: enemy ${r.enemy?.name} ${r.enemy?.hp}/${r.enemy?.maxHp}")
            }
        }
        assertTrue(problems.isEmpty(), "The Sky Ruins broke the game:\n" + problems.joinToString("\n"))
        assertEquals(GameData.classes.size, conquered, "Every class should be able to beat Queen Verdana")
    }
}
