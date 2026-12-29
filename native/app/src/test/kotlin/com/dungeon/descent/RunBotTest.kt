package com.dungeon.descent

import com.dungeon.descent.RunModel.Phase
import com.dungeon.descent.core.Difficulty
import com.dungeon.descent.core.GameData
import com.dungeon.descent.core.Multiclass
import com.dungeon.descent.core.PlayerAction
import com.dungeon.descent.core.PlayerCharacter
import com.dungeon.descent.core.Progression
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import com.dungeon.descent.core.Compass
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * A bot plays the Android app's RunModel (the same one the screens use) with
 * every class: it presses whatever the screen would offer, at random, and
 * fails on a crash, a broken state, or a screen with no way forward.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RunBotTest {
    /** Each test starts from an empty store: settings such as 3D Mode would carry over otherwise. */
    @org.junit.Before fun freshStore() {
        java.io.File(RuntimeEnvironment.getApplication().filesDir, "dd_store.json").delete()
    }

    @Test fun everyClassCanPlayARun() {
        val problems = mutableListOf<String>()
        GameData.classes.forEachIndexed { n, info ->
            val game = GameModel(RuntimeEnvironment.getApplication())
            val diff = listOf(Difficulty.WANDERER, Difficulty.NIGHTMARE, Difficulty.ENDLESS)[n % 3]
            val dungeon = GameData.dungeons[n % 2]
            val ch = PlayerCharacter.create("Bot$n", info.id, GameData.races[n % GameData.races.size].id,
                GameData.professions[n % GameData.professions.size].id, dungeon, diff, hunterMode = n % 2 == 1)
            if (!game.create(ch)) { game.deleteCharacter(0); game.create(ch) }
            val index = game.characters.indexOfFirst { it.name == "Bot$n" }
            try {
                for (pass in 0 until 3) play(game, index, Random(n * 10 + pass), "${info.id} on ${diff.id}, pass $pass")?.let { problems += it }
            } catch (t: Throwable) {
                problems += "${info.id}: crashed with $t\n" + t.stackTrace.take(6).joinToString("\n") { "    at $it" }
            }
            game.deleteCharacter(index)
        }
        assertTrue("The bot found problems:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun aSavedRunResumes() {
        val game = GameModel(RuntimeEnvironment.getApplication())
        game.create(PlayerCharacter.create("Saver", "Warrior", "Human", "Thief", GameData.dungeons[0], Difficulty.WANDERER))
        val i = game.characters.indexOfFirst { it.name == "Saver" }
        val m = RunModel(game, i, resume = false)
        m.move("north")
        val floor = m.run.floor
        val rooms = m.run.roomsOnFloor
        m.fleeDungeon()
        val back = RunModel(game, i, resume = true)
        assertTrue(back.run.floor == floor && back.run.roomsOnFloor == rooms)
    }

    @Test fun theHunterComesAndCanBeFought() {
        val game = GameModel(RuntimeEnvironment.getApplication())
        game.create(PlayerCharacter.create("Prey", "Warrior", "Human", "Thief", GameData.dungeons[0], Difficulty.WANDERER, hunterMode = true))
        val i = game.characters.indexOfFirst { it.name == "Prey" }
        val m = RunModel(game, i, resume = false)
        assertTrue("Hunter Mode starts 10 rooms behind", m.run.hunter?.dist == 10)
        // Walk (and win every fight at once) until it is two rooms away.
        var steps = 0
        while (!m.hunterChoice && steps++ < 200) {
            val r = m.run
            when {
                m.levelUp != null -> m.continueAfterLevelUp()
                r.skillChoices.isNotEmpty() && m.phase != Phase.fighting -> m.pickSkill(r.skillChoices.first())
                m.phase == Phase.fighting -> { r.enemy?.hp = 1; m.act(PlayerAction.attack) }
                m.phase == Phase.event -> if (r.echo != null) m.echoPress(r.echo!!.notes[r.echo!!.entered]) else m.chooseEvent(m.pendingEvent!!.choices.size - 1)
                m.phase == Phase.floorCleared -> m.descend()
                m.phase == Phase.shopping -> m.leaveShop()
                else -> m.move("north")
            }
        }
        assertTrue("the hunter closed in and asked fight or run (step $steps)", m.hunterChoice)
        assertTrue((m.run.hunter?.dist ?: 99) <= 2)
        // Run once, then fight it.
        m.hunterRun()
        var guard = 0
        while (!m.hunterChoice && m.run.hunter != null && guard++ < 50) {
            val r = m.run
            when {
                m.levelUp != null -> m.continueAfterLevelUp()
                r.skillChoices.isNotEmpty() && m.phase != Phase.fighting -> m.pickSkill(r.skillChoices.first())
                m.phase == Phase.fighting -> { r.enemy?.hp = 1; m.act(PlayerAction.attack) }
                m.phase == Phase.event -> if (r.echo != null) m.echoPress(r.echo!!.notes[r.echo!!.entered]) else m.chooseEvent(m.pendingEvent!!.choices.size - 1)
                m.phase == Phase.floorCleared -> m.descend()
                m.phase == Phase.shopping -> m.leaveShop()
                else -> m.move("north")
            }
        }
        if (m.hunterChoice) {
            m.hunterFight()
            assertTrue(m.phase == Phase.fighting && m.run.enemy?.name == "The Hunter")
            m.run.enemy?.hp = 1
            repeat(5) { if (m.phase == Phase.fighting) { m.run.enemy?.hp = 1; m.act(PlayerAction.attack) } }
            assertTrue("Hunter Mode ends when it dies", m.run.hunter == null && m.phase != Phase.fighting)
            assertTrue(m.log.any { it.contains("THE HUNTER IS DEAD") })
        } else {
            // 12.8: it caught us instead, and we fight it (no more instant defeat).
            assertTrue(m.log.any { it.contains("The hunter catches you") })
            assertTrue(m.phase == Phase.fighting && m.run.enemy?.name == "The Hunter")
        }
    }

    private fun newRun(name: String, hunter: Boolean): RunModel {
        val game = GameModel(RuntimeEnvironment.getApplication())
        game.create(PlayerCharacter.create(name, "Warrior", "Human", "Thief", GameData.dungeons[0], Difficulty.WANDERER, hunterMode = hunter))
        return RunModel(game, game.characters.indexOfFirst { it.name == name }, resume = false)
    }

    /** One press of whatever the screen offers, winning every fight at once. */
    private fun step(m: RunModel) {
        val r = m.run
        r.hp = r.maxHp
        r.conductor = null; r.stalker = null
        when {
            m.levelUp != null -> m.continueAfterLevelUp()
            r.skillChoices.isNotEmpty() && m.phase != Phase.fighting -> m.pickSkill(r.skillChoices.first())
            m.phase == Phase.fighting -> { r.enemy?.hp = 1; m.act(PlayerAction.attack) }
            m.phase == Phase.event -> if (r.echo != null) m.echoPress(r.echo!!.notes[r.echo!!.entered]) else m.chooseEvent(m.pendingEvent!!.choices.size - 1)
            m.phase == Phase.floorCleared -> m.descend()
            m.phase == Phase.shopping -> m.leaveShop()
            else -> m.move("north")
        }
    }

    @Test fun earsOnlyHidesTheHuntersDistance() {
        val m = newRun("Listener", hunter = true)
        val s = m.game.settings
        val number = Regex("hunter.*\\d+ rooms|\\d rooms? away|THREE rooms|TWO rooms|ONE room\\.", RegexOption.IGNORE_CASE)
        try {
            assertTrue("off until you turn it on", !s.hunterEarsOnly)
            m.toggleHunterEars()
            assertTrue(s.hunterEarsOnly)
            val heard = mutableListOf<String>()
            var steps = 0
            while (!m.hunterChoice && m.run.hunter != null && steps++ < 200) {
                val before = m.log.size
                step(m)
                heard += m.log.take(maxOf(0, m.log.size - before))
            }
            assertTrue("no distance in: ${heard.filter { number.containsMatchIn(it) }}", heard.none { number.containsMatchIn(it) })
            assertTrue("it still finds you: ${heard.take(5)}", heard.any { it.contains("The hunter has found you") || it.contains("The hunter catches you") })
            // With the sound off there is nothing to listen to: the distance comes back.
            s.set("sfx_on", false)
            assertTrue(s.hunterEars && !s.hunterEarsOnly)
        } finally {
            s.set("sfx_on", true)
            s.set("hunter_ears", false)
        }
    }

    @Test fun theHuntersStepsStopTogether() {
        Sfx.on = true
        Spatial.hunterSteps(10, Compass.south)
        assertTrue("two slow steps far away: ${Sfx.walkSounds}", Sfx.walkSounds == 2)
        Spatial.hunterSteps(1, Compass.south)
        assertTrue("six steps and a growl, the old ones dropped: ${Sfx.walkSounds}", Sfx.walkSounds == 7)
        Sfx.stopWalk()
        assertTrue(Sfx.walkSounds == 0)
        // Leaving the dungeon silences him.
        val m = newRun("Leaver", hunter = true)
        m.move("north")
        Spatial.hunterSteps(3, Compass.south)
        m.fleeDungeon()
        assertTrue(Sfx.walkSounds == 0)
    }

    @Test fun eaglesCryOnTheFourthOfJuly() {
        val m = newRun("Eagle", hunter = false)
        var steps = 0
        while (m.phase != Phase.fighting && steps++ < 200) step(m)
        assertTrue(m.phase == Phase.fighting)
        m.run.event = null
        assertTrue("only on July 4th", !m.canEaglesCry)
        m.run.event = "july4"
        assertTrue(m.canEaglesCry)
        val hp = m.run.enemy?.hp
        m.eaglesCry()
        assertTrue(m.run.fight.softenHits == 3 && m.log.first().contains("The eagle screams"))
        m.eaglesCry()
        assertTrue(m.run.fight.softenHits == 3 && m.log.first().contains("already active"))
        assertTrue("a free action", m.phase == Phase.fighting && m.run.enemy?.hp == hp)
    }

    @Test fun elGritoOnMexicanIndependence() {
        val m = newRun("Grito", hunter = false)
        var steps = 0
        while (m.phase != Phase.fighting && steps++ < 200) step(m)
        assertTrue(m.phase == Phase.fighting)
        m.run.event = null
        assertTrue("only on Mexican Independence", !m.canGrito)
        m.run.event = "mexico"
        assertTrue(m.canGrito && !m.canEaglesCry)
        val hp = m.run.enemy?.hp
        m.grito()
        val f = m.run.fight
        assertTrue(f.gritoUsed && f.buffAtk >= 2 && f.buffTurns == 3 && m.log.first().contains("VIVA MÉXICO"))
        assertTrue("a free action", m.phase == Phase.fighting && m.run.enemy?.hp == hp)
        assertTrue("once a fight", !m.canGrito)
        Sfx.attach(RuntimeEnvironment.getApplication())
        val heard = mutableMapOf<String, Int>()
        Sfx.heard = { n, res -> heard[n] = res }
        val lines = m.log.size
        try { m.grito() } finally { Sfx.heard = null }
        assertTrue("the crowd shouts: $heard", (heard["sfx-grito"] ?: 0) != 0)
        assertTrue(m.log.size == lines)
    }

    @Test fun winsAndSearchesGrowTheFamiliarsBond() {
        val m = newRun("Friend", hunter = false)
        val store = m.game.store
        fun bond() = com.dungeon.descent.core.Familiar.load(store).bond
        assertTrue(bond() == 0)
        m.search()
        assertTrue("1 for searching a room: ${bond()}", bond() == 1)
        m.search()
        assertTrue("once a room: ${bond()}", bond() == 1)
        var steps = 0
        while (bond() < 30 && steps++ < 400) step(m)
        assertTrue("wins add up: ${bond()} after $steps steps", bond() >= 30)
        assertTrue(m.log.any { it.contains("grows closer to you. Bond level 2") })
    }

    @Test fun aDreamHelpsTheNextRunOnce() {
        val m = newRun("Dreamer", hunter = false)
        val game = m.game
        val i = game.characters.indexOfFirst { it.name == "Dreamer" }
        val plain = m.run.atkBonus
        game.updateCharacter(i) { it.extra["dream"] = kotlinx.serialization.json.JsonPrimitive("warriors-dream") }
        val dreamt = RunModel(game, i, resume = false)
        assertTrue("the dream is told: ${dreamt.log.takeLast(12)}", dreamt.log.any { it.contains("Dream buff: +3 ATK") })
        assertTrue("$plain then ${dreamt.run.atkBonus}", dreamt.run.atkBonus >= 3)
        assertTrue("used up", "dream" !in game.characters[i].extra)
        assertTrue(RunModel(game, i, resume = false).log.none { it.contains("Dream buff") })
    }

    /** Every sound the game asks for by name has its file. */
    @Test fun noSoundIsMissing() {
        Sfx.attach(RuntimeEnvironment.getApplication())
        val dungeons = GameData.dungeons + "The Shadow World" + "The Sky Ruins"
        val names = dungeons.flatMap { d ->
            listOf(com.dungeon.descent.core.Soundtrack.enemyCue(d, false), com.dungeon.descent.core.Soundtrack.enemyCue(d, true),
                com.dungeon.descent.core.Soundtrack.bossDeath(d))
        } + ("attack hurt crit heavy-hit heavy-miss select confirm loot search trap unlock levelup potion purchase stairs victory death " +
            "gameover enemy-die sanity-warning sanity-critical fall wings-glide wind-gust plant-hiss vine-creak firework footstep ach-silver")
            .split(" ").map { "sfx-$it" }
        val silent = names.distinct().filter { Sfx.id(it) == 0 }
        assertTrue("no file for $silent", silent.isEmpty())
        // And in a real run: a fight is heard, and nothing asked for is missing.
        val heard = mutableSetOf<String>()
        val missing = mutableSetOf<String>()
        Sfx.heard = { n, res -> heard += n; if (res == 0) missing += n }
        try {
            val m = newRun("Loud", hunter = false)
            repeat(80) { step(m) }
        } finally { Sfx.heard = null }
        assertTrue("no file for $missing", missing.isEmpty())
        for (s in listOf("sfx-footstep", "sfx-enemy-die")) assertTrue("$s was heard: $heard", s in heard)
        assertTrue("your blows: $heard", "sfx-attack" in heard || "sfx-crit" in heard)
        assertTrue("an enemy's cry: $heard", heard.any { it.startsWith("sfx-enemy-") && it != "sfx-enemy-die" })
    }

    /** Brings Medusa down in The Hollow, then lowers or raises the shield. */
    private fun medusaDown(name: String): RunModel {
        val game = GameModel(RuntimeEnvironment.getApplication())
        game.create(PlayerCharacter.create(name, "Paladin", "Human", "Thief", com.dungeon.descent.core.Medusa.hollow, Difficulty.WANDERER))
        val m = RunModel(game, game.characters.indexOfFirst { it.name == name }, resume = false)
        val r = m.run
        r.floor = 4
        r.devMedusa = true
        var guard = 0
        while (!m.medusaChoice && guard++ < 300) {
            r.hp = r.maxHp
            r.conductor = null  // Not the Conductor's hall: this is about Medusa.
            when {
                m.clockTicking -> ShadowLooper.idleMainLooper(6, TimeUnit.SECONDS)
                m.levelUp != null -> m.continueAfterLevelUp()
                r.skillChoices.isNotEmpty() && m.phase != Phase.fighting -> m.pickSkill(r.skillChoices.first())
                m.phase == Phase.fighting -> { r.enemy?.hp = 1; m.act(PlayerAction.attack) }
                m.phase == Phase.event -> if (r.echo != null) m.echoPress(r.echo!!.notes[r.echo!!.entered]) else m.chooseEvent(m.pendingEvent!!.choices.size - 1)
                m.phase == Phase.floorCleared -> m.descend()
                m.phase == Phase.shopping -> m.leaveShop()
                else -> m.move("north")
            }
        }
        assertTrue("Medusa fell and the choice came up (${m.log.take(3)})", m.medusaChoice)
        return m
    }

    @Test fun medusaSparedWalksWithYou() {
        val m = medusaDown("Perseus")
        m.act(PlayerAction.attack)
        assertTrue("no attacking while the choice is open", m.medusaChoice)
        m.medusaLower()
        assertTrue(!m.medusaChoice && m.run.medusa.joined && m.run.enemy == null)
        assertTrue(m.phase == Phase.exploring || m.phase == Phase.floorCleared)
        assertTrue("medusa-spirit" in m.earnedSpirits)
    }

    @Test fun medusaTurnedToStoneIsAKill() {
        val m = medusaDown("Andromeda")
        val kills = m.run.kills
        m.medusaRaise()
        assertTrue(!m.medusaChoice && !m.run.medusa.joined && m.phase != Phase.fighting)
        assertTrue(m.log.any { it.contains("turns to stone") })
        assertTrue(m.run.kills >= kills)
    }

    private fun shadowRun(name: String): RunModel {
        val game = GameModel(RuntimeEnvironment.getApplication())
        game.create(PlayerCharacter.create(name, "Rogue", "Human", "Thief", GameData.dungeons[0], Difficulty.WANDERER))
        return RunModel(game, game.characters.indexOfFirst { it.name == name }, resume = false)
    }

    /** Jumps to the boss floor, walks to the boss, checks its card and wins. */
    private fun beatTheBoss(m: RunModel) {
        val r = m.run
        r.floor = com.dungeon.descent.core.Challenges.bossFloor(r)
        r.guardianDone = true
        var guard = 0
        while (r.enemy?.isBoss != true && guard++ < 100) {
            r.hp = r.maxHp
            r.conductor = null; r.stalker = null
            r.roomsOnFloor = r.floorRoomsNeeded
            when {
                m.levelUp != null -> m.continueAfterLevelUp()
                r.skillChoices.isNotEmpty() -> m.pickSkill(r.skillChoices.first())
                m.phase == Phase.fighting -> { r.enemy?.hp = 1; m.act(PlayerAction.attack) }
                m.phase == Phase.event -> if (r.echo != null) m.echoPress(r.echo!!.notes[r.echo!!.entered]) else m.chooseEvent(m.pendingEvent!!.choices.size - 1)
                m.phase == Phase.shopping -> m.leaveShop()
                else -> m.move("north")
            }
        }
        assertTrue("the boss came (step $guard)", r.enemy?.isBoss == true)
        val card = m.bossPreview
        assertTrue("its card is up", card != null && r.enemy!!.name in card.title)
        m.faceBoss()
        assertTrue(m.bossPreview == null && m.phase == Phase.fighting)
        // Win, then travel anywhere unlocked as New Game+.
        var hits = 0
        while (m.phase == Phase.fighting && hits++ < 60) {
            r.hp = r.maxHp
            when {
                m.riddle != null -> m.answerRiddle(m.riddle!!.correct)
                m.rhythm != null -> ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
                else -> { r.enemy?.hp = 1; m.act(PlayerAction.attack) }
            }
        }
        ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS)
    }

    @Test fun theGauntletGoesOnToTheNextDungeon() {
        RunModel.pendingChallenge = RunModel.Challenge.gauntlet
        val m = shadowRun("Gauntlet")
        val c = com.dungeon.descent.core.Challenges
        assertTrue("one life in the first gauntlet dungeon", m.run.dungeon == c.gauntlet[0] && m.run.lives == 1 && m.run.gauntletStage == 0)
        assertTrue("the challenge is used up", RunModel.pendingChallenge == null)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        if (m.startCard != null) m.skipStartCard()
        beatTheBoss(m)
        assertTrue("on to dungeon 2 (${m.phase}, ${m.run.dungeon})", m.phase == Phase.exploring && m.run.dungeon == c.gauntlet[1] && m.run.floor == 1 && m.run.gauntletStage == 1)
    }

    @Test fun theDailyDungeonKeepsItsTime() {
        RunModel.pendingChallenge = RunModel.Challenge.daily
        val m = shadowRun("Daily")
        val c = com.dungeon.descent.core.Challenges
        assertTrue(m.run.dungeon == c.daily().dungeon && m.run.dailyKey == c.daily().key)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        if (m.startCard != null) m.skipStartCard()
        beatTheBoss(m)
        assertTrue("won (${m.phase})", m.phase == Phase.victory)
        assertTrue("today's time is kept", c.todaysBest(m.game.store) != null)
    }

    @Test fun climbingTheSpire() {
        val game = GameModel(RuntimeEnvironment.getApplication())
        game.create(PlayerCharacter.create("Climber", "Warrior", "Human", "Thief", GameData.dungeons[0], Difficulty.WANDERER))
        val m = SpireModel(game)
        m.characterIndex = game.characters.indexOfFirst { it.name == "Climber" }
        m.start()
        val start = m.run!!.floor
        var guard = 0
        while (m.run!!.floor < start + 3 && guard++ < 300) {
            val r = m.run!!
            r.hp = r.maxHp
            if (r.cleared) m.next() else m.act(com.dungeon.descent.core.Spire.Action.attack)
        }
        assertTrue("climbed three floors (${m.run!!.floor}, step $guard)", m.run!!.floor >= start + 3 && m.stage == SpireModel.Stage.climbing)
        assertTrue("the best floor is saved", com.dungeon.descent.core.Spire.bestFloor(game.store) >= start + 3)
        m.leave()
        assertTrue(m.stage == SpireModel.Stage.setup)
    }

    @Test fun theBossShowsItsCardFirst() {
        val m = shadowRun("Herald")
        // The opening quote or the dungeon's intro comes up as a card you can skip.
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        if (m.startCard != null) { m.skipStartCard(); assertTrue(m.startCard == null) }
        beatTheBoss(m)
        assertTrue("the boss fell (${m.phase})", m.phase == Phase.victory)
        m.travel(GameData.dungeons[0], newGamePlus = true)
        assertTrue(m.phase == Phase.exploring && m.run.ngPlus && m.run.floor == 1)
    }

    @Test fun walkingAFloorIn3DMode() {
        val game = GameModel(RuntimeEnvironment.getApplication())
        com.dungeon.descent.core.ThreeDMode.setOn(true, game.store)
        game.create(PlayerCharacter.create("Bat", "Rogue", "Human", "Thief", GameData.dungeons[0], Difficulty.WANDERER))
        val m = RunModel(game, game.characters.indexOfFirst { it.name == "Bat" }, resume = false)
        val r = m.run
        val g = r.roomGraph
        assertTrue("the floor's rooms are built", m.threeD && g != null)
        assertTrue(m.log.any { it.startsWith("🧊 3D Mode.") })
        // A wall stops you and nothing happens.
        Compass.entries.firstOrNull { !g!!.here.has(it) }?.let { wall ->
            val rooms = r.roomsOnFloor
            m.move(wall.name)
            assertTrue(r.roomsOnFloor == rooms && m.phase == Phase.exploring)
        }
        m.echoLocate()
        m.audioMap()
        // Follow the way to new rooms until the floor is done.
        var steps = 0
        while (m.phase != Phase.floorCleared && steps++ < 300) {
            r.hp = r.maxHp
            r.conductor = null; r.stalker = null
            when {
                m.clockTicking -> ShadowLooper.idleMainLooper(6, TimeUnit.SECONDS)
                m.levelUp != null -> m.continueAfterLevelUp()
                r.skillChoices.isNotEmpty() && m.phase != Phase.fighting -> m.pickSkill(r.skillChoices.first())
                m.phase == Phase.fighting -> { r.enemy?.hp = 1; m.act(PlayerAction.attack) }
                m.phase == Phase.event -> if (r.echo != null) m.echoPress(r.echo!!.notes[r.echo!!.entered]) else m.chooseEvent(m.pendingEvent!!.choices.size - 1)
                m.phase == Phase.shopping -> m.leaveShop()
                else -> m.move((r.roomGraph!!.wayToNew() ?: r.roomGraph!!.here.doors.first()).name)
            }
        }
        assertTrue("the floor was walked in 3D (${m.phase}, step $steps)", m.phase == Phase.floorCleared)
        m.descend()
        assertTrue("the next floor has its own rooms", m.run.roomGraph != null && m.run.floor == 2)
        // The store outlives the test: leave 3D Mode off for the others.
        com.dungeon.descent.core.ThreeDMode.setOn(false, game.store)
    }

    @Test fun killsAreCountedInTheBestiary() {
        val m = shadowRun("Hunter")
        val r = m.run
        var guard = 0
        while (m.game.bestiaryKills.isEmpty() && guard++ < 200) {
            r.hp = r.maxHp
            r.conductor = null; r.stalker = null
            when {
                m.clockTicking -> ShadowLooper.idleMainLooper(6, TimeUnit.SECONDS)
                m.levelUp != null -> m.continueAfterLevelUp()
                r.skillChoices.isNotEmpty() && m.phase != Phase.fighting -> m.pickSkill(r.skillChoices.first())
                m.phase == Phase.fighting -> { r.enemy?.hp = 1; m.act(PlayerAction.attack) }
                m.phase == Phase.event -> if (r.echo != null) m.echoPress(r.echo!!.notes[r.echo!!.entered]) else m.chooseEvent(m.pendingEvent!!.choices.size - 1)
                m.phase == Phase.floorCleared -> m.descend()
                m.phase == Phase.shopping -> m.leaveShop()
                else -> m.move("north")
            }
        }
        val kills = m.game.bestiaryKills
        assertTrue("a kill was counted (step $guard, kills ${r.kills}, store ${m.game.store.getItem("dd_bestiary")}, log ${m.log.take(5)})", kills.values.sum() >= 1)
        assertTrue(kills.keys.all { id -> id in com.dungeon.descent.core.BestiaryData.shared.nameToId.values })
    }

    @Test fun escapingTheDarknessSwallower() {
        val m = shadowRun("Shade")
        val r = m.run
        val gold = r.gold
        r.stalker = com.dungeon.descent.core.StalkerFloor(ex = 0, ey = 2)
        var steps = 0
        // East, away from it, to the edge of the room: three times.
        while (r.stalker != null && steps++ < 20) {
            r.hp = r.maxHp
            // After each escape you're back in the middle: keep it on the far west wall.
            r.stalker?.let { it.ex = 0; it.ey = it.py }
            m.move("east")
        }
        assertTrue("escaped in $steps steps: ${m.log.take(3)}", r.stalker == null && m.log.any { it.contains("You escaped the Darkness Swallower") })
        assertTrue(r.gold >= gold + 150)
        assertTrue(m.phase == Phase.exploring)
    }

    @Test fun turningToFightTheDarknessSwallower() {
        val m = shadowRun("Lantern")
        val r = m.run
        r.stalker = com.dungeon.descent.core.StalkerFloor(ex = 3, ey = 2)
        m.stalkerFight()
        assertTrue(m.phase == Phase.fighting && r.enemy?.name == "The Darkness Swallower" && r.stalker == null)
    }

    @Test fun crossingTheConductorsHall() {
        val m = shadowRun("Quiet")
        val r = m.run
        r.floor = 4
        com.dungeon.descent.core.ConductorHall.start(r)
        m.wake()
        val looper = ShadowLooper.shadowMainLooper()
        var guard = 0
        // Step only while the music plays, a second apart.
        while (r.conductor != null && guard++ < 400) {
            looper.idleFor(java.time.Duration.ofMillis(500))
            if (r.conductor?.silent == false) m.conductorStep()
        }
        assertTrue("reached the door: ${m.log.take(3)}", r.conductor == null && m.log.any { it.contains("You reach the door") })
        assertTrue(m.phase == Phase.exploring)
    }

    @Test fun theConductorHearsYouInTheSilence() {
        val m = shadowRun("Loud")
        val r = m.run
        r.floor = 4
        com.dungeon.descent.core.ConductorHall.start(r)
        m.wake()
        val looper = ShadowLooper.shadowMainLooper()
        var guard = 0
        while (r.conductor?.silent != true && guard++ < 200) looper.idleFor(java.time.Duration.ofMillis(200))
        // Past the grace moment, then a step.
        looper.idleFor(java.time.Duration.ofMillis(700))
        assertTrue("the music stopped", r.conductor?.silent == true)
        val hp = r.hp
        m.conductorStep()
        assertTrue(r.conductor?.caught == 1 && r.hp < hp)
        assertTrue(m.log.any { it.contains("IT HEARD YOU") })
        m.fleeDungeon()
    }

    @Test fun theTimeDescendersClock() {
        val m = shadowRun("Tock")
        val r = m.run
        val d = com.dungeon.descent.core.TimeDescender.encounter(r.also { it.floor = 6 }, object : com.dungeon.descent.core.Dice {
            override fun roll(range: IntRange) = range.first
            override fun chance(p: Double) = true
        })
        assertTrue("the Time Descender can be met", d != null)
        // Into the first fight, then swap in the Descender.
        var walk = 0
        while (m.phase != Phase.fighting && walk++ < 80) {
            r.conductor = null; r.stalker = null
            when {
                m.levelUp != null -> m.continueAfterLevelUp()
                r.skillChoices.isNotEmpty() -> m.pickSkill(r.skillChoices.first())
                m.phase == Phase.event -> if (r.echo != null) m.echoPress(r.echo!!.notes[r.echo!!.entered]) else m.chooseEvent(m.pendingEvent!!.choices.size - 1)
                m.phase == Phase.floorCleared -> m.descend()
                m.phase == Phase.shopping -> m.leaveShop()
                else -> m.move("north")
            }
        }
        r.foes = emptyList()
        com.dungeon.descent.core.Combat.begin(r, d!!)
        var swings = 0
        while (r.enemy?.let { com.dungeon.descent.core.TimeDescender.isClock(it) } != true && m.phase == Phase.fighting && swings++ < 20) {
            r.enemy?.hp = 1
            r.hp = r.maxHp
            m.act(PlayerAction.attack)
        }
        assertTrue("phase two: The Clock: ${r.enemy?.name} ${m.phase} ${m.log.take(4)}", r.enemy?.let { com.dungeon.descent.core.TimeDescender.isClock(it) } == true && m.clockTicking)
        val looper = ShadowLooper.shadowMainLooper()
        m.act(PlayerAction.attack)
        assertTrue("no striking while it ticks", m.log.none { it.startsWith("Miss") })
        var guard = 0
        while (r.enemy != null && m.phase == Phase.fighting && guard++ < 30) {
            r.hp = r.maxHp
            looper.idleFor(java.time.Duration.ofSeconds(25))
            assertTrue("the clock paused", !m.clockTicking)
            m.act(PlayerAction.attack)
        }
        assertTrue("the clock fell: ${m.log.take(3)}", m.log.any { it.contains("The Time Descender crumbles") })
    }

    @Test fun buyingLearningAndCastingSpells() {
        val game = GameModel(RuntimeEnvironment.getApplication())
        game.create(PlayerCharacter.create("Merlin", "Wizard", "Human", "Thief", GameData.dungeons[0], Difficulty.WANDERER))
        val m = RunModel(game, game.characters.indexOfFirst { it.name == "Merlin" }, resume = false)
        val r = m.run
        val Spells = com.dungeon.descent.core.Spells
        r.gold = 100_000
        m.buySpell(Spells.shop.first { it.isBook })
        assertTrue("the book is the hero's", Spells.hasBook(m.character))
        // A Wizard with the book learns most scrolls; keep buying until one sticks.
        var tries = 0
        while (r.learnedSpells.isEmpty() && tries++ < 40) m.buySpell(Spells.scrolls[tries % Spells.scrolls.size])
        assertTrue("a spell was learned", r.learnedSpells.isNotEmpty())
        assertTrue("kept on the hero", Spells.learned(m.character) == r.learnedSpells)
        // Into a fight, then cast.
        var walk = 0
        while (m.phase != Phase.fighting && walk++ < 80) {
            r.conductor = null; r.stalker = null
            when {
                m.levelUp != null -> m.continueAfterLevelUp()
                r.skillChoices.isNotEmpty() -> m.pickSkill(r.skillChoices.first())
                m.phase == Phase.event -> if (r.echo != null) m.echoPress(r.echo!!.notes[r.echo!!.entered]) else m.chooseEvent(m.pendingEvent!!.choices.size - 1)
                m.phase == Phase.floorCleared -> m.descend()
                m.phase == Phase.shopping -> m.leaveShop()
                else -> m.move("north")
            }
        }
        assertTrue(m.canCast)
        r.enemy?.hp = 100_000
        r.hp = r.maxHp
        val lines = m.log.size
        m.castSpell(r.learnedSpells.first())
        assertTrue("the spell went off: ${m.log.take(3)}", m.log.size > lines)
        assertTrue("and now it cools down", r.spellCooldown > 0 || m.phase != Phase.fighting)
    }

    @Test fun chargingAndFiringAGun() {
        val m = shadowRun("Annie")
        val r = m.run
        val Guns = com.dungeon.descent.core.Guns
        val g = Guns.gun("revolver")!!
        m.game.wallet.addDiamonds(g.diamondCost)
        Guns.buy(g.id, m.game.wallet, m.game.store)
        Guns.equip(g.id, m.game.store)
        GunBelt.killed()
        var walk = 0
        while (m.phase != Phase.fighting && walk++ < 80) {
            r.conductor = null; r.stalker = null
            when {
                m.levelUp != null -> m.continueAfterLevelUp()
                r.skillChoices.isNotEmpty() -> m.pickSkill(r.skillChoices.first())
                m.phase == Phase.event -> if (r.echo != null) m.echoPress(r.echo!!.notes[r.echo!!.entered]) else m.chooseEvent(m.pendingEvent!!.choices.size - 1)
                m.phase == Phase.floorCleared -> m.descend()
                m.phase == Phase.shopping -> m.leaveShop()
                else -> m.move("north")
            }
        }
        assertTrue(m.gun?.id == "revolver")
        r.enemy?.hp = 100_000
        r.hp = r.maxHp
        m.pullTrigger()
        assertTrue("charged", GunBelt.state.charged && GunBelt.state.shotsLeft == g.shots)
        val before = r.enemy!!.hp
        repeat(g.shots) { r.hp = r.maxHp; m.pullTrigger() }
        assertTrue("the shots hit", (r.enemy?.hp ?: 0) < before || m.phase != Phase.fighting)
        assertTrue("now it reloads", GunBelt.reloadLeft > 0)
        GunBelt.killed()
    }

    @Test fun theBlacksmithChangesTheRun() {
        val m = shadowRun("Anvil")
        val r = m.run
        // Run gold and the wallet go together.
        r.gold = 50_000
        m.game.wallet.addGold(50_000)
        m.openBlacksmith()
        val b = m.blacksmith!!
        val armor = com.dungeon.descent.core.Blacksmith.armors.first { (it.cost ?: 0) > 0 }
        b.buyArmor(armor)
        assertTrue("bought: ${b.message}", r.inventory.any { it.name == armor.name } && r.gold < 50_000)
        b.equip(r.inventory.indexOfFirst { it.name == armor.name })
        assertTrue("worn", r.equippedArmor?.name == armor.name)
        val lvl = r.equippedArmor?.level ?: 1
        b.upgrade(com.dungeon.descent.core.Blacksmith.Slot.armor)
        assertTrue("upgraded: ${b.message}", (r.equippedArmor?.level ?: 1) == lvl + 1)
        assertTrue("kept in the saved gear", m.game.globalInventory.equippedArmor?.name == armor.name)
        m.closeBlacksmith()
        assertTrue(m.blacksmith == null)
    }

    @Test fun aHomeToComeBackTo() {
        val m = shadowRun("Hearth")
        val r = m.run
        val Home = com.dungeon.descent.core.Home
        m.game.wallet.addGold(5_000)
        m.openHome()
        assertTrue(m.showingHome)
        m.buyHome()
        assertTrue("home bought", Home.owned(m.game.store) && r.gold == m.game.wallet.gold)
        m.buyBed()
        assertTrue(Home.hasBed(m.game.store))
        // The safe: in and out, and run gold follows.
        m.deposit(1_000)
        assertTrue(Home.safe(m.game.store) == 1_000 && r.gold == m.game.wallet.gold)
        m.withdraw(400)
        assertTrue(Home.safe(m.game.store) == 600)
        // Sleep after enough rooms: full HP and a dream.
        r.totalRooms += Home.sleepRooms
        r.hp = 1
        m.sleep()
        assertTrue("rested", r.hp == r.maxHp && m.dream != null)
        // Alchemy: buy what the first open recipe needs, then brew it.
        val recipe = com.dungeon.descent.core.Alchemy.recipes(false).first()
        for ((id, n) in recipe.ingredients) repeat(n) { m.buyIngredient(id) }
        val bag = r.inventory.size
        m.brew(recipe.id)
        assertTrue("brewed", r.inventory.size == bag + 1)
        m.closeHome()
        assertTrue(!m.showingHome)
    }

    @Test fun choosingASubclassAtLevelFive() {
        val game = GameModel(RuntimeEnvironment.getApplication())
        game.create(PlayerCharacter.create("Path", "Warrior", "Human", "Thief", GameData.dungeons[0], Difficulty.WANDERER))
        val m = RunModel(game, game.characters.indexOfFirst { it.name == "Path" }, resume = false)
        val r = m.run
        val Subclasses = com.dungeon.descent.core.Subclasses
        var guard = 0
        // Each level-up asks which class it goes to (multiclassing): keep it all in one class.
        while (!Subclasses.pending(r) && guard++ < 40) {
            if (Multiclass.choosing(r)) m.takeClassLevel(r.cls) else com.dungeon.descent.core.Progression.gainXP(r, 200)
        }
        assertTrue("level 5 asks for a path", Subclasses.pending(r))
        val pick = Subclasses.options(r.cls).first()
        m.chooseSubclass(pick.id)
        assertTrue(r.subclass == pick.id && !Subclasses.pending(r))
    }

    @Test fun theGamblersSpirit() {
        val m = shadowRun("Dice")
        val r = m.run
        r.floorStats.goldStart = r.gold
        r.gold += 1_000
        m.game.wallet.addGold(1_000)
        r.inventory.add(com.dungeon.descent.core.Item(name = "Gambler's Spirit", icon = "🎲", type = "gamblers-spirit", desc = ""))
        m.useItem(r.inventory.size - 1)
        assertTrue(m.gambling && r.gamblerUsed)
        // Keep it: back in the bag, and still usable.
        m.gamble(false)
        assertTrue(!m.gambling && !r.gamblerUsed && r.inventory.any { it.type == "gamblers-spirit" })
        m.useItem(r.inventory.indexOfFirst { it.type == "gamblers-spirit" })
        val before = r.gold
        m.gamble(true)
        assertTrue("won 1000 or lost 500: ${r.gold - before}", r.gold - before == 1_000 || r.gold - before == -500)
    }

    @Test fun theSecurityRoomRunsOutOfTime() {
        val m = shadowRun("Camera")
        val index = m.game.characters.indexOfFirst { it.name == "Camera" }
        m.run.pendingEvent = "shadow-security-east"
        m.fleeDungeon()
        val back = RunModel(m.game, index, resume = true)
        assertTrue("reopens on the event", back.phase == Phase.event && back.pendingEvent != null)
        val hp = back.run.hp
        ShadowLooper.idleMainLooper(30, TimeUnit.SECONDS)
        assertTrue("time ran out: ${back.log.take(2)}", back.phase != Phase.event && back.run.pendingEvent == null)
        assertTrue("and it hurt", back.run.hp < hp)
    }

    @Test fun bossRiddleAndBossTimer() {
        val game = GameModel(RuntimeEnvironment.getApplication())
        game.create(PlayerCharacter.create("Sphinx", "Paladin", "Human", "Thief", GameData.dungeons[0], Difficulty.WANDERER))
        val m = RunModel(game, game.characters.indexOfFirst { it.name == "Sphinx" }, resume = false)
        val r = m.run
        r.floor = com.dungeon.descent.core.Challenges.bossFloor(r)
        r.floorRoomsNeeded = 1
        r.roomsOnFloor = 0
        m.move("north")
        // The Elite Guardian and the gauntlet's waves come first.
        var guard = 0
        while (!(m.phase == Phase.fighting && r.enemy?.isBoss == true) && guard++ < 40) {
            when {
                m.levelUp != null -> m.continueAfterLevelUp()
                r.skillChoices.isNotEmpty() && m.phase != Phase.fighting -> m.pickSkill(r.skillChoices.first())
                m.phase == Phase.fighting -> { r.enemy?.hp = 1; r.hp = r.maxHp; m.act(PlayerAction.attack) }
                m.phase == Phase.event -> m.chooseEvent(m.pendingEvent!!.choices.size - 1)
                else -> m.move("north")
            }
        }
        assertTrue("a boss fight: ${m.phase} ${r.enemy?.name}", m.phase == Phase.fighting && r.enemy?.isBoss == true)
        val looper = ShadowLooper.shadowMainLooper()
        looper.idleFor(2, TimeUnit.SECONDS)
        assertTrue("the boss timer started", m.bossTimerLeft != null)

        // Attack (without killing it or dying) until it asks its riddle: 22% a turn.
        var turns = 0
        while (m.riddle == null && turns++ < 200 && m.phase == Phase.fighting) {
            r.enemy?.hp = 100_000
            r.hp = r.maxHp
            m.act(PlayerAction.attack)
        }
        val q = m.riddle
        assertTrue("a riddle came within $turns turns", q != null)
        r.hp = 1
        m.act(PlayerAction.attack)
        assertTrue("no attacking while the riddle waits", r.hp == 1)
        m.answerRiddle(q!!.correct)
        assertTrue("the right answer heals", r.hp == 1 + com.dungeon.descent.core.BossRiddles.heal)
        assertTrue(m.riddle == null)

        // Let the timer run out: the boss enrages and a minion joins.
        r.hp = r.maxHp
        val foes = r.foes.size
        looper.idleFor(com.dungeon.descent.core.BossTimer.seconds(r).toLong() + 5, TimeUnit.SECONDS)
        assertTrue("the timer ended", m.bossTimerLeft == null)
        assertTrue("a minion joined: ${r.foes.size} vs $foes", r.foes.size > foes || m.log.any { it.contains("⏱") || it.contains("impatient") })
    }

    @Test fun answeringTheAbyssRhythm() {
        val game = GameModel(RuntimeEnvironment.getApplication())
        game.create(PlayerCharacter.create("Drum", "Warrior", "Human", "Thief", "The Abyssal Deep", Difficulty.WANDERER))
        val m = RunModel(game, game.characters.indexOfFirst { it.name == "Drum" }, resume = false)
        val r = m.run
        var guard = 0
        while (m.phase != Phase.fighting && guard++ < 60) {
            when {
                m.levelUp != null -> m.continueAfterLevelUp()
                r.skillChoices.isNotEmpty() -> m.pickSkill(r.skillChoices.first())
                m.phase == Phase.event -> if (r.echo != null) m.echoPress(r.echo!!.notes[r.echo!!.entered]) else m.chooseEvent(m.pendingEvent!!.choices.size - 1)
                m.phase == Phase.floorCleared -> m.descend()
                m.phase == Phase.shopping -> m.leaveShop()
                else -> m.move("north")
            }
        }
        assertTrue("a fight", m.phase == Phase.fighting)
        // The Leviathan's fourth phase calls for the rhythm after the turn.
        r.enemy?.hp = 100_000
        r.hp = r.maxHp
        r.fight.rhythmDue = true
        // Attack, not defend: a Berserk run can't defend.
        m.act(PlayerAction.attack)
        assertTrue("the rhythm began: ${m.phase} ${r.enemy?.name} ${m.log.take(4)}", m.rhythm != null)
        val looper = ShadowLooper.shadowMainLooper()
        looper.idleFor(java.time.Duration.ofMillis(4000 + 3 * 800 + 500))
        assertTrue("your turn to tap: ${m.rhythm}", m.rhythm == RunModel.RhythmStage.tap)
        repeat(3) {
            m.rhythmTap()
            looper.idleFor(java.time.Duration.ofMillis(800))
        }
        looper.idleFor(java.time.Duration.ofMillis(500))
        assertTrue("in time wins: ${m.rhythm}", m.rhythm == RunModel.RhythmStage.won)
        looper.idleFor(java.time.Duration.ofSeconds(3))
        assertTrue(m.rhythm == null)
        m.act(PlayerAction.defend)
    }

    /** Returns a problem, or null when the run ended or ran out of steps cleanly. */
    private fun play(game: GameModel, index: Int, rnd: Random, label: String): String? {
        // Half the runs carry a gun.
        val Guns = com.dungeon.descent.core.Guns
        if (rnd.nextBoolean()) {
            val g = Guns.all.random(rnd)
            game.wallet.addDiamonds(g.diamondCost)
            Guns.buy(g.id, game.wallet, game.store)
            Guns.equip(g.id, game.store)
        } else Guns.equip(null, game.store)
        val m = RunModel(game, index, resume = false)
        var last = ""
        var same = 0
        for (step in 0 until 1500) {
            val r = m.run
            if (m.phase == Phase.victory || m.phase == Phase.defeat) return null
            val state = "${m.phase} floor ${r.floor} room ${r.roomsOnFloor} hp ${r.hp} enemy ${r.enemy?.hp} lvl ${m.levelUp} choices ${r.skillChoices} retry ${m.bossRetry != null} gold ${r.gold} bag ${r.inventory.size} sp ${r.sp} hunter ${r.hunter?.dist} choose ${m.hunterChoice} medusa ${m.medusaChoice} stalker ${r.stalker} conductor ${r.conductor} clock ${m.clockTicking} sub ${r.subclass} gamble ${m.gambling} riddle ${m.riddle?.question} rhythm ${m.rhythm} echo ${r.echo} playing ${m.echoPlaying}"
            same = if (state == last) same + 1 else 0
            last = state
            if (same > 40) return "$label: stuck at step $step: $state (echo ${r.echo}, event ${m.pendingEvent?.id}: ${m.pendingEvent?.choices}; log ${m.log.take(8)}; said ${m.eventText})"
            when {
                m.bossRetry != null -> m.acceptBossRetry(rnd.nextBoolean())
                m.rhythm != null -> ShadowLooper.idleMainLooper(12, TimeUnit.SECONDS)
                m.clockTicking -> ShadowLooper.idleMainLooper(6, TimeUnit.SECONDS)
                m.riddle != null -> m.answerRiddle(if (rnd.nextBoolean()) m.riddle!!.correct else rnd.nextInt(3))
                m.hunterChoice -> if (rnd.nextInt(3) == 0) m.hunterFight() else m.hunterRun()
                m.medusaChoice -> if (rnd.nextBoolean()) m.medusaRaise() else m.medusaLower()
                r.conductor != null && m.phase == Phase.exploring -> { ShadowLooper.idleMainLooper(1100, TimeUnit.MILLISECONDS); if (!r.conductor!!.silent || rnd.nextInt(4) == 0) m.conductorStep() }
                r.stalker != null && m.phase == Phase.exploring && r.stalker!!.distance <= 1 && rnd.nextInt(3) == 0 -> m.stalkerFight()
                r.stalker != null && m.phase == Phase.exploring -> m.stalkerMove(listOf("north", "south", "east", "west").random(rnd))
                m.levelUp != null ->
                    if (r.levelPoints > 0 && rnd.nextBoolean()) m.spend(Progression.Stat.entries.random(rnd)) else m.continueAfterLevelUp()
                Multiclass.choosing(r) -> m.takeClassLevel(Multiclass.classes(r).random(rnd))
                com.dungeon.descent.core.Subclasses.pending(r) && m.phase != Phase.fighting ->
                    m.chooseSubclass(com.dungeon.descent.core.Subclasses.options(com.dungeon.descent.core.Subclasses.pendingClass(r)!!).random(rnd).id)
                m.gambling -> m.gamble(rnd.nextBoolean())
                r.skillChoices.isNotEmpty() && m.phase != Phase.fighting -> m.pickSkill(r.skillChoices.random(rnd))
                else -> when (m.phase) {
                    Phase.exploring -> when (rnd.nextInt(10)) {
                        0 -> m.search()
                        1 -> if (r.inventory.isNotEmpty()) m.useItem(rnd.nextInt(r.inventory.size)) else m.move("east")
                        2 -> if (rnd.nextInt(4) == 0) m.buySpell(com.dungeon.descent.core.Spells.shop.random(rnd)) else m.move("west")
                        else -> m.move(listOf("north", "east", "south", "west").random(rnd))
                    }
                    Phase.event -> run {
                        val echo = r.echo
                        if (echo != null) {
                            when {
                                m.echoPlaying -> ShadowLooper.idleMainLooper(10, TimeUnit.SECONDS)
                                echo.entered == 0 && echo.canListen && rnd.nextBoolean() -> m.echoListen()
                                // Mostly right, sometimes wrong: both endings get played.
                                else -> m.echoPress(if (rnd.nextInt(12) == 0) rnd.nextInt(4) else echo.notes[echo.entered])
                            }
                            return@run
                        }
                        val e = m.pendingEvent ?: return "$label: event phase with no event (pending ${r.pendingEvent}, echo ${r.echo != null}, log: ${m.log.take(4)}) at step $step"
                        m.chooseEvent(rnd.nextInt(e.choices.size))
                    }
                    Phase.fighting -> {
                        val skills = m.skills.filter { m.skillCost(it) <= r.sp }
                        when {
                            r.foes.isNotEmpty() && rnd.nextInt(8) == 0 -> m.target(rnd.nextInt(r.foes.size))
                            skills.isNotEmpty() && rnd.nextInt(3) == 0 -> m.useSkill(skills.random(rnd).effect)
                            m.canCast && r.spellCooldown == 0 && rnd.nextInt(3) == 0 -> m.castSpell(r.learnedSpells.random(rnd))
                            m.gun != null && rnd.nextInt(3) == 0 -> m.pullTrigger()
                            m.canSoulTrap && rnd.nextInt(4) == 0 -> m.soulTrap()
                            rnd.nextInt(6) == 0 && r.fight.noItems == 0 && r.inventory.any { it.type == "spell-scroll" } ->
                                m.useItem(r.inventory.indexOfFirst { it.type == "spell-scroll" })
                            r.hp < r.maxHp / 3 && r.fight.noItems == 0 && r.inventory.any { it.type == "potion" } ->
                                m.useItem(r.inventory.indexOfFirst { it.type == "potion" })
                            else -> m.act(listOf(PlayerAction.attack, PlayerAction.attack, PlayerAction.heavy, PlayerAction.defend).random(rnd))
                        }
                        if (r.enemy == null && m.phase == Phase.fighting) return "$label: fighting with no enemy at step $step"
                    }
                    Phase.floorCleared -> m.descend()
                    Phase.shopping -> {
                        val open = m.shop.filter { !it.sold && m.price(it) <= r.gold }
                        if (open.isNotEmpty() && rnd.nextBoolean()) m.buy(open.random(rnd).id) else m.leaveShop()
                    }
                    else -> {}
                }
            }
            val r2 = m.run
            when {
                r2.hp > r2.maxHp -> return "$label: HP ${r2.hp} above max ${r2.maxHp} at step $step"
                r2.sp < 0 -> return "$label: SP ${r2.sp} at step $step"
                r2.gold < 0 -> return "$label: gold ${r2.gold} at step $step"
            }
        }
        return null
    }
}
