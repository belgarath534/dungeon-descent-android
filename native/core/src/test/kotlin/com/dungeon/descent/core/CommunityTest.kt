package com.dungeon.descent.core

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun hero(dungeon: String = "Crypt of Malachar") =
    Run(PlayerCharacter.create("C", "Warrior", "Human", "Thief", dungeon, Difficulty.WANDERER))

private fun entry(id: String = "", name: String, desc: String = "", type: String = "common", dungeon: String = "all",
                  music: String? = null, creator: String = "Leo", icon: String = "👤", hp: Int, atk: Int, def: Int = 0) =
    CommunityEnemies.Entry(id = id, name = name, desc = desc, type = type, dungeon = dungeon, music = music,
        creator = creator, icon = icon, hp = hp, atk = atk, def = def)

/** Ports CommunityEnemyTests, CommunityRegenTests, EnemyEditTests, CommunityDungeonTests and CustomSpiritTests. */
class CommunityTest {
    @AfterTest fun clear() { CommunityEnemies.pool = emptyList(); CustomSpirits.loaded = emptyList() }

    @Test fun rollsChecksAndFight() {
        val s = CommunityEnemies.roll(CommunityEnemies.Kind.BOSS, LoadedDice(listOf(600, 55, 18)))
        assertEquals(600, s.hp)
        assertNull(CommunityEnemies.problem("Hellhound", "Bites.", "Leo"))
        assertNotNull(CommunityEnemies.problem("Damn Thing", "Bites.", "Leo"))
        assertEquals("Enemy name is too short.", CommunityEnemies.problem("X", "Bites.", "Leo"))
        val e = CommunityEnemies.fight(entry("abc", "The Watcher", "Watches.", "rare", music = "boss", icon = "💀", hp = 100, atk = 20, def = 3))
        assertEquals(16..24, e.atk)
        assertEquals(25..25, e.gold)
        assertEquals("abc", CommunityEnemies.id(e))
        assertEquals("A creature stirs — The Watcher, unleashed by Leo.", CommunityEnemies.announcement(e))
        assertEquals("boss", CommunityEnemies.music(e))
    }

    @Test fun spawnFollowsDungeon() {
        CommunityEnemies.pool = listOf(entry("1", "Frosty", dungeon = "Frosthold Abyss", creator = "A", hp = 30, atk = 5))
        assertNull(CommunityEnemies.spawn(hero(), LoadedDice(listOf(0), listOf(true))))
        val r2 = hero().also { it.dungeon = "Frosthold Abyss" }
        assertEquals("Frosty", CommunityEnemies.spawn(r2, LoadedDice(listOf(0), listOf(true)))?.name)
    }

    @Test fun regenerationStaysWithinItsChoice() {
        var ce = entry(name = "Troll", desc = "It heals.", type = "rare", creator = "Tester", icon = "💀", hp = 100, atk = 1).withRegen(2)
        val r = hero()
        r.enemy = CommunityEnemies.fight(ce).also { it.hp = 50 }
        assertNotNull(CommunityEnemies.regenerate(r))
        assertEquals(54, r.enemy?.hp, "fast: 4% of 100")
        ce = ce.copy(regen = 0)
        r.enemy = CommunityEnemies.fight(ce).also { it.hp = 50 }
        assertNull(CommunityEnemies.regenerate(r))
        assertNull(CommunityEnemies.fight(ce.copy(regen = 9)).mechanics["regen"], "only the three choices")
    }

    @Test fun editKeepsStatsInsideTheTypesRange() {
        val e = entry("x", "This Matter", "Old.", hp = 40, atk = 5, def = 1)
        val d = SeededDice(3u)
        val (renamed, problem) = CommunityEnemies.edit(e, "  Dark Matter ", "New.", CommunityEnemies.Kind.COMMON, false, d)
        assertNull(problem)
        assertEquals("Dark Matter", renamed.name)
        assertEquals(40, renamed.hp)
        val boss = CommunityEnemies.edit(e, "Dark Matter", "It hums.", CommunityEnemies.Kind.BOSS, false, d).first
        assertEquals("boss", boss.type)
        assertTrue(boss.hp in 280..600)
        assertTrue(boss.atk in 30..55)
        val again = CommunityEnemies.edit(e, "Dark Matter", "It hums.", CommunityEnemies.Kind.COMMON, true, d).first
        assertTrue(again.hp in 20..60)
        assertNotNull(CommunityEnemies.edit(e, "shit", "It hums.", CommunityEnemies.Kind.COMMON, false, d).second)
    }

    private val gob = entry("g1", "Bog Goblin", "Smells.", "beast", creator = "Ana", icon = "👺", hp = 5, atk = 1)
    private val king = entry("k1", "Mud King", "Sticky.", "beast", creator = "Ana", icon = "👑", hp = 5, atk = 1)
    private fun dungeon() = CommunityDungeons.Dungeon("cd_1", "The Bog", "Wet.", "Ana", "Crypt of Malachar",
        listOf("g1", "k1"), boss = "k1", rule = "burning", music = "spire")

    @Test fun dungeonChecks() {
        assertNull(CommunityDungeons.problem(dungeon(), listOf("g1", "k1")))
        assertNotNull(CommunityDungeons.problem(dungeon().copy(enemies = emptyList()), emptyList()))
        assertNotNull(CommunityDungeons.problem(dungeon().copy(base = "Nowhere"), listOf("g1", "k1")))
        assertNotNull(CommunityDungeons.problem(dungeon().copy(rule = "nope"), listOf("g1", "k1")))
        assertNotNull(CommunityDungeons.problem(dungeon().copy(name = "a".repeat(40)), listOf("g1", "k1")))
    }

    @Test fun dungeonDressesEnemiesAndBoss() {
        CommunityEnemies.pool = listOf(gob, king)
        val r = hero("Frosthold Abyss")
        CommunityDungeons.start(r, dungeon())
        assertEquals("Crypt of Malachar", r.dungeon)
        val dice = SeededDice(9u)
        var dressed = 0
        repeat(200) {
            val e = Enemy(name = "Skeleton", icon = "💀", hp = 30, maxHp = 30, atk = 3..6, gold = 1..2)
            CommunityDungeons.dress(e, r, dice)
            if (e.name == "Bog Goblin" || e.name == "Mud King") { dressed++; assertEquals(30, e.maxHp) }
        }
        assertTrue(dressed in 60..120, "$dressed")
        val b = Enemy(name = "Malachar", icon = "💀", hp = 300, maxHp = 300, atk = 10..20, gold = 50..80, isBoss = true)
        CommunityDungeons.dressBoss(b, r)
        assertEquals("Mud King", b.name)
        assertEquals(300, b.maxHp)
        assertEquals("spire", CommunityDungeons.music(r))
    }

    @Test fun dungeonSavedWithTheRun() {
        val r = hero()
        CommunityDungeons.start(r, dungeon())
        val back = GameJson.decodeFromString(Run.serializer(), GameJson.encodeToString(Run.serializer(), r))
        assertEquals(dungeon(), back.communityDungeon)
    }

    @Test fun forgeAndUseASpirit() {
        val store = MemoryStore(mapOf("dd_soul_fragments" to "24"))
        assertEquals("Not enough fragments.", CustomSpirits.build("Kai", "🐺", "heal-kill", store))
        store.setItem("dd_soul_fragments", "26")
        assertEquals("Please enter a name.", CustomSpirits.build("  ", "🐺", "heal-kill", store))
        assertEquals("Please choose an ability.", CustomSpirits.build("Kai", "🐺", "nope", store))
        assertNull(CustomSpirits.build("Kai", "🐺", "crit-boost", store))
        assertEquals(1, CustomSpirits.fragments(store))
        val sp = CustomSpirits.loaded.first()
        assertEquals("Kai", sp.name)
        assertTrue(Spirits.available(emptySet()).any { it.id == sp.id })
        val r = hero()
        r.spirit = sp.id
        r.level = 4
        assertEquals(0.0, CustomSpirits.crit(r), "it sleeps until level 5 like other rare spirits")
        r.level = 5
        assertEquals(0.15, CustomSpirits.crit(r))
    }

    @Test fun fragmentDrops() {
        val store = MemoryStore()
        val d = LoadedDice(emptyList(), listOf(true, false, true))
        assertNotNull(CustomSpirits.killDrop(store, d))
        assertNull(CustomSpirits.killDrop(store, d))
        assertNull(CustomSpirits.killDrop(store, d))
        assertEquals(2, CustomSpirits.fragments(store))
    }
}
