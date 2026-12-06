package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

private fun hero(cls: String = "Warrior", dungeon: String = "Crypt of Malachar", d: Difficulty = Difficulty.WANDERER, prof: String = "Thief") =
    Run(PlayerCharacter.create("Hero", cls, "Human", prof, dungeon, d))

/** Ports WalletTests (DungeonCoreTests.swift). */
class WalletTest {
    @Test fun goldAndAchievements() {
        val store = MemoryStore()
        val earned = mutableListOf<String>()
        val w = Wallet(store) { earned.add(it) }
        w.addGold(350)
        assertEquals(350, w.gold)
        assertEquals("350", store.getItem("dd_global_gold"))
        assertEquals(listOf("ach-gold-hoarder"), earned)
        assertFalse(w.spendGold(400))
        assertTrue(w.spendGold(100))
        assertEquals(250, w.gold)
        assertEquals("100", store.getItem("dd_total_gold_spent"))
        assertEquals("350", store.getItem("dd_total_gold_ever"))
    }

    @Test fun readsWebSaveValuesAndClampsBadOnes() {
        assertEquals(0, Wallet(MemoryStore(mapOf("dd_global_gold" to "-40"))).gold)
        assertEquals(0, Wallet(MemoryStore(mapOf("dd_global_gold" to "oops"))).gold)
        assertEquals(12, Wallet(MemoryStore(mapOf("dd_diamonds" to "12"))).diamonds)
    }

    @Test fun diamonds() {
        val w = Wallet(MemoryStore())
        w.addDiamonds(10); w.addDiamonds(-5)
        assertEquals(10, w.diamonds)
        assertTrue(w.spendDiamonds(5)); assertFalse(w.spendDiamonds(6))
        assertEquals(5, w.diamonds)
    }
}

/** Ports CharacterTests and CharacterCodeTests. */
class CharacterTest {
    private val webSave = """
    [{"name":"Lyra","cls":"Paladin","race":"Elf","prof":"Gravedigger","dungeon":"Crypt of Malachar",
      "difficulty":"Ironblood","floor":10,"created":1729870000000,"runMode":"classic",
      "lastSpirit":"ember-fox","corruptionMode":false,"corruption":0,"hunterMode":false,
      "hardcoreMode":false,"guidePersonality":"grim","guideEnabled":true,"earnedSpirits":["frost"],
      "levelCap":10,"completed":true,"backstory":{"id":"orphan","bonus":2},
      "deathLog":[{"floor":4,"killedBy":"Crypt Rat"}]}]
    """

    @Test fun loadsWebSaveAndKeepsUnknownFields() {
        val store = MemoryStore(mapOf("dd_chars" to webSave))
        val roster = CharacterRoster(store)
        assertEquals(1, roster.characters.size)
        val ch = roster.characters[0]
        assertEquals("Lyra", ch.name)
        assertEquals(Difficulty.IRONBLOOD, ch.difficultyLevel)
        assertEquals(10, ch.floor)
        assertTrue(ch.completed)
        assertEquals(JsonArray(listOf(JsonPrimitive("frost"))), ch.extra["earnedSpirits"])
        roster.save()
        val reloaded = CharacterRoster(store).characters[0]
        assertEquals(ch, reloaded)
        assertEquals(2.0, (reloaded.extra["backstory"] as JsonObject).num("bonus"))
    }

    @Test fun newCharacterDefaults() {
        val classic = PlayerCharacter.create("Kael", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER)
        assertEquals(10, classic.levelCap); assertNull(classic.dungeonTier)
        val legacy = PlayerCharacter.create("Kael", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER, runMode = "legacy")
        assertEquals(50, legacy.levelCap); assertEquals(1, legacy.dungeonTier)
    }

    @Test fun nameRule() {
        assertFalse(PlayerCharacter.isValidName("A"))
        assertTrue(PlayerCharacter.isValidName("Al"))
        assertFalse(PlayerCharacter.isValidName("x".repeat(25)))
    }

    @Test fun rosterLimitAndUnlocks() {
        val store = MemoryStore(mapOf("dd_chars" to webSave))
        val roster = CharacterRoster(store)
        assertEquals(listOf("Crypt of Malachar", "The Ashbound Wastes"), roster.unlockedDungeons())
        assertNotNull(store.getItem("dd_unlocks"))
        repeat(40) { assertNotNull(roster.add(PlayerCharacter.create("C$it", "Monk", "Orc", "Thief", "Crypt of Malachar", Difficulty.WANDERER))) }
        assertFalse(roster.isFull)
        assertEquals(41, roster.characters.size)
    }

    @Test fun deathDeepInDungeonUnlocksNext() {
        val save = """[{"name":"Z","cls":"Bard","dungeon":"Frosthold Abyss","floor":3,"deathLog":[{"floor":9}]}]"""
        val store = MemoryStore(mapOf("dd_chars" to save, "dd_unlocks" to """{"The Ashbound Wastes":true,"Frosthold Abyss":true}"""))
        assertEquals("The Sunken Archives", CharacterRoster(store).unlockedDungeons().last())
    }

    @Test fun codeRoundTripAndWebCodes() {
        val ch = PlayerCharacter.create("Ana", "Monk", "Elf", "Thief", "The Hollow", Difficulty.IRONBLOOD)
        ch.floor = 7
        ch.extra["journal"] = JsonArray(listOf(JsonPrimitive("x")))
        val code = CharacterCode.export(ch)
        val back = assertNotNull(CharacterCode.read(code))
        assertEquals("Ana", back.name); assertEquals("The Hollow", back.dungeon); assertEquals(0, back.floor)
        assertEquals(JsonArray(listOf(JsonPrimitive("x"))), back.extra["journal"])
        val web = java.util.Base64.getEncoder().encodeToString("""{"name":"Zé","cls":"Warrior"}""".toByteArray())
        val old = assertNotNull(CharacterCode.read(web))
        assertEquals("Zé", old.name); assertEquals("Human", old.race); assertEquals("Blacksmith", old.prof)
        assertNull(CharacterCode.read("not a code"))
        val roster = CharacterRoster(MemoryStore())
        repeat(25) { assertTrue(CharacterCode.importCode(code, roster).isSuccess) }
        assertFalse(roster.isFull)
    }
}

/** Ports RunTests and the old-save test. */
class RunTest {
    @Test fun startingStats() {
        val run = Run(PlayerCharacter.create("Brom", "Sentinel", "Dwarf", "Mercenary", "Crypt of Malachar", Difficulty.WANDERER), gold = 40)
        assertEquals(145, run.maxHp); assertEquals(7, run.def); assertEquals(5..11, run.atk)
        assertEquals(3, run.lives); assertEquals(3, run.atkBonus); assertEquals(40, run.gold); assertEquals(1, run.floor)
    }

    @Test fun classWithoutOwnStatsUsesWebDefaults() {
        val run = Run(PlayerCharacter.create("Vex", "Arcanist", "Gnome", "Herbalist", "Crypt of Malachar", Difficulty.FORSAKEN))
        assertEquals(100, run.maxHp); assertEquals(6..12, run.atk); assertEquals(1, run.lives); assertEquals(2.0, run.potionMult)
    }

    @Test fun oldSaveMissingFieldsStillLoads() {
        val r = hero(); r.floor = 6; r.gold = 77
        val obj = GameJson.parseToJsonElement(GameJson.encodeToString(Run.serializer(), r)).jsonObject.toMutableMap()
        obj.remove("usedPotion"); obj.remove("guardianDone")
        obj["fight"] = JsonObject(obj.getValue("fight").jsonObject - "shield")
        val back = assertNotNull(Run.decodeSaved(JsonObject(obj).toString()))
        assertEquals(6, back.floor); assertEquals(77, back.gold); assertFalse(back.usedPotion)
    }

    @Test fun snapshotIsSeparate() {
        val r = hero()
        r.enemy = Enemy.spawn(Bestiary.crypt.t1[0], 1, 1)
        r.inventory.add(ItemTables.loot("Crypt of Malachar").first())
        val s = r.snapshot()
        r.enemy!!.hp = 1; r.inventory.clear(); r.gold = 999
        assertEquals(24, s.enemy!!.hp); assertEquals(1, s.inventory.size); assertEquals(0, s.gold)
    }
}

/** Ports StalkerTests, Room3DTests and the Conductor tests. */
class RoomEventsTest {
    @Test fun stalkerChaseEscapeAndCatch() {
        val dice = SeededDice(3u)
        val s = StalkerFloor.start(dice)
        s.ex = 4; s.ey = 4
        assertEquals(StalkerFloor.Outcome.moved, s.move("north"))
        assertEquals(StalkerFloor.Outcome.escapedOnce, s.move("north"))
        assertEquals(1, s.escapes); assertEquals(2, s.px)
        s.ex = 2; s.ey = 1
        assertEquals(StalkerFloor.Outcome.caught, s.move("north"))
        assertTrue(StalkerFloor.start(dice).pan < 1)
    }

    @Test fun stalkerRewardsAndFight() {
        val w = Wallet(MemoryStore())
        val r = hero(dungeon = "The Shadow World")
        val dice = SeededDice(1u)
        r.stalker = StalkerFloor.start(dice)
        val item = StalkerFloor.escaped(r, w, dice)
        assertNull(r.stalker); assertEquals(150, w.gold)
        assertTrue(item!!.isWeapon || item.isArmor)
        r.stalker = StalkerFloor.start(dice)
        val hp = r.hp
        val dmg = StalkerFloor.caught(r)
        assertEquals(maxOf(1, hp - dmg), r.hp)
        r.stalker = StalkerFloor.start(dice)
        val e = StalkerFloor.fight(r)
        assertEquals(2.0, e.number("corruptOnHit")); assertNull(r.stalker)
    }

    private fun connected(g: RoomGraph): Boolean {
        val seen = mutableSetOf("0,0")
        val queue = mutableListOf(0 to 0)
        while (queue.isNotEmpty()) {
            val (x, y) = queue.removeAt(queue.size - 1)
            val c = g.cell(x, y) ?: return false
            for (d in c.doors) {
                val n = g.cell(x + d.dx, y + d.dy) ?: return false
                if (!n.has(d.opposite)) return false
                if (seen.add("${n.gx},${n.gy}")) queue.add(n.gx to n.gy)
            }
        }
        return seen.size == g.cells.size
    }

    @Test fun graphsAreConnectedAndSized() {
        for (seed in 1..200) {
            val dice = SeededDice(seed.toULong())
            val need = 5 + seed % 10
            val g = RoomGraph.generate(need, dice)
            assertEquals(need + 1, g.cells.size); assertEquals(need, g.unvisited); assertTrue(connected(g))
            g.extend(3, dice)
            assertEquals(need + 4, g.cells.size); assertTrue(connected(g))
        }
    }

    @Test fun wallsDoorsAndRevisits() {
        val g = RoomGraph.generate(6, SeededDice(7u))
        val wall = Compass.entries.first { !g.here.has(it) }
        assertEquals(RoomGraph.Step.Wall, g.move(wall)); assertEquals(0, g.gx)
        val door = g.here.doors[0]
        assertEquals(RoomGraph.Step.Entered(true), g.move(door))
        assertEquals(door, g.lastMove)
        assertEquals(RoomGraph.Step.Entered(false), g.move(door.opposite))
        assertEquals(5, g.unvisited)
        assertTrue(g.exitsText.startsWith("A door") || g.exitsText.startsWith("Doors"))
    }

    @Test fun neverRunsOutOfRooms() {
        val dice = SeededDice(2u)
        val g = RoomGraph.generate(2, dice)
        g.move(g.here.doors[0]); g.unvisitHere()
        assertEquals(2, g.unvisited)
        g.ensureRooms(4, dice)
        assertEquals(4, g.unvisited)
    }

    @Test fun echoReadsDoorsAndWhatsAhead() {
        val g = RoomGraph.generate(8, SeededDice(4u))
        val e = g.echo(RoomGraph.Ahead.danger)
        assertEquals(4, e.open.size + e.walls.size)
        assertEquals(g.here.doors.size, e.open.size)
        assertTrue(e.open.all { it.ahead == RoomGraph.Ahead.danger && it.depth >= 1 })
        assertTrue(e.summary.contains("Something dangerous stirs beyond the"))
        val r = hero()
        r.roomPlan = listOf("", "treasure"); r.roomsOnFloor = 1
        assertEquals(RoomGraph.Ahead.good, RoomGraph.ahead(r))
        r.roomsOnFloor = 5
        assertNull(RoomGraph.ahead(r))
    }

    @Test fun betaSwitchAndSettings() {
        val store = MemoryStore()
        assertFalse(ThreeDMode.isOn(store))
        ThreeDMode.setOn(true, store)
        assertTrue(ThreeDMode.isOn(store))
        store.setItem("dd_3d_settings", """{"shadows":true}""")
        val s = ThreeDMode.settings(store)
        assertTrue(s.shadows); assertTrue(s.minimap)
    }

    @Test fun stalkerStartsFarIn3D() {
        val s = StalkerFloor.start(SeededDice(5u), threeD = true)
        assertEquals(7, s.side); assertEquals(6, s.distance)
        assertFalse(s.creep()); assertEquals(5, s.distance)
        s.ex = 0; s.ey = 0; s.px = 5; s.py = 3
        assertEquals(StalkerFloor.Outcome.escapedOnce, s.move("east"))
        assertEquals(3, s.px); assertEquals(0, s.ex); assertEquals(0, s.ey)
    }

    @Test fun conductorMoveOnlyWithMusic() {
        val h = ConductorHall(4)
        assertEquals(7, h.length)
        repeat(3) { assertEquals(ConductorHall.Outcome.moved, h.move()) }
        assertFalse(h.near)
        assertEquals(ConductorHall.Outcome.moved, h.move()); assertTrue(h.near)
        h.silent = true
        assertEquals(ConductorHall.Outcome.caught, h.move()); assertEquals(2, h.step)
        assertEquals(ConductorHall.Outcome.caught, h.move()); assertEquals(0, h.step)
        assertEquals(ConductorHall.Outcome.taken, h.move())
        val g = ConductorHall(9)
        assertEquals(8, g.length)
        repeat(7) { assertEquals(ConductorHall.Outcome.moved, g.move()) }
        assertEquals(ConductorHall.Outcome.escaped, g.move())
    }

    @Test fun conductorVersesGetHarderDeeper() {
        val dice = SeededDice(7u)
        var fakeOuts = 0; var stops = 0
        repeat(400) {
            val v = ConductorHall(3).verse(dice)
            assertTrue(v.play in 3.0..8.0); assertTrue(v.silence in 2.5..4.5)
            if (v.drag && !v.stops) fakeOuts++
            if (v.stops) stops++
            val d = ConductorHall(10).verse(dice)
            assertTrue(d.play < 5.3); assertTrue(d.silence > 3.4)
        }
        assertTrue(fakeOuts > 50); assertTrue(stops > 200)
        assertEquals(1.0, ConductorHall(3).tempo)
        assertTrue(ConductorHall(10).tempo > 1.15)
    }

    @Test fun weatherRollsEverywhere() {
        val dice = SeededDice(3u)
        for (d in GameData.dungeons) assertTrue(Weather.roll(d, dice).name.isNotEmpty())
        val r = hero()
        r.weather = Weather.byDungeon.getValue("Crypt of Malachar").first { it.id == "hallowed-ground" }
        assertEquals(25, r.weather!!.hpBonus)
    }
}
