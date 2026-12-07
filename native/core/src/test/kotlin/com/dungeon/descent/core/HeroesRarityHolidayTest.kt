package com.dungeon.descent.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Ports NewHeroesTests (the fight bot test is in CreationBotTest). */
class NewHeroesTest {
    private fun run(cls: String, race: String = "Human", diff: Difficulty = Difficulty.WANDERER): Run {
        val r = Run(PlayerCharacter.create("H", cls, race, "Thief", "Crypt of Malachar", diff))
        Races.start(r, true, Wallet(MemoryStore()))
        return r
    }

    @Test fun theNewClassesHaveStatsAndTwentyFiveWorkingSkills() {
        for ((cls, hp) in listOf("PlagueDoctor" to 95, "Artificer" to 100)) {
            assertEquals(hp, GameData.classInfo(cls).maxHp)
            val skills = Skills.all(cls)
            assertEquals(25, skills.size, cls)
            for (s in skills) assertNotNull(SkillTable.specs["$cls/${s.effect}"], "$cls ${s.name} has no rule")
        }
    }

    @Test fun racesChangeHealth() {
        val human = run("Artificer", "Human").maxHp
        assertTrue(run("Artificer", "Aarakocra").maxHp < human)
        assertTrue(run("Artificer", "Goliath").maxHp > human)
    }

    @Test fun impossible() {
        val r = run("Warrior", diff = Difficulty.IMPOSSIBLE)
        assertEquals(1, r.lives)
        assertEquals(2.2, Difficulty.IMPOSSIBLE.enemyDamageMultiplier)
        assertTrue(Difficulty.IMPOSSIBLE.enemyDamageMultiplier > Difficulty.NIGHTMARE.enemyDamageMultiplier)
        assertEquals(0.60, Combat.maxHitShare(r))
        assertEquals(0.55, Combat.maxHitShare(run("Warrior", diff = Difficulty.NIGHTMARE)))
        assertEquals(0.35, Combat.maxHitShare(Difficulty.WANDERER))
        assertEquals(0.50, Combat.maxHitShare(Difficulty.FORSAKEN))
        val order = listOf(Difficulty.WANDERER, Difficulty.IRONBLOOD, Difficulty.CONDEMNED, Difficulty.FORSAKEN,
            Difficulty.NIGHTMARE, Difficulty.INSANE, Difficulty.IMPOSSIBLE).map { Combat.maxHitShare(it) }
        assertEquals(order.sorted(), order)
        assertEquals(20, Races.potionHeal(r, 40))
        val foe = Combat.nextEnemy(r, SeededDice(4u))
        Combat.begin(r, foe)
        assertEquals(jsRound(foe.maxHp * 2.2), r.enemy?.maxHp)
        r.inventory.add(SkyRuins.seed)
        r.hp = 0
        assertFalse(SkyRuins.seedSaves(r, mutableListOf()))
    }

    @Test fun impossibleRules() {
        val r = run("Warrior", diff = Difficulty.IMPOSSIBLE)
        r.inventory.add(Item(name = "Phoenix Feather", icon = "🪶", type = "phoenix-feather", desc = ""))
        r.secondWind = true
        r.deathsBargain = true
        r.resurrection = true
        r.inCombat = true
        r.hp = 0
        assertEquals(Progression.DeathOutcome.RunOver, Progression.handleDeath(r))
        assertEquals(0, r.lives)
        val w = run("Warrior")
        w.inventory.add(Item(name = "Phoenix Feather", icon = "🪶", type = "phoenix-feather", desc = ""))
        w.inCombat = true
        w.hp = 0
        assertNotEquals(Progression.DeathOutcome.RunOver, Progression.handleDeath(w))
        val p = run("Warrior", diff = Difficulty.IMPOSSIBLE)
        p.inventory = mutableListOf(Item(name = "Health Potion", icon = "🧪", type = "potion", desc = "Restores 40 HP.", heal = 40))
        p.hp = 10
        p.inCombat = true
        val refused = Inventory.use(p, 0)
        assertFalse(refused.used)
        assertEquals(Impossible.potionMessage, refused.message)
        p.inCombat = false
        assertTrue(Inventory.use(p, 0).used)
        assertTrue(p.hp > 10)
        assertTrue(Impossible.noMerchant(p, 5))
        assertFalse(Impossible.noMerchant(p, 7))
        assertFalse(Impossible.noMerchant(run("Warrior", diff = Difficulty.NIGHTMARE), 5))
    }
}

/** Ports RarityTests. */
class RarityTest {
    private fun newRun(cls: String = "Warrior") =
        Run(PlayerCharacter.create("R", cls, "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
    private val axe = Item(id = "axe", name = "Battle Axe", icon = "🪓", type = "weapon", desc = "Heavy.", atkBase = listOf(10, 20), level = 1, isEquippable = true)
    private val mail = Item(id = "mail", name = "Chain Mail", icon = "⛓️", type = "armor", desc = "+5.", defBase = 10, level = 1, isEquippable = true)
    private val dummy get() = Enemy(name = "D", icon = "", hp = 500, maxHp = 500, atk = 1..1, gold = 1..1)

    private fun tier(id: String) = Rarity.tiers.first { it.id == id }
    private fun withEffect(item: Item, effect: String) = item.copy(extra = item.extra + ("rarityEffect" to JsonPrimitive(effect)))

    @Test fun dropOddsMatchTheWebTable() {
        val dice = SeededDice(99u)
        val counts = mutableMapOf<String, Int>()
        repeat(100_000) { val id = Rarity.roll(dice).id; counts[id] = (counts[id] ?: 0) + 1 }
        assertEquals(0.60, counts["common"]!! / 100_000.0, 0.01)
        assertEquals(0.25, counts["uncommon"]!! / 100_000.0, 0.01)
        assertEquals(0.10, counts["rare"]!! / 100_000.0, 0.01)
        assertEquals(0.04, counts["epic"]!! / 100_000.0, 0.005)
    }

    @Test fun rarityBoostsStatsAndAddsAnEffect() {
        val dice = SeededDice(1u)
        val epic = Rarity.apply(tier("epic"), axe, dice)
        assertEquals(listOf(15, 30), epic.atkBase)
        assertTrue(epic.name.startsWith("Epic "))
        assertNotNull(epic.rarityEffect)
        val leg = Rarity.apply(tier("legendary"), mail, dice)
        assertEquals(18, leg.defBase)
        assertTrue(leg.rarityEffect in listOf("juggernaut", "unbreakable"))
        assertEquals(axe, Rarity.apply(tier("common"), axe, dice))
    }

    @Test fun apocalypseCannotLoopFreeSkills() {
        fun run(cls: String) = newRun(cls).also { it.equippedWeapon = withEffect(axe, "apocalypse") }
        val d = LoadedDice()
        val s = run("Sorcerer")
        s.unlockedSkills = listOf("arcane-armor")
        Combat.begin(s, dummy)
        assertTrue(Skills.use(s, "arcane-armor", d).acted)
        repeat(100) { assertFalse(Skills.use(s, "arcane-armor", d).acted) }
        assertEquals(40, s.fight.shield)
        val m = run("Monk")
        m.unlockedSkills = listOf("enlightenment")
        Combat.begin(m, dummy)
        val maxSp = m.maxSp
        assertTrue(Skills.use(m, "enlightenment", d).acted)
        repeat(50) { assertFalse(Skills.use(m, "enlightenment", d).acted) }
        assertEquals(maxSp + 10, m.maxSp)
        Combat.begin(m, dummy)
        assertTrue(Skills.use(m, "enlightenment", d).acted)
        assertEquals(maxSp + 20, m.maxSp)
    }

    @Test fun weaponEffects() {
        val r = newRun()
        r.equippedWeapon = withEffect(axe, "apocalypse")
        Combat.begin(r, dummy)
        assertEquals(40, Combat.takeTurn(r, PlayerAction.attack, LoadedDice(listOf(10, 1))).playerDamage)
        assertEquals(0, Skills.cost(Skills.skill("shield-bash", "Warrior")!!, r))
        val w = newRun()
        w.equippedWeapon = withEffect(axe, "weighted")
        Combat.begin(w, dummy)
        assertFalse(Combat.takeTurn(w, PlayerAction.heavy, LoadedDice(listOf(10, 1), listOf(true))).missed)
    }

    @Test fun armorEffectsAndOncePerFloorSave() {
        val r = newRun()
        r.equippedArmor = withEffect(mail, "unbreakable")
        Combat.begin(r, Enemy(name = "Ogre", icon = "", hp = 500, maxHp = 500, atk = 200..200, gold = 1..1))
        Combat.takeTurn(r, PlayerAction.attack, LoadedDice(listOf(10, 200)))
        assertEquals(120 - 30, r.hp)
        val s = newRun()
        s.equippedArmor = withEffect(mail, "sanctuary")
        s.hp = 0
        assertEquals(Progression.DeathOutcome.GearSaved, Progression.handleDeath(s))
        assertEquals(1, s.hp)
        s.hp = 0
        assertEquals(Progression.DeathOutcome.Revived(2), Progression.handleDeath(s))
    }
}

/** Ports HolidayFoeTests. */
class HolidayFoeTest {
    private fun fight(flags: Map<String, JsonElement>, name: String = "Foe"): Run {
        val r = Run(PlayerCharacter.create("H", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        val e = Enemy(name = name, icon = "x", hp = 50, maxHp = 50, atk = 10..10, gold = 1..1)
        e.mechanics = flags
        Combat.begin(r, e)
        r.gold = 25
        return r
    }

    @Test fun leprechaunStealsGoldNotHp() {
        val r = fight(mapOf("stealsGold" to JsonPrimitive(true)), "The Leprechaun")
        val hp = r.hp
        assertEquals(0, Combat.enemyTurn(r, LoadedDice(), Combat.Options(), mutableListOf()))
        assertEquals(hp, r.hp)
        assertEquals(15, r.gold)
        assertEquals(10, r.fight.stolenGold)
    }

    @Test fun footballKick() {
        val r = fight(mapOf("footballKick" to JsonPrimitive(true)), "O Craque")
        val hp = r.hp
        Combat.enemyTurn(r, LoadedDice(listOf(4)), Combat.Options(), mutableListOf())
        assertEquals(hp - 14, r.hp)
    }

    @Test fun cupidDropsLovePotion() {
        val r = fight(mapOf("dropsLovePotion" to JsonPrimitive(true)), "The Cupid")
        HolidayFoes.onKill(r, r.enemy!!, mutableListOf())
        assertEquals("Love Potion", r.inventory.last().name)
    }
}
