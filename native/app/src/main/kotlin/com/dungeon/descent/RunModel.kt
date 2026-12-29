package com.dungeon.descent

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.LocalTime

/**
 * One dungeon run in progress (RunModel.swift). Saved after every action so it
 * survives the app being closed.
 *
 * The rules are in :core; this is the run's state, timing, sound and speech.
 */
class RunModel(val game: GameModel, private val characterIndex: Int, resume: Boolean) {

    enum class Phase { exploring, fighting, floorCleared, shopping, event, victory, defeat }

    /** The run. Kotlin's Run is changed in place, so [version] tells the screens to look again. */
    var run: Run; private set
    var version by mutableIntStateOf(0); private set
    var phase by mutableStateOf(Phase.exploring); private set
    val log = mutableStateListOf<String>()
    var roomTitle by mutableStateOf(""); private set
    var roomText by mutableStateOf(""); private set
    var shop by mutableStateOf<List<Inventory.ShopItem>>(emptyList()); private set
    /** The room's event box: what just happened. */
    var eventText by mutableStateOf(""); private set
    /** Set on a level-up until the player leaves the Level Up panel. */
    var levelUp by mutableStateOf<Int?>(null)
    /** 12.0.2: the Level Up panel opened only to spend points. */
    var pointsOnly by mutableStateOf(false); private set
    /** 12.1: the Boss Retry offer. */
    var bossRetry by mutableStateOf<BossRetryOffer?>(null); private set
    var characterGone by mutableStateOf(false); private set
    var killer by mutableStateOf(""); private set
    /** getDeathCinematicLine: what the dungeon says over your body. */
    var deathLine by mutableStateOf(""); private set

    data class BossRetryOffer(val penalty: Int, val boss: String, val killedBy: String, val spoken: String)

    /** A title card: the run's opening quote, the dungeon's intro, or the boss preview. */
    data class Card(val eyebrow: String, val title: String, val text: String, val byline: String? = null)
    /** showRunStartQuote then showDungeonIntro, each held a few seconds. */
    var startCard by mutableStateOf<Card?>(null); private set
    /** showBossPreview: the boss's card before the fight, until you press Face It. */
    var bossPreview by mutableStateOf<Card?>(null); private set
    /** showTrueEnding: all eight dungeons cleared, once. */
    var trueEnding by mutableStateOf(false); private set
    private var cardGen = 0

    private val dice = SystemDice()

    /** The active bounty while it's running, for the dungeon banner. */
    var bountyBanner by mutableStateOf(Bounties.banner(game.store)); private set

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var movePrefix = ""
    /** HP and bag size when the last action finished, to notice a drop to a quarter of your HP. */
    private var lastHp = 0

    private val achievements get() = game.achievements
    private val settings get() = game.settings
    val character: PlayerCharacter get() = game.characters.getOrNull(characterIndex) ?: startCharacter
    private val startCharacter: PlayerCharacter = game.characters.getOrNull(characterIndex)
        ?: PlayerCharacter.create("Wanderer", "Warrior", "Human", "Blacksmith", GameData.dungeons[0], Difficulty.WANDERER)

    init {
        // loadCommunityEnemies: the shared pool, refreshed every five minutes.
        CommunityEnemyStore.load(game)
        val saved = if (resume) game.savedRun(characterIndex) else null
        if (saved != null) {
            // 12.5: shared gear that grew while this run waited comes along.
            val grown = game.globalInventory.refresh(saved)
            saved.worldCurse = VoidReaperLive.cursed
            run = saved
            phase = when {
                saved.inCombat -> Phase.fighting
                saved.pendingEvent != null || saved.echo != null -> Phase.event
                saved.roomsOnFloor >= saved.floorRoomsNeeded && saved.roomsOnFloor > 0 &&
                    !(saved.floor >= Challenges.bossFloor(saved) && saved.difficulty != Difficulty.ENDLESS) -> Phase.floorCleared
                else -> Phase.exploring
            }
            roomTitle = Rooms.floorName(saved.floor, saved.dungeon)
            add("Run resumed on floor ${saved.floor}. HP ${saved.hp} of ${saved.maxHp}.")
            if (grown.isNotEmpty()) add("🔨 Your gear caught up with your other heroes: " + grown.joinToString(", ") + ".")
            saved.enemy?.let { e -> if (Medusa.isMedusa(e) && e.isDead) medusaChoice = true }
            ShadowEvents.securityDirection(saved.pendingEvent)?.let { startSecurityRoom(it) }
            saved.enemy?.takeIf { TimeDescender.isClock(it) && saved.inCombat }?.let {
                if (TimeDescender.hasChronoArmor(saved)) clockWindow = true else clockCycle(3.0)
            }
            saved.hunter?.let { h ->
                if (!game.settings.hunterEarsOnly) add(Hunter.line(h.dist))
                hunterChoice = h.dist <= 2 && phase != Phase.fighting
            }
            lastHp = saved.hp
            Speech.announce("Run resumed. ${roomTitle}, floor ${saved.floor}. HP ${saved.hp} of ${saved.maxHp}." +
                (pendingEvent?.let { " ${it.title}. ${it.text} " + it.choices.joinToString(" or ") + "." } ?: "") +
                (saved.enemy?.takeIf { saved.inCombat }?.let { " Fighting ${it.name}, ${it.hp} HP." } ?: ""), 0.8)
        } else {
            run = newRun()
            begin()
        }
    }

    // MARK: Starting a run

    /** A fresh run for the character: start bonuses, saved items and gear, starting skill and the first floor's plan. */
    private fun newRun(): Run {
        val ch = game.characters[characterIndex]
        val r = Run(ch, game.wallet.gold)
        // The Void Curse: while it's on, enemies everywhere are 50% stronger.
        r.worldCurse = VoidReaperLive.cursed
        // 12.2: a cleared dungeon played again starts at floor 1.
        if (ch.completed && r.floor != 1) {
            r.floor = 1
            r.floorRoomsNeeded = Rooms.roomsNeeded(1, r.difficulty, dice = dice)
        }
        // 12.1: a community dungeon, played like a Challenge.
        val community = pendingCommunity
        pendingCommunity = null
        // 12.6 Heist Mode: a raid on another player's Lair.
        val lair = pendingLair
        pendingLair = null
        // Challenges run in their own dungeon without moving the character there.
        (if (lair != null) Challenge.lair else pendingChallenge ?: if (community != null) Challenge.community else null)?.let { c ->
            pendingChallenge = null
            // Endless has no boss, so a Challenge could never end: it runs on Wanderer.
            if (r.difficulty == Difficulty.ENDLESS) {
                r.difficulty = Difficulty.WANDERER
                r.lives = Difficulty.WANDERER.lives
                r.maxLives = r.lives
            }
            if (r.floor != 1) {
                r.floor = 1
                r.floorRoomsNeeded = Rooms.roomsNeeded(1, r.difficulty, dice = dice)
            }
            when (c) {
                Challenge.gauntlet -> {
                    r.dungeon = Challenges.gauntlet[0]
                    r.gauntletStage = 0
                    r.lives = 1; r.maxLives = 1
                }
                Challenge.daily -> {
                    val daily = Challenges.daily()
                    r.dungeon = daily.dungeon
                    r.dailyMods = daily.mods.map { it.id }
                    r.dailyKey = daily.key
                    r.dailyStart = System.currentTimeMillis() / 1000.0
                }
                Challenge.weekly -> {
                    val week = Challenges.weekly()
                    r.dungeon = week.dungeon
                    r.dailyMods = week.mods.map { it.id }
                    r.weeklyKey = week.key
                    r.lives = 1; r.maxLives = 1
                }
                Challenge.community -> community?.let {
                    CommunityDungeons.start(r, it)
                    CommunityDungeonStore.played(game, it.id)
                }
                Challenge.lair -> lair?.let { Lair.start(r, it) }
            }
        }
        // Saved items first: loading them replaces the bag.
        game.globalInventory.loadInto(r)
        r.applyStartBonuses(game.wallet)
        r.startNotes += Legacy.start(r, ch)
        val spent = Progression.savedSpend(ch)
        if (r.level > 1) {
            val used = Progression.restore(r, spent)
            r.startNotes += if (used > 0)
                "📊 Your $used spent level point${if (used == 1) "" else "s"} stay on your stats. ${r.levelPoints} to spend."
            else "📊 Level ${r.level}: ${r.levelPoints} level points to spend."
        } else if (spent.isNotEmpty()) {
            game.updateCharacter(characterIndex) { it.extra.remove("lpSpent") }
        }
        r.startNotes += Prestige.start(r, ch)
        r.startNotes += Professions.start(r, r.prof)
        BossRelics.start(r)
        r.startNotes += Races.start(r, settings.classTraits, game.wallet)
        DailyChallenge.start(r, game.store, game.wallet)?.let { r.startNotes += it }
        ClassTraits.start(r, settings.classTraits)?.let { r.startNotes += it }
        r.applyMilestoneBuffs(game.milestoneEffects)
        r.event = Events.active()
        r.startNotes += Events.applyNextRun(r, game.store)
        r.festivalGhost = Festival.ghost(game.store, dice)
        val brewed = Alchemy.collect(r, game.store)
        if (brewed > 0) r.startNotes += "🧪 $brewed crafted potion${if (brewed == 1) "" else "s"} from your Alchemy Table added to inventory."
        r.minion = Home.activeMinion(game.store)
        r.skillLevels = Home.skillLevels(game.store)
        r.learnedSpells = Spells.learned(ch)
        Home.resetSleep(game.store)
        // Last night's dream: its buff applies once.
        ch.extra["dream"].asString()?.let { dream ->
            Home.applyDream(dream, r)?.let { r.startNotes += "💤 $it" }
            game.updateCharacter(characterIndex) { it.extra.remove("dream") }
        }
        CoinShop.apply(CoinShop.owned(game.store), r, dice, game.wallet)
        CoinShop.applyMastery(game.store, r)
        r.startNotes += DailyDeals.applyDungeon(game.store, r, game.wallet)
        achievements.trackGlobal("runsStarted")
        Weather.start(r, dice)
        ClassTraits.shapeWeather(r)
        RunModifiers.start(r, game.store, game.wallet, dice)
        // A community dungeon's rule is always its modifier.
        r.communityDungeon?.rule?.let { RunModifiers.force(r, it, game.wallet) }
        Multiclass.start(r, ch)
        Skills.start(r, dice)
        // 12.8: skills missed while leveling in Endless Descent.
        val missed = Skills.catchUp(r)
        if (missed > 0) r.startNotes += "✨ You leveled up $missed time${if (missed == 1) "" else "s"} without choosing a skill. Choose ${if (missed == 1) "it" else "them"} now."
        Skills.offerRepick(r, dice)
        if (r.floor >= Challenges.bossFloor(r) && r.difficulty != Difficulty.ENDLESS) r.floorRoomsNeeded = 1
        Encounters.planFloor(r, dice)
        r.roomGraph = if (ThreeDMode.isOn(game.store)) RoomGraph.generate(r.floorRoomsNeeded, dice) else null
        r.graves = Graves.forRun(r.dungeon, game.store)
        r.hpAtFloorStart = r.hp
        r.startedAt = System.currentTimeMillis() / 1000.0
        game.updateCharacter(characterIndex) { it.extra.remove("carryLevel"); it.extra.remove("carryXp") }
        return r
    }

    private fun begin() {
        // 12.8: a new run's journal goes on from the character's.
        if (run.journalLog.isEmpty() && characterIndex in game.characters.indices) {
            run.journalLog = JournalEntry.list(game.characters[characterIndex].extra["journal"])
        }
        val r = run
        journal("Descended into ${r.dungeon} on ${r.difficulty.id} difficulty.")
        roomTitle = Rooms.floorName(r.floor, r.dungeon)
        roomText = ""
        add("Descended into ${r.dungeon} on ${r.difficulty.id} difficulty${if (r.ngPlus) ", New Game+ ${r.ngPlusCount ?: 1}" else ""}${if (r.hardcore) ", Hardcore" else ""}.")
        add("Floor ${r.floor}: $roomTitle. ${r.lives} ${if (r.lives == 1) "life" else "lives"}.")
        Skills.unlocked(r).firstOrNull()?.let { add("✨ Starting skill: ${it.name}. ${it.desc}") }
        r.startNotes.forEach { add(it) }
        r.minion?.let { add("👾 ${it.name} fights beside you.") }
        bounty(Bounties.Event.RunStarted)
        if (r.name.trim().lowercase() in listOf("leo", "leonardo")) {
            add("⚔ Leo enters the dungeon. The dungeon does not know what is coming.")
            Speech.announce("Leo. The dungeon has heard this name before. It fears it.", 3.5)
        }
        var spoken = "Descended into ${r.dungeon}. Floor ${r.floor}, $roomTitle. ${r.lives} ${if (r.lives == 1) "life" else "lives"}."
        r.weather?.let { add(it.announcement); spoken += " " + it.announcement }
        RunModifiers.modifier(r.modifier)?.let { m ->
            add("🎲 Run modifier: ${m.icon} ${m.name}. ${m.desc}")
            spoken += " Run modifier. ${m.name}. ${m.desc}"
        }
        add("✦ Daily quest: ${game.dailyQuests.summary}")
        if (r.hunter != null) {
            add("🏹 Hunter Mode active. Something has entered the dungeon behind you. It is 10 rooms away. Keep moving.")
            spoken += " Hunter Mode. Something has entered the dungeon behind you. It is 10 rooms away."
        }
        lastHp = r.hp
        persist()
        bump()
        r.roomGraph?.let { g ->
            add("🧊 3D Mode. ${g.exitsText}")
            spoken += " 3D Mode. ${g.exitsText}"
            Spatial.exitCues(g.here, after = 3.0)
        }
        Speech.announce(spoken, 0.8)
        showStartCards(r)
    }

    /** The run's opening quote, then the dungeon's intro (once per dungeon each time the app opens). */
    private fun showStartCards(r: Run) {
        val cards = mutableListOf<Card>()
        Intros.runStartQuote(r.dungeon, r.cls)?.let { cards += Card(r.dungeon.uppercase(), "", it, "— ${r.name} the ${r.cls}") }
        Intros.dungeonIntros[r.dungeon]?.takeIf { r.dungeon !in introShown }?.let {
            introShown += r.dungeon
            cards += Card(it.first, r.dungeon, it.second)
        }
        val gen = ++cardGen
        var at = 0.4
        for (c in cards) {
            main.postDelayed({
                if (gen != cardGen) return@postDelayed
                startCard = c
                Speech.announce(if (c.title.isEmpty()) "${c.text} ${c.byline ?: ""}" else "${c.eyebrow}. ${c.title}. ${c.text}")
            }, (at * 1000).toLong())
            // Long enough to read, or to hear: TalkBack waits its turn behind the floor's news.
            at += maxOf(4.8, 2.0 + c.text.length * 0.06)
        }
        if (cards.isNotEmpty()) main.postDelayed({ if (gen == cardGen) startCard = null }, (at * 1000).toLong())
    }

    fun skipStartCard() {
        cardGen++
        startCard = null
        Speech.announce("Skipped.", latest = true)
    }

    private fun previewBoss(boss: Enemy): String {
        val desc = Intros.bossIntro(boss.name)
        val phases = if (boss.flag("fourPhase")) 4 else 3
        val eyebrow = if ("DDDI" in boss.name) "⚖ COMPLIANCE REQUIRED" else "⚠ Boss Encounter — Floor ${run.floor}"
        bossPreview = Card(eyebrow, "${boss.icon} ${boss.name}", desc, "HP: ${boss.hp} — $phases Phases — Grows stronger each phase")
        return " Boss encounter. $desc ${if (phases == 4) "Four" else "Three"} phases. Grows stronger each phase. Press Face It to begin."
    }

    fun faceBoss() {
        bossPreview = null
        Speech.announce("Fight!", latest = true)
    }

    /** The True Ending is over: back to the menu (the screen does the leaving). */
    fun closeTrueEnding() { trueEnding = false }

    /** Seconds since the run began, for the summary. */
    val elapsed: Int get() = maxOf(0, (System.currentTimeMillis() / 1000.0 - run.startedAt).toInt())

    val isBossFloor get() = run.floor >= Challenges.bossFloor(run) && run.difficulty != Difficulty.ENDLESS
    val isChallenge get() = run.gauntletStage != null || run.dailyKey != null || run.weeklyKey != null || run.communityDungeon != null || run.lairRaid != null
    val canWander get() = run.floor < 9
    val canContinueJourney: Boolean get() {
        val i = GameData.dungeons.indexOf(run.dungeon)
        return i >= 0 && i < GameData.dungeons.size - 1
    }
    private val hour get() = LocalTime.now().hour

    // MARK: Exploring

    val pendingEvent: Encounters.Event? get() = run.pendingEvent?.let { Encounters.event(it, run) }

    /** The compass buttons: any direction leads to the next room. */
    fun move(dir: String) {
        if (phase == Phase.event) {
            pendingEvent?.let { Speech.announce("Choose what to do first. ${it.title}: " + it.choices.joinToString(" or ") + ".") }
            return
        }
        if (phase != Phase.exploring || hunterChoice) return
        if (run.stalker != null) { stalkerMove(dir); return }
        if (run.conductor != null) { conductorStep(); return }
        if (threeD) { Compass.entries.firstOrNull { it.name == dir }?.let { move3D(it); return } }
        if (!hunterMoves()) return
        movePrefix = "Moving $dir. "
        enterRoom()
        hunterAfterRoom()
    }

    // MARK: 3D Mode

    val threeD: Boolean get() = ThreeDMode.isOn(game.store)
    /** The way you last walked: the hunter follows from behind it. */
    private var lastMove: Compass? = null
    private var echoReadyAt = 0L

    /** moveRoom3D: walls stop you; a door into a new room is enterRoom(); a room you've cleared is just a room. */
    private fun move3D(d: Compass) {
        val r = run
        // Turned on mid-run: build this floor's rooms now.
        if (r.roomGraph == null) r.roomGraph = RoomGraph.generate(maxOf(1, r.floorRoomsNeeded - r.roomsOnFloor), dice)
        val g = r.roomGraph!!
        val step = g.move(d)
        if (step is RoomGraph.Step.Entered) g.ensureRooms(r.floorRoomsNeeded - r.roomsOnFloor - (if (step.firstVisit) 1 else 0), dice)
        when (step) {
            RoomGraph.Step.Wall -> {
                Spatial.wallBump(d)
                persist()
                Haptics.play(Haptics.Kind.WARNING)  // 12.9: you bump the wall
                Speech.announce("There is a wall to the ${d.name}. ${g.exitsText}" + g.wayToNewText, latest = true)
                Spatial.exitCues(g.here)
            }
            is RoomGraph.Step.Entered -> {
                Spatial.footsteps(d)
                lastMove = d
                if (!hunterMoves()) return
                if (step.firstVisit) {
                    movePrefix = "Moving ${d.name}. ${g.exitsText} "
                    enterRoom()
                } else {
                    persist()
                    roomText = "You are back in a room you already cleared." + g.wayToNewText
                    bump()
                    Speech.announce("Moving ${d.name}. You are back in a room you already cleared. ${g.exitsText}" + g.wayToNewText + takeHunterLine())
                }
                hunterAfterRoom()
                if (run.stalker == null && run.conductor == null && !run.inCombat) Spatial.exitCues(g.here)
            }
        }
    }

    /** Where you are and which ways are open, in 3D Mode. */
    val exitsText: String? get() = if (threeD) run.roomGraph?.let { it.exitsText + it.wayToNewText } else null

    /** echoLocate: a sonar pulse. Each direction answers by sound, then it's said. */
    fun echoLocate() {
        if (!threeD) { Speech.announce("Echo-location needs 3D Mode turned on in Settings, Beta Features."); return }
        if (phase != Phase.exploring || run.stalker != null || run.conductor != null) {
            Speech.announce("Echo-location only works while exploring, not during combat.")
            return
        }
        val now = android.os.SystemClock.uptimeMillis()
        if (now < echoReadyAt) return
        echoReadyAt = now + 1400
        val r = run
        if (r.roomGraph == null) r.roomGraph = RoomGraph.generate(maxOf(1, r.floorRoomsNeeded - r.roomsOnFloor), dice)
        val e = r.roomGraph!!.echo(RoomGraph.ahead(r))
        Spatial.echo(e)
        // Let the pulse play out before TalkBack talks over it.
        Speech.announce(e.summary, 1.3)
    }

    /** 12.0 Audio Map: the floor as sounds placed around you, then what it means. The first time, which sound is which. */
    fun audioMap() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now < echoReadyAt) return
        val m = AudioMap.build(run, Challenges.bossFloor(run), lastMove?.opposite ?: Compass.south)
        val length = m.cues.size * AudioMap.gap + 0.5
        echoReadyAt = now + (length * 1000).toLong()
        Spatial.audioMap(m)
        val first = game.store.getItem("swift_audio_map_heard") == null
        game.store.setItem("swift_audio_map_heard", "1")
        Speech.announce(m.summary + if (first) " " + AudioMap.legend else "", length)
    }

    /** An enemy's cry: from the doorway you came through in 3D Mode. */
    private fun enemyCue(r: Run, boss: Boolean) {
        val name = Soundtrack.enemyCue(r.dungeon, boss)
        if (threeD && r.roomGraph != null) Spatial.enemy(name, lastMove) else Sfx.cry(name)
    }

    fun enterRoom() {
        if (phase != Phase.exploring || run.stalker != null || run.conductor != null) return
        if (!threeD) Sfx.named("sfx-footstep")
        val r = run
        val d = dice
        // The Shadow World: the Darkness Swallower finds you before the room does.
        if (r.lairRaid == null && StalkerFloor.shouldStart(r, d)) { startStalker(); return }
        // 12.1: the Conductor's hall, in any dungeon.
        if (r.lairRaid == null && ConductorHall.shouldStart(r, isBossFloor, d)) { startConductor(); return }
        r.roomsOnFloor += 1
        r.totalRooms += 1
        r.searched = false
        r.sp = minOf(r.maxSp, r.sp + 2)
        BossRelics.roomHeal(r)?.let { add(it) }
        Subclasses.onRoom(r)?.let { add(it) }
        ClassTraits.onRoom(r)?.let { add(it) }
        roomTitle = Rooms.floorName(r.floor, r.dungeon)
        roomText = Rooms.description(r, d)
        val label = "Room ${r.roomsOnFloor} of ${r.floorRoomsNeeded}."
        var spoken = if (settings.verboseRooms) "$label $roomText" else label
        // The Medusa arc: while she's with you, her father may be in this room.
        if (Medusa.walksWithYou(r) && d.chance(Medusa.fatherChance(game.store))) {
            val line = Medusa.reunion(r, game.store)
            game.wallet.addGold(50)
            achievements.increment("medusaReunion")
            achievements.check()
            add(line)
            Sfx.named("sfx-unlock")
            spoken += " " + line
        }

        r.weather?.let { w ->
            if (w.roomHpLoss > 0) {
                r.hp = maxOf(1, r.hp - w.roomHpLoss)
                val line = "🌡️ ${w.name} — minus ${w.roomHpLoss} HP from the conditions."
                add(line); spoken += " $line"
            }
        }
        // 12.8: the Whispering Forest's corruption grows a little each room.
        if (WhisperingForest.here(r)) {
            val lines = WhisperingForest.corrupt(r, WhisperingForest.perRoom)
            lines.forEach { add(it) }
            if (lines.isNotEmpty()) {
                spoken += " " + lines.joinToString(" ")
                Sfx.named(if (r.forestCorruption >= 75) "sfx-sanity-critical" else "sfx-sanity-warning")
            }
            if (r.hp <= 0) { playerDied("the forest's corruption", spoken); return }
        }
        if ((r.sky?.poison ?: 0) > 0) {
            val lines = mutableListOf<String>()
            SkyRuins.tickPoison(r, false, lines)
            lines.forEach { add(it) }
            spoken += " " + lines.joinToString(" ")
        }
        if (r.poisonTurns > 0) {
            val lines = mutableListOf<String>()
            Combat.tickEffects(r, lines)
            lines.forEach { add(it) }
            spoken += " " + lines.joinToString(" ")
            if (r.isDead) { playerDied("poison", spoken); return }
        }

        // 12.6 Heist Mode: the Lair's rooms come in the order its owner set.
        if (r.lairRaid != null) { enterLairRoom(r, d, spoken); return }
        if (isBossFloor && r.roomsOnFloor >= r.floorRoomsNeeded && !r.guardianDone) {
            // An Elite Guardian blocks the way to the boss.
            val g = Combat.eliteGuardian(r, d)
            Combat.begin(r, g).forEach { add(it) }
            val msg = "⚡ ELITE GUARDIAN — ${g.name} stands between you and the final chamber. It is significantly stronger than its kin."
            add(msg)
            roomText = msg
            enemyCue(r, boss = false)
            spoken += " Elite Guardian encountered on floor ${r.floor}. ${g.name} blocks the path to the boss. HP: ${g.hp}. Defeat it to face the final boss."
            finish(Phase.fighting, spoken + thirdEye(r))
            return
        }
        if (isBossFloor && r.roomsOnFloor >= r.floorRoomsNeeded) {
            val boss = Combat.nextBoss(r, d)
            Combat.begin(r, boss).forEach { add(it) }
            Haptics.play(Haptics.Kind.BOSS)  // 12.9
            add("${boss.icon} ${boss.name} rises before you. ${boss.hp} HP.")
            enemyCue(r, boss = true)
            spoken += " ${boss.name} rises before you. ${boss.hp} HP." + previewBoss(boss) + thirdEye(r)
            finish(Phase.fighting, spoken)
            startBossTimer()
            return
        }

        // A wandering NPC (once a run) or Friday the 13th's Black Box.
        if (!isBossFloor) {
            val id = SpecialEncounters.npc(r, d) ?: SpecialEncounters.blackBox(r, d)
            val ev = id?.let { Encounters.event(it) }
            if (id != null && ev != null) {
                r.pendingEvent = id
                if (id == "black-box") Sfx.named("sfx-trap")
                add("$label ${ev.title} — ${ev.text}")
                finish(Phase.event, spoken + " ${ev.title}. ${ev.text} " + ev.choices.joinToString(" or ") + ".")
                return
            }
        }

        Encounters.plannedRoom(r)?.let { special ->
            roomTitle = "${special.icon} ${special.name}"
            roomText = special.desc
            val out = Encounters.enterSpecial(special, r, d, game.wallet, game.store)
            add("$label ${out.message}")
            val said = "$label ${special.name}. ${special.desc} ${out.message}"
            val enemy = out.enemy
            when {
                enemy != null -> {
                    Combat.begin(r, enemy).forEach { add(it) }
                    enemyCue(r, boss = false)
                    finish(Phase.fighting, said + " ${enemy.hp} HP." + thirdEye(r))
                }
                out.openShop && Impossible.noMerchant(r, r.floor) -> {
                    add("💀 Impossible: the merchant is gone before you reach them.")
                    finish(Phase.exploring, "$said Impossible: no merchant on floors 4 to 6.")
                }
                out.openShop -> {
                    shop = withMusicPlayer(Inventory.shopStock(r, d), r)
                    finish(Phase.shopping, "$said You have ${r.gold} gold.")
                }
                else -> {
                    if (out.item != null || out.gold > 0) Sfx.named("sfx-loot")
                    finishQuietRoom(said + questFound(r, out.item, out.gold))
                }
            }
            return
        }

        // 12.3: the Sky Ruins' killer plants and wind.
        SkyRuins.hazard(r, d)?.let { id ->
            Encounters.event(id)?.let { ev ->
                Sfx.named(if (id == "sky-gust" || id == "sky-edge") "sfx-wind-gust" else if (id == "sky-spore") "sfx-plant-hiss" else "sfx-vine-creak")
                r.pendingEvent = id
                add("$label ${ev.title} — ${ev.text}")
                finish(Phase.event, spoken + " ${ev.title}. ${ev.text} " + ev.choices.joinToString(" or ") + ".")
                return
            }
        }

        when (Rooms.next(r, d)) {
            Rooms.Outcome.fight -> fightRoom(r, label, spoken)
            Rooms.Outcome.loot -> {
                val find = Inventory.lootRoom(r, d, game.wallet)
                add("$label ${find.message}")
                if (find.mysteryCoin) game.addMysteryCoins(1)
                if (find.item != null || find.gold > 0) Sfx.named("sfx-loot")
                finishQuietRoom(spoken + " " + find.message + questFound(r, find.item, find.gold))
            }
            Rooms.Outcome.event -> {
                val ev = Encounters.rollEvent(r, d)
                if (ev != null) {
                    r.pendingEvent = ev.id
                    add("$label ${ev.title} — ${ev.text}")
                    finish(Phase.event, spoken + " Special event: ${ev.title}. ${ev.text} " + ev.choices.joinToString(" or ") + ".")
                    ShadowEvents.securityDirection(ev.id)?.let { startSecurityRoom(it) }
                } else {
                    add("$label $roomText")
                    finishQuietRoom(spoken)
                }
            }
        }
    }

    private fun fightRoom(r: Run, label: String, spoken0: String) {
        val d = dice
        var spoken = spoken0
        // The Hollow: the Weeping Child or the Weeping Mother instead of a fight.
        val hollow = HollowEvents.encounter(r, settings.classTraits, d)
        hollow.first?.let { line ->
            add("$label $line")
            achievements.increment("wepingChildSoothed")
            achievements.check()
            Sfx.named("sfx-unlock")
            finishQuietRoom("$spoken $line")
            return
        }
        hollow.second?.let { id ->
            Encounters.event(id)?.let { ev ->
                r.pendingEvent = id
                add("$label ${ev.title} — ${ev.text}")
                finish(Phase.event, spoken + " ${ev.title}. ${ev.text} " + ev.choices.joinToString(" or ") + ".")
                return
            }
        }
        SpecialEncounters.easterBunny(r, earnedSpirits, d)?.let { id ->
            Encounters.event(id)?.let { ev ->
                r.pendingEvent = id
                add("$label ${ev.title} — ${ev.text}")
                finish(Phase.event, spoken + " ${ev.title}. ${ev.text} " + ev.choices.joinToString(" or ") + ".")
                return
            }
        }
        // The Chimera: three parts, each its own target.
        Chimera.spawn(r, game.store, d)?.let { parts ->
            val name = Chimera.name(parts)
            Combat.beginAmbush(r, parts).forEach { add(it) }
            enemyCue(r, boss = true)
            val list = parts.joinToString(" ") { "${it.name}, ${it.hp} HP, ${it.desc ?: ""}" }
            add("$label $name appears!")
            finish(Phase.fighting, spoken + " $name appears! Three parts, each attacks on its own. $list Choose a part to target with the target buttons.")
            return
        }
        // 20% of fights from floor 3 are ambushes; every fight is on Ambush Day.
        if (r.floor >= 3 && (r.event == "ambushday" || d.chance(0.20))) {
            startAmbush(r, label)?.let { line ->
                finish(Phase.fighting, "$spoken $line")
                return
            }
        }
        val enemy = Combat.nextEnemy(r, d)
        ClassTraits.talksDown(r, enemy, d)?.let { line ->
            add("$label $line")
            finish(Phase.exploring, "$spoken $line")
            return
        }
        val opening = Combat.begin(r, enemy)
        if (enemy.isBoss) Haptics.play(Haptics.Kind.BOSS)  // 12.9
        opening.forEach { add(it) }
        enemyCue(r, boss = false)
        if (enemy.name == "The Music Box" && game.store.getItem("dd_mb_tutorial") != "1") {
            game.store.setItem("dd_mb_tutorial", "1")
            musicBoxTutorial = true
        }
        val ability = sentence(enemy.desc ?: "A powerful foe.")
        CommunityEnemies.announcement(enemy)?.let { stirs ->
            add("$label ${enemy.icon} $stirs ${enemy.hp} HP.")
            finish(Phase.fighting, spoken + " $stirs ${enemy.hp} HP." + thirdEye(r))
            return
        }
        add(if (enemy.isElite) "$label ★ ELITE: ${enemy.icon} ${enemy.name} — $ability ${enemy.hp} HP."
            else "$label ${enemy.icon} A ${enemy.name} attacks! ${enemy.hp} HP.")
        spoken += if (enemy.isElite) " Elite enemy! ${enemy.name}. $ability ${enemy.hp} HP." else " A ${enemy.name} attacks! ${enemy.hp} HP."
        spoken += thirdEye(r)
        if (NewFoes.isNew(enemy)) spoken += " " + opening.joinToString(" ")
        finish(Phase.fighting, spoken)
    }

    private fun startAmbush(r: Run, label: String): String? {
        val foes = Combat.ambushers(r, dice) ?: return null
        Combat.beginAmbush(r, foes).forEach { add(it) }
        enemyCue(r, boss = false)
        val names = foes.joinToString(", ") { "${it.name} (${it.hp} HP)" }
        val line = "$label Ambush! ${foes.size} enemies attack: $names. Use the target buttons to choose who to hit."
        add("⚔ $line")
        return line
    }

    fun chooseEvent(choice: Int) {
        if (phase != Phase.event || run.echo != null) return
        val r = run
        val d = dice
        val levelBefore = r.level
        val talkedToJulio = r.pendingEvent == "julio" && choice == 0
        if (talkedToJulio) achievements.record(GameEvent.JulioMet)
        val studied = r.pendingEvent == "inscription" && choice == 0 && r.dungeon == "The Sunken Archives"
        val echoBefore = r.echo
        val out = Encounters.choose(choice, r, d, game.wallet, achievements.stat("julioFound").toInt(), game.store)
        if (studied && !out.retry) quest(r, "fragment")
        var pageLine = ""
        if (studied && !out.retry) SunkenPages.next(game.store)?.let { (page, n) ->
            add("📜 ${page.name} ($n of ${SunkenPages.all.size}): ${page.text}")
            pageLine = " Among the inscriptions you find a page: ${page.name}. ${page.text}"
        }
        if (out.retry) {
            // A requirement wasn't met: nothing happened, choose again.
            Speech.announce(out.message)
            return
        }
        add(out.message)
        Sfx.named("sfx-confirm")
        // 12.5: a gift left at another player's grave goes to them.
        out.graveGift?.let {
            Cloud.sendGraveGift(game, it)
            Sfx.play(R.raw.sfx_unlock)
        }
        // 12.5: an event with a second step (choosing what to leave at a grave).
        r.pendingEvent?.let { id ->
            Encounters.event(id, r)?.let { next ->
                add("${next.title} — ${next.text}")
                finish(Phase.event, out.message + " ${next.title}. ${next.text} " + next.choices.joinToString(" or ") + ".")
                return
            }
        }
        // 12.5: the Echo Chamber begins: its own panel plays the notes.
        if (r.echo != null && echoBefore == null) {
            finish(Phase.event, out.message + " Press Play the notes when you're ready. Headphones help: each note comes from its own side.")
            return
        }
        out.spirit?.let { if (it !in earnedSpirits) { earnSpirit(it); Sfx.named("sfx-unlock") } }
        var fragLine = ""
        if (talkedToJulio) JulioFragments.collect(game.store, d)?.let { jf ->
            fragLine = " Julio hands you something as you talk. ${jf.fragment.text} You have ${jf.count} of ${JulioFragments.all.size} of his fragments."
            add("🏷️ Julio fragment: ${jf.fragment.text} (${jf.count} of ${JulioFragments.all.size})")
            if (jf.storyUnlocked) {
                fragLine += " That's all of them. Julio's story is unlocked in the Chronicles Library."
                add("📖 Julio's story is unlocked in the Chronicles Library.")
                achievements.increment("julioStoryUnlocked")
                achievements.check()
            }
        }
        out.stat?.let { achievements.increment(it); achievements.check(); Sfx.named("sfx-unlock") }
        out.music?.let { playOnce(it) }
        if (r.level > levelBefore) leveledUp(r)
        if (out.playerDied) { Sfx.named("sfx-hurt"); playerDied(r.lairRaid?.let { "a trap in ${it.owner}'s Lair" } ?: "a mimic", out.message); return }
        out.enemy?.let { enemy ->
            Combat.begin(r, enemy).forEach { add(it) }
            enemyCue(r, boss = false)
            finish(Phase.fighting, out.message + " ${enemy.name}, ${enemy.hp} HP." + thirdEye(r))
            return
        }
        if (out.skyFall) {
            Sfx.named("sfx-fall")
            Speech.announce(out.message)
            phase = Phase.floorCleared
            descend()
            return
        }
        if (out.skyCarried) {
            Sfx.named("sfx-wings-glide")
            Speech.announce(out.message)
            phase = Phase.exploring
            enterRoom()
            return
        }
        if (out.item != null || out.gold > 0) Sfx.named("sfx-loot")
        finishQuietRoom(out.message + fragLine + pageLine + questFound(r, out.item, out.gold))
    }

    /** Third Eye (Coin Shop): the enemy's exact HP, attack and special ability before the fight. */
    private fun thirdEye(r: Run): String {
        val e = r.enemy
        if (!r.has("cu-third-eye") || e == null) return ""
        val special = GameContent.shared.enemySpecials[e.name]?.let { ". ${it.name}" } ?: ""
        val line = "Third Eye. ${e.name}. ${e.hp} HP. Attack ${e.atk.first} to ${e.atk.last}$special."
        add("👁 $line")
        return " $line"
    }

    // MARK: Daily quest

    private fun quest(r: Run, type: String, amount: Int = 1) = questDone(r, game.dailyQuests.report(type, amount))

    private fun questDone(r: Run, done: DailyQuest?): String {
        val q = done ?: return ""
        DailyQuests.payReward(q, r, game.wallet)
        achievements.record(GameEvent.DailyQuestCompleted)
        Sfx.named("sfx-unlock")
        val msg = "Daily quest complete! ${q.desc} Reward: ${q.reward}!"
        add("✦ $msg")
        return " $msg"
    }

    private fun questFound(r: Run, item: Item?, gold: Int): String {
        var said = ""
        if (item != null && item.type != "gem") said += quest(r, "loot")
        if (gold > 0) said += quest(r, "gold", gold)
        return said
    }

    private fun floorCompleteLine(r: Run): String {
        val f = r.floorStats
        return "Floor ${r.floor} complete. Kills: ${f.kills}. Best hit: ${f.bestHit}. Gold earned: ${maxOf(0, r.gold - f.goldStart)}. Choose to descend or wander."
    }

    private fun floorDone(r: Run) {
        achievements.record(GameEvent.FloorCleared(r.hp >= r.hpAtFloorStart))
    }

    private fun finishQuietRoom(spoken: String) {
        val r = run
        if (r.roomsOnFloor >= r.floorRoomsNeeded) {
            floorDone(r)
            add("Floor ${r.floor} complete.")
            finish(Phase.floorCleared, spoken + " " + floorCompleteLine(r))
        } else finish(Phase.exploring, spoken)
    }

    fun search() {
        if (phase != Phase.exploring && phase != Phase.floorCleared) return
        val r = run
        val fresh = !r.searched
        Sfx.named("sfx-search")
        if (fresh) familiarBond(1)
        val find = Inventory.search(r, dice, game.wallet)
        add(find.message)
        if (find.trap != null && find.trap != "avoided") Sfx.named("sfx-trap")
        else if (find.item != null || find.gold > 0) Sfx.named("sfx-loot")
        var q = if (find.playerDied) "" else questFound(r, find.item, find.gold)
        if (fresh && !find.playerDied) q += searchDrops(r)
        if (find.playerDied) { playerDied(find.trap ?: "a trap", find.message); return }
        persist()
        bump()
        Speech.announce(find.message + q)
    }

    private fun searchDrops(r: Run): String {
        var said = ""
        Drops.rollEnchanter(r, dice)?.let {
            game.globalInventory.add(it)
            add("✨ Enchanter dropped! Use at the Blacksmith to upgrade for free.")
            Sfx.named("sfx-loot")
            said += " Enchanter found! Rare crystal — grants 3 free weapon upgrades at the Blacksmith."
        }
        Drops.spiritOrb(earnedSpirits, dice)?.let { sp ->
            earnSpirit(sp.id)
            add("✨ Spirit Orb Found! You discovered ${sp.icon} ${sp.name}. Activate it from Spirits.")
            Sfx.named("sfx-unlock")
            said += " Spirit Orb found! ${sp.name} has been added to your spirits."
        }
        return said
    }

    // MARK: Fighting

    fun act(action: PlayerAction, bomb: Boolean = false) {
        if (phase != Phase.fighting || riddle != null || rhythm != null || medusaChoice) return
        if (action == PlayerAction.defend && RunModifiers.noDefend(run)) { Speech.announce("Cannot defend in Berserk Mode."); return }
        if (action == PlayerAction.flee && !ClassTraits.canFlee(run)) {
            add("No Retreat — Berserkers cannot flee.")
            Speech.announce("No Retreat. Berserkers do not run.")
            return
        }
        if (run.enemy?.let { TimeDescender.isClock(it) } == true) { clockHit(action); return }
        val r = run
        val options = Combat.Options(settings.classTraits)
        val result = if (bomb) Combat.throwBomb(r, dice, options) else Combat.takeTurn(r, action, dice, options)
        if (!result.acted) return
        if (r.fight.stolenGold > 0) {
            game.wallet.spendGold(minOf(game.wallet.gold, r.fight.stolenGold))
            r.fight.stolenGold = 0
        }
        track(r, result)
        // 12.9: you feel the fight: your hits, a critical, being hurt, and a heartbeat when you're low.
        when {
            (result.enemyDamage ?: 0) > 0 && r.hp in 1..(r.maxHp / 4) -> Haptics.play(Haptics.Kind.HEARTBEAT)
            (result.enemyDamage ?: 0) > 0 -> Haptics.play(Haptics.Kind.HURT)
            result.crit -> Haptics.play(Haptics.Kind.CRIT)
            action != PlayerAction.defend && action != PlayerAction.flee -> Haptics.play(Haptics.Kind.HIT)
        }
        when {
            bomb -> Sfx.named("sfx-heavy-hit")
            action == PlayerAction.attack -> Sfx.named(if (result.crit) "sfx-crit" else "sfx-attack")
            action == PlayerAction.heavy -> Sfx.named(if (result.missed) "sfx-heavy-miss" else "sfx-heavy-hit")
            action == PlayerAction.defend -> Sfx.named("sfx-select")
        }
        if ((result.enemyDamage ?: 0) > 0) Sfx.named("sfx-hurt")
        result.log.forEach { add(it) }
        var spoken = result.log.firstOrNull() ?: ""
        spoken += rewardFallen(result.alsoDefeated, r)
        if (result.bossPhaseMessage != null) spoken = result.log.joinToString(" ")
        var questLine = ""
        if (result.crit) { questLine += quest(r, "crits"); achievements.trackGlobal("totalCrits") }
        if ((result.enemyDamage ?: 0) > 0 && r.hp in 1..10) questLine += quest(r, "survive")
        spoken += questLine
        if (afterTurn(result, spoken)) return
        result.announcement?.let { if (result.bossPhaseMessage == null) spoken += " $it" }
        if (NewFoes.isNew(r.enemy)) { /* listening enemies always speak */ }
        else if (!settings.combatAnnouncements && result.bossPhaseMessage == null) spoken = questLine
        else if (settings.briefCombat && result.bossPhaseMessage == null) spoken = brief(action, result, r) + questLine
        val q = if (action == PlayerAction.attack || action == PlayerAction.heavy) BossRiddles.roll(r, dice) else null
        finish(Phase.fighting, spoken)
        checkBossTimer()
        q?.let { ask(it) }
    }

    /** Fled, enemy fled, enemy died or you died. True when the turn's outcome was handled. */
    private fun afterTurn(result: TurnResult, spoken: String): Boolean {
        val r = run
        when {
            result.fled -> {
                finish(if (r.roomsOnFloor >= r.floorRoomsNeeded) Phase.floorCleared else Phase.exploring, result.announcement ?: "You fled.")
            }
            result.enemyFled -> enemyFled(result, spoken)
            result.enemyDied && (result.defeated ?: r.enemy) != null -> enemyDefeated(result.defeated ?: r.enemy!!, spoken, result)
            result.playerDied -> playerDied(r.enemy?.name ?: "the dungeon", spoken)
            else -> return false
        }
        return true
    }

    fun target(index: Int) {
        if (phase != Phase.fighting) return
        val r = run
        if (index !in r.foes.indices) return
        Combat.retarget(r, index)
        bump()
        persist()
        r.enemy?.let { Speech.announce("Targeting ${it.name}, ${it.hp} HP.") }
    }

    /** Gold, XP and the bestiary for ambushers that fell on their own turn. */
    private fun rewardFallen(fallen: List<Enemy>, r: Run): String {
        var said = ""
        for (e in fallen) {
            val reward = Progression.rewardKill(r, e, dice, game.wallet)
            if (reward.mysteryCoins > 0) game.addMysteryCoins(reward.mysteryCoins)
            add(reward.message)
            said += " " + reward.message
            achievements.record(GameEvent.EnemyKilled(e, r))
            game.recordBestiaryKill(e.name)
            if (reward.levelsGained > 0) { levelUp = r.level; Haptics.play(Haptics.Kind.SUCCESS); achievements.record(GameEvent.LevelReached(r.level)) }
            said += bountyKill(e, r)
            said += craftingDrops(e, r)
        }
        return said
    }

    /** Forge materials and alchemy ingredients from a kill. */
    private fun craftingDrops(e: Enemy, r: Run): String {
        var said = ""
        Drops.rollEnchanter(r, dice)?.let {
            game.globalInventory.add(it)
            add("✨ Enchanter dropped! Use at the Blacksmith to upgrade for free.")
            said += " Enchanter found!"
        }
        if (Drops.firework(r, dice)) {
            add("🎆 A Firework dropped from the enemy!")
            said += " Firework found. Use it in combat for massive damage."
        }
        WeaponForge.drop(r.floor, game.store, dice)?.let { m ->
            add("📦 Material dropped: ${m.icon} ${m.name}!")
            said += " Forge material: ${m.name}."
        }
        Alchemy.drop(e, game.store, dice)?.let { i ->
            add("🧪 Found: ${i.icon} ${i.name} (Alchemy ingredient)")
            said += " Alchemy ingredient: ${i.name}."
        }
        return said
    }

    private fun enemyDefeated(e: Enemy, spoken: String, result: TurnResult? = null) {
        GunBelt.killed()
        if (Hunter.isHunter(e)) { hunterSlain(spoken); return }
        result?.rubiesGained?.let { if (it > 0) game.wallet.addRubies(it) }
        DamageTypes.remember(run, game.store)
        result?.achievements?.takeIf { it.isNotEmpty() }?.let { list -> list.forEach { achievements.increment(it) }; achievements.check() }
        // Medusa falls: raise the shield or lower it.
        if (Medusa.isMedusa(e) && !medusaResolved) {
            medusaChoice = true
            persist()
            bump()
            Speech.announce("$spoken Medusa is defeated. You have a choice. Raise the shield and end it. Or lower the shield and wait. What do you do?", 0.6)
            return
        }
        medusaResolved = false
        familiarBond(2)
        val r = run
        Familiar.afterWin(r, Familiar.load(game.store))?.let { (line, gold) ->
            if (gold > 0) game.wallet.addGold(gold)
            add(line)
            Speech.announce(line, 2.6)
        }
        if (TimeDescender.isDescender(e)) {
            if (TimeDescender.isClock(e)) clockVictory(spoken) else startClock(spoken)
            return
        }
        val reward = Progression.rewardKill(r, e, dice, game.wallet)
        add(reward.message)
        var dropLine = ""
        r.weather?.let { w ->
            if (w.hpPerKill > 0 && r.hp < r.maxHp) {
                r.hp = minOf(r.maxHp, r.hp + w.hpPerKill)
                add("${w.icon} ${w.name} — plus ${w.hpPerKill} HP from the kill.")
            }
        }
        HollowEvents.onKill(e, r)?.let { line ->
            add(line); dropLine += " $line"
            achievements.increment("musicBoxDefeated")
        }
        Inventory.equipmentDrop(r, dice)?.let { drop ->
            add("🎁 Found: ${drop.icon} ${drop.name} Level ${drop.level ?: 1}! Check inventory.")
            dropLine = " Item found. ${drop.name} Level ${drop.level ?: 1}. Open inventory to equip it."
        }
        dropLine += craftingDrops(e, r)
        Spells.drop(r, dice)?.let { scroll ->
            val rarity = scroll.extra["rarity"].asString() ?: "common"
            add("📜 ${scroll.name} dropped! [${rarity.uppercase()}]")
            Sfx.named("sfx-loot")
            dropLine += " Spell scroll dropped! ${scroll.name}. $rarity rarity. Check your inventory."
        }
        achievements.record(GameEvent.EnemyKilled(e, r))
        if (reward.gold > 0) achievements.trackGlobal("totalGold", reward.gold.toDouble())
        game.checkLegends(r)
        game.recordBestiaryKill(e.name)?.let { milestone ->
            Sfx.play(R.raw.sfx_unlock)
            add("✦ $milestone")
            dropLine += " $milestone"
        }
        if (reward.levelsGained > 0) achievements.record(GameEvent.LevelReached(r.level))
        dropLine += bountyKill(e, r)
        var said = "$spoken ${reward.message}$dropLine"
        HighScore.add("enemy_kills", 10, game.store)
        if (e.isElite) HighScore.add("elite_kills", 150, game.store)
        // 12.8: a boss dies with its dungeon's own sound.
        Sfx.stopCry()
        Sfx.named(if (e.isBoss) Soundtrack.bossDeath(r.dungeon) else "sfx-enemy-die")
        if (e.isBoss) { HighScore.add("boss_kills", 500, game.store); HighScore.add("dungeon_clears", 1000, game.store) }
        said += quest(r, "kills")
        if (e.isElite) said += quest(r, "elite")
        if (reward.gold > 0) said += quest(r, "gold", reward.gold)
        if (r.fight.damageTaken == 0) said += quest(r, "nodmg")
        if (e.isBoss) journal("Defeated ${e.name} — the dungeon boss falls. Gold: ${r.gold}. Enemies slain: ${r.kills}.")
        else if (r.kills % 5 == 0) journal("Reached ${r.kills} kills. Still standing. HP: ${r.hp}/${r.maxHp}.")
        if (e.isBoss) {
            said += quest(r, "boss")
            if (r.dungeon == "The Hollow") said += quest(r, "hollow")
            BossRelics.drop(r)?.let { relic ->
                add("🏆 ${relic.icon} Boss drops: ${relic.name}! ${relic.desc}")
                Sfx.named("sfx-unlock")
                said += " Boss relic acquired! ${relic.name}. ${relic.desc}"
            }
        }
        if (reward.levelsGained > 0) said += leveledUp(r)
        // Spirit on-kill effects, and the chance of an elite spirit.
        val spiritLines = mutableListOf<String>()
        val found = Spirits.kill(r, dice, spiritLines)
        if (found > 0) game.wallet.addGold(found)
        spiritLines.forEach { add(it) }
        CustomSpirits.killDrop(game.store, dice)?.let { frag ->
            add(frag)
            val n = CustomSpirits.fragments(game.store)
            if (n == 1 || n == CustomSpirits.COST) said += " $frag"
        }
        Events.awardOnKill(r, game.store, dice)?.let { cur ->
            add("${cur.icon} +1 ${cur.name}")
            said += " Plus one ${cur.name}."
        }
        if (e.isElite) Spirits.eliteReward(earnedSpirits, dice)?.let { sp ->
            earnSpirit(sp.id)
            Sfx.named("sfx-unlock")
            add("★ Elite Spirit: ${sp.icon} ${sp.name} unlocked! ${sp.ability}")
            said += " Elite Spirit unlocked! ${sp.name} has joined you. ${sp.ability}"
        }
        r.floorStats.kills += 1
        // An ambush fights on: the core already brought the next enemy up.
        if (result != null && result.ambushContinues) {
            if (result.playerDied) { playerDied(r.enemy?.name ?: "the ambush", said); return }
            finish(Phase.fighting, said + " " + (result.announcement ?: ""))
            return
        }
        if (e.isBoss) r.foes = r.foes.filterNot { it.flag("bossMinion") }
        if (r.foes.isNotEmpty()) {
            r.enemy = r.foes.first()
            r.foes = r.foes.drop(1)
            r.inCombat = true
            finish(Phase.fighting, said + " ${r.enemy?.name ?: "The next enemy"} steps up.")
            return
        }
        r.enemy = null
        r.inCombat = false
        if (Chimera.isPart(e)) {
            val corrupted = e.flag("corrupted")
            val levels = r.level
            val (g, xp) = Chimera.victory(r, corrupted, dice)
            game.wallet.addGold(g)
            Progression.gainXP(r, xp)
            achievements.increment("chimeraKills")
            game.recordBestiaryKill(if (corrupted) "The Corrupted Chimera" else "The Chimera")
            achievements.check()
            val line = "🐉 ${if (corrupted) "The Corrupted Chimera" else "The Chimera"} collapses. All parts destroyed. +$g gold and $xp XP."
            Sfx.named("sfx-victory")
            add(line); said += " $line"
            if (r.level > levels) { levelUp = r.level; if (r.skillChoices.isEmpty()) Skills.offer(r, dice) }
        }
        // Killing an enemy is a turn passed: the hunter comes closer.
        if (r.hunter != null && !hunterMoves(said)) return
        // The Elite Guardian falls: the gauntlet's waves come next, then the chamber opens.
        if (e.flag("guardian")) {
            r.preBossWaves = PreBossGauntlet.waves(dice)
            r.preBossDone = 0
            val n = r.preBossWaves
            said += " ⚔ The path to the final chamber is blocked. $n wave${if (n > 1) "s" else ""} of minions stand between you and the boss."
            Sfx.named("sfx-stairs")
            nextPreBossWave(r, said)
            return
        }
        if (e.number("preBossWave") != null) {
            r.preBossDone += 1
            if (r.preBossDone < r.preBossWaves) {
                val left = r.preBossWaves - r.preBossDone
                nextPreBossWave(r, said + " ✅ Wave ${r.preBossDone} cleared! $left wave${if (left > 1) "s" else ""} remaining.")
                return
            }
            said += " 💀 The minions are defeated. The final chamber opens. The boss awaits."
            Sfx.named("sfx-victory")
        }
        when {
            e.flag("lairMonster") -> {
                Lair.monsterBeaten(r)
                val left = r.lairRaid?.roomsLeft ?: 1
                finish(Phase.exploring, said + if (left <= 1) " The way to the vault is open."
                    else " ${left - 1} room${if (left == 2) "" else "s"} stand${if (left == 2) "s" else ""} between you and the vault.")
            }
            e.flag("guardian") || e.number("preBossWave") != null -> {
                r.guardianDone = true
                finish(Phase.exploring, "$said The final chamber is open.")
            }
            DDDI.isOverseer(e) -> {
                val gold = DDDI.defeated(r, dice)
                game.wallet.addGold(gold)
                add("⚖ " + DDDI.victoryLine)
                add("✦ +$gold gold · +10 max HP · +10 max SP")
                Sfx.named("sfx-victory")
                finish(Phase.exploring, "$said ${DDDI.victoryLine} Reward: $gold gold, plus 10 max HP and 10 max SP. The dungeon's real boss still waits.")
            }
            e.isBoss -> {
                add("${e.name} staggers. Falls to one knee. The dungeon shakes. And then — silence. ${e.name} is defeated.")
                victory("$said ${e.name} is defeated.")
            }
            r.roomsOnFloor >= r.floorRoomsNeeded -> {
                add("Floor ${r.floor} complete.")
                floorDone(r)
                finish(Phase.floorCleared, said + " " + floorCompleteLine(r))
            }
            else -> finish(Phase.exploring, said)
        }
    }

    // MARK: Heist Mode (12.6)

    /** The name raiders are known by in a Lair's report. */
    private val raiderName: String get() = GlobalChat(game.store, game.chatBackend).username ?: run.name

    /** The next room of a Lair: one of its monsters, a trap, an event, the puzzle, or the vault. */
    private fun enterLairRoom(r: Run, d: Dice, spoken0: String) {
        val room = Lair.enter(r, d) ?: return
        val raid = r.lairRaid ?: return
        roomTitle = "🏰 ${raid.lairName}"
        val label = "Room ${minOf(raid.index, raid.steps.size)} of ${raid.steps.size}."
        // What the room said before (its look, weather, poison), without the usual room count.
        val before = spoken0.replaceFirst(Regex("^Room \\d+ of \\d+\\.\\s*"), "").trim().let { if (it.isEmpty()) "" else " $it" }
        when (room) {
            is Lair.Room.Fight -> {
                val e = room.enemy
                Combat.begin(r, e).forEach { add(it) }
                if (e.isBoss) Haptics.play(Haptics.Kind.BOSS)
                enemyCue(r, boss = e.isBoss)
                val what = if (e.isBoss) "${raid.owner}'s boss, ${e.name}, guards the vault" else "${raid.owner}'s ${e.name} guards this room"
                add("$label ${e.icon} $what! ${e.hp} HP.")
                roomText = e.desc ?: ""
                finish(Phase.fighting, "$label$before $what! ${e.hp} HP." + thirdEye(r))
            }
            is Lair.Room.Event -> {
                r.pendingEvent = room.id
                val ev = Encounters.event(room.id, r)
                if (ev == null) { r.pendingEvent = null; finishQuietRoom("$label The room is empty."); return }
                roomText = ev.text
                add("$label ${ev.title} — ${ev.text}")
                if (room.id == Lair.trapEventId) { Sfx.named("sfx-trap"); Haptics.play(Haptics.Kind.WARNING) }
                finish(Phase.event, "$label$before ${ev.title}. ${ev.text} " + ev.choices.joinToString(" or ") + ".")
            }
            is Lair.Room.Vault -> lairVault(room.gold)
        }
    }

    /** The vault: the gold, the entry fee back, and a report for the owner. */
    private fun lairVault(gold: Int) {
        val raid = run.lairRaid ?: return
        game.wallet.addGold(gold + Lair.entryFee)
        val s = Lair.load(game.store)
        s.raidsWon += 1
        s.goldStolen += gold
        Lair.save(s, game.store)
        LairStore.report(game, raid, raiderName, true, null)
        achievements.trackGlobal("lairRaidsWon")
        phase = Phase.victory
        game.clearRun(characterIndex)
        stopHeartbeat()
        Sfx.named("sfx-victory")
        roomTitle = "💰 The Vault"
        val jammed = if (raid.jammed) " The lock was jammed, so you only got half." else ""
        val line = "You crack ${raid.owner}'s vault and take $gold gold!$jammed Your ${Lair.entryFee} gold entry fee comes back too. " +
            "${raid.owner} gets a shield for ${Lair.shieldHours.toInt()} hours."
        roomText = line
        add("💰 $line")
        bump()
        Speech.announce("The vault! $line Return to Heists when you're ready.", 0.6)
    }

    /** Fell in a Lair: the entry fee stays in its vault. Nothing else is lost. */
    private fun lairFallen(killedBy: String, spoken: String) {
        val raid = run.lairRaid ?: return
        val s = Lair.load(game.store)
        s.raidsLost += 1
        Lair.save(s, game.store)
        LairStore.report(game, raid, raiderName, false, killedBy)
        killer = killedBy
        phase = Phase.defeat
        game.clearRun(characterIndex)
        stopHeartbeat()
        val line = "You fell in ${raid.owner}'s Lair to $killedBy. Your ${Lair.entryFee} gold entry fee stays in their vault. " +
            "Your character is fine: a heist never costs you a life, a level or your gold."
        deathLine = line
        add("💀 $line")
        bump()
        Speech.announce("$spoken $line", 0.6)
    }

    private fun nextPreBossWave(r: Run, said: String) {
        val m = PreBossGauntlet.minion(r, r.preBossDone + 1, r.preBossWaves, dice)
        if (m == null) {
            r.guardianDone = true
            finish(Phase.exploring, "$said The final chamber is open.")
            return
        }
        Combat.begin(r, m).forEach { add(it) }
        Sfx.named("sfx-attack")
        add("⚔ Wave ${r.preBossDone + 1} of ${r.preBossWaves}: ${m.name}, ${m.hp} HP.")
        finish(Phase.fighting, "$said Wave ${r.preBossDone + 1} of ${r.preBossWaves}. ${m.name}, ${m.hp} HP.")
    }

    /** A level-up's lines, and the skill offer. Returns what to say. */
    private fun leveledUp(r: Run): String {
        Sfx.named("sfx-levelup")
        add("Level up! You are now level ${r.level}. You have ${r.levelPoints} level points to spend.")
        if (r.level >= r.levelCap) add(if (r.levelCap >= 50) "⭐ Level ${r.level} is the highest level. Prestige to start over at level 1 for a permanent star." else "⭐ Level ${r.level} is the highest level for this run.")
        if (r.skillChoices.isEmpty()) Skills.offer(r, dice)
        levelUp = r.level
        return " Level up! You are now level ${r.level}. You have ${r.levelPoints} Level Points. Spend them to increase your stats. Unspent points carry over."
    }

    private fun enemyFled(result: TurnResult, spoken: String) {
        val r = run
        r.gold += result.goldGained
        game.wallet.addGold(result.goldGained)
        val msg = (result.log.lastOrNull() ?: "") + quest(r, "gold", result.goldGained)
        val done = r.roomsOnFloor >= r.floorRoomsNeeded
        if (done) floorDone(r)
        finish(if (done) Phase.floorCleared else Phase.exploring, "$spoken $msg" + if (done) " " + floorCompleteLine(r) else "")
    }

    private fun playerDied(cause: String, spoken0: String) {
        val r = run
        val killedBy = if (Sanity.active(r) && Sanity.value(r) <= 0) Sanity.killedBy else cause
        val outcome = Progression.handleDeath(r)
        if (outcome != Progression.DeathOutcome.GearSaved && outcome != Progression.DeathOutcome.Phoenix) {
            journal("Fell to $killedBy on floor ${r.floor}.")
        }
        var spoken = spoken0
        if (outcome == Progression.DeathOutcome.RunOver && r.bargainStrike > 0) {
            val name = r.enemy?.name ?: "the enemy"
            add("⚰️ Death's Bargain — final strike for ${r.bargainStrike} damage!")
            spoken += " Death's Bargain activates! Final strike — ${r.bargainStrike} damage to $name!"
            r.enemy?.takeIf { it.isDead }?.let { e ->
                add("${e.name} falls with you.")
                spoken += " ${e.name} falls with you."
                game.recordBestiaryKill(e.name)
                r.kills += 1
                achievements.record(GameEvent.EnemyKilled(e, r))
            }
            r.bargainStrike = 0
        }
        achievements.record(GameEvent.Died)
        Sfx.stopCry()
        Sfx.named(if (outcome == Progression.DeathOutcome.RunOver) "sfx-gameover" else "sfx-death")
        val stay = { if (r.enemy != null) r.inCombat = true; if (r.inCombat) Phase.fighting else Phase.exploring }
        val walkOn = { if (r.roomsOnFloor >= r.floorRoomsNeeded) Phase.floorCleared else Phase.exploring }
        when (outcome) {
            Progression.DeathOutcome.Crown -> {
                val msg = "Malachar's Crown Fragment shines — death is refused! You survive at 20% HP. The relic is spent for this run."
                add("👑 $msg"); finish(stay(), "$spoken $msg")
            }
            Progression.DeathOutcome.GearSaved -> {
                val what = if (r.equippedWeapon?.rarityEffect == "undying") "Your Undying blade" else "Your Sanctuary armor"
                val msg = "$what refuses death — you survive at 1 HP! It won't save you again on this floor."
                add("💜 $msg"); finish(stay(), "$spoken $msg")
            }
            Progression.DeathOutcome.Resurrected -> {
                val msg = "Resurrection! You rise again with 50 percent HP."
                add("✨ $msg"); finish(stay(), "$spoken $msg")
            }
            Progression.DeathOutcome.Phoenix -> {
                val msg = "The Phoenix Feather ignites! You rise again at 30 percent HP. The feather crumbles to ash."
                add("🔥 $msg"); finish(stay(), "$spoken $msg")
            }
            Progression.DeathOutcome.SecondWind -> {
                add("💨 Second Wind! You cling to life with 1 HP. The upgrade has been consumed.")
                finish(walkOn(), "$spoken Second Wind activated! You survived with 1 HP. This can only happen once per run.")
            }
            is Progression.DeathOutcome.Revived -> {
                val left = outcome.livesLeft
                val msg = "You died. $left ${if (left == 1) "life" else "lives"} remaining. Restored to 40 percent health."
                add(msg); finish(walkOn(), "$spoken $msg")
            }
            Progression.DeathOutcome.RunOver -> {
                val penalty = BossRetry.offer(r)
                if (penalty != null) {
                    val boss = r.enemy?.name ?: "the boss"
                    bossRetry = BossRetryOffer(penalty, boss, killedBy, spoken)
                    bump()
                    Speech.announce("$spoken You fell before $boss. Retry with half your HP for $penalty gold, or accept defeat.", 0.8)
                    return
                }
                runOver(killedBy, spoken)
            }
        }
    }

    fun acceptBossRetry(yes: Boolean) {
        val offer = bossRetry ?: return
        bossRetry = null
        if (!yes) { runOver(offer.killedBy, ""); return }
        val r = run
        val lost = BossRetry.retry(r, game.wallet)
        add("⚔ Boss Retry — ${offer.boss} resets. You fight on with ${r.hp} HP. $lost gold lost.")
        finish(Phase.fighting, "Retrying the boss. ${offer.boss} is at full strength. You have ${r.hp} of ${r.maxHp} HP. $lost gold lost.")
    }

    /** All lives gone, or the character itself in Hardcore. */
    private fun runOver(killedBy: String, spoken: String) {
        val r = run
        if (r.lairRaid != null) { lairFallen(killedBy, spoken); return }
        medusaStillLooking(r)
        weeklyDone(r, cleared = false)
        var penalty = ""
        if (!isChallenge) {
            val lost = DeathPenalty.apply(r, game.wallet)
            if (lost > 0) { penalty = DeathPenalty.line(lost, Home.safe(game.store)); add(penalty) }
        }
        if (Home.makeSkillOrbs(r.name, game.store) > 0) {
            add("✨ Skill Orbs created from ${r.name}'s upgraded skills. Use them at your Home with a new ${r.cls}.")
        }
        killer = killedBy
        deathLine = UIText.shared.deathLine(killedBy, r.floor, r.dungeon, dice)
        add("💀 $deathLine")
        if (r.hardcore) {
            phase = Phase.defeat
            game.deleteCharacter(characterIndex)
            characterGone = true
            val msg = "💀 HARDCORE — ${r.name} has fallen. This character is gone forever. There are no second chances in Hardcore Mode."
            add(msg)
            bump()
            Speech.announce("$spoken $deathLine $msg" + if (penalty.isEmpty()) "" else " $penalty", 0.6)
            return
        }
        phase = Phase.defeat
        add("Defeated. All lives lost. ${r.name} fell on floor ${r.floor}.")
        val floor = r.floor
        game.updateCharacter(characterIndex) {
            it.logDeath(floor, killedBy, r)
            it.floor = 1
            // Classic runs start over at level 1; Legacy keeps the level, its dungeon tier goes back to 1.
            if (it.runMode == "legacy") it.dungeonTier = 1 else it.persistLevel = 1
        }
        game.recordDeath(r, killedBy)
        game.clearRun(characterIndex)
        bump()
        Speech.announce("$spoken " + (if (penalty.isEmpty()) "" else "$penalty ") +
            "$deathLine ${r.name}, ${r.race} ${r.cls}. Slain by $killedBy on floor ${r.floor}. Defeated. ${r.kills} enemies slain.", 0.6)
    }

    private fun victory(spoken: String) {
        familiarBond(15)
        val r = run
        medusaStillLooking(r)
        r.gauntletStage?.let { stage ->
            if (stage + 1 < Challenges.gauntlet.size) { gauntletNext(stage + 1, spoken); return }
        }
        phase = Phase.victory
        if (Spirits.awake(r)?.let { it.rarity != "starter" } == true) quest(r, "rarespirit")
        achievements.record(GameEvent.RunWon(r, r.diedThisRun, System.currentTimeMillis() / 1000.0 - r.startedAt))
        Sfx.named("sfx-victory")
        add("Victory! You have conquered ${r.dungeon}.")
        game.postLegend("victory", mapOf("dungeon" to r.dungeon, "difficulty" to r.difficulty.id, "cls" to r.cls))
        Spirits.victoryReward(r, earnedSpirits, dice)?.let { sp ->
            earnSpirit(sp.id)
            add("✦ Rare Spirit Unlocked: ${sp.icon} ${sp.name}! Saved forever.")
        }
        RunModifiers.bossPrize(r, dice)?.let { add("💀 Death March reward: ${it.icon} ${it.name}! Check your inventory.") }
        Corruption.bossPrize(r, dice)?.let { add("☠ Corruption Run reward: ${it.icon} ${it.name}! Check your inventory.") }
        game.globalInventory.keep(r)
        game.checkLegends(r)
        game.recordFirstClear(r)
        if (r.difficulty == Difficulty.IMPOSSIBLE) {
            achievements.increment("impossibleWins")
            if (r.dungeon == SkyRuins.name) achievements.increment("beyondImpossible")
            achievements.check()
        }
        if (r.cls == "PlagueDoctor" || r.cls == "Artificer") {
            achievements.increment(if (r.cls == "PlagueDoctor") "plagueDoctorWins" else "artificerWins")
            achievements.check()
        }
        if (ShadowRealm.unlock(r.dungeon, game.store)) add("🌑 The Shadow Realm has opened. Find it on the main menu.")
        if (TrueEnding.record(r.dungeon, game.store)) main.postDelayed({
            TrueEnding.markSeen(game.store)
            trueEnding = true
        }, 3000)
        if (!isChallenge) {
            var tierNews: String? = null
            game.updateCharacter(characterIndex) {
                it.completed = true
                it.floor = 10
                tierNews = Legacy.cleared(it, r)
            }
            tierNews?.let { add("🌑 $it") }
        }
        game.clearRun(characterIndex)
        DailyChallenge.complete(r, game.store)?.let { add("⚡ Daily Challenge complete: ${it.name}! You earned 1 Mystery Coin.") }
        challengeDone()?.let { line ->
            add(line)
            bump()
            Speech.announce("$spoken $line Return to the menu when you're ready.", 0.6)
            return
        }
        val next = game.unlockedDungeons().lastOrNull() ?: ""
        val unlock = if (next != r.dungeon && next.isNotEmpty()) " $next is unlocked." else ""
        bump()
        Speech.announce("$spoken Victory! You have conquered ${r.dungeon}.$unlock" +
            if (canContinueJourney) " Continue your journey, start New Game Plus, or return." else " Start New Game Plus, or return.", 0.6)
    }

    /** After a victory: the next dungeon with the same character, level and XP. */
    fun continueJourney() {
        if (phase != Phase.victory) return
        val level = run.level
        val xp = run.xp
        var moved = false
        game.updateCharacter(characterIndex) { moved = it.continueJourney(level, xp) }
        if (moved) restart("Journey continues. Entering ${character.dungeon}. Your character carries all their strength forward.")
    }

    /** 12.1: after a victory, any unlocked dungeon, normal or New Game+. */
    fun travel(dungeon: String, newGamePlus: Boolean) {
        if (phase != Phase.victory) return
        val level = run.level
        val xp = run.xp
        game.updateCharacter(characterIndex) { it.travel(dungeon, newGamePlus, level, xp) }
        val n = character.ngPlusCount
        restart(if (newGamePlus) "New Game Plus $n in $dungeon! Enemies are stronger. The dungeon has not forgotten you."
            else "Entering $dungeon. Your character carries all their strength forward.")
    }

    // MARK: Music (playMusic)

    /** The Music Player item, open over the dungeon. */
    var musicPlayerOpen by mutableStateOf(false); private set

    fun closeMusicPlayer() {
        musicPlayerOpen = false
        Speech.announce("Music Player closed. Returning to dungeon.")
    }

    /** openShop: a Music Player for 50 gold until you've owned one. */
    private fun withMusicPlayer(stock: List<Inventory.ShopItem>, r: Run): List<Inventory.ShopItem> {
        val owned = game.store.getItem("dd_mp_owned") == "1" || r.inventory.any { it.type == "music-player" } ||
            game.globalInventory.items.any { it.type == "music-player" }
        if (owned) return stock
        val mp = Item(name = "Music Player", icon = "🎵", type = "music-player",
            desc = "Opens the music player from your inventory mid-dungeon. Never fight in silence again.", cost = 50)
        return stock + Inventory.ShopItem(stock.size, mp)
    }

    /** A track that plays a few seconds over the run's own (the music box's melody). */
    var musicOverride by mutableStateOf<String?>(null); private set

    private fun playOnce(track: String) {
        musicOverride = track
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (musicOverride == track) musicOverride = null }, 5_000)
    }

    /**
     * The music for where the run is: exploration, battle or boss music, the
     * hunters' themes, the clock. "" is silence (the Silent One), null keeps
     * whatever is playing.
     */
    val musicTrack: String? get() {
        val r = run
        musicOverride?.let { return it }
        if (showingHome) return "home"
        if (r.conductor != null) return ""
        if (r.stalker != null) return "shadow-stalker"
        r.hunter?.let { if (it.dist <= 3 && !r.inCombat) return "hunter-theme" }
        // 12.6 Heist Mode: sneaking, fighting, and the vault.
        if (r.lairRaid != null) return when {
            r.enemy != null && r.inCombat -> Lair.fightTrack
            phase == Phase.victory -> Lair.vaultTrack
            phase == Phase.defeat -> null
            else -> Lair.sneakTrack
        }
        val e = r.enemy
        if (e != null && r.inCombat) return when {
            NewFoes.isSilent(e) -> ""
            clockTicking -> "time-descender"
            e.name == "The Hunter" -> "battle"
            e.isBoss -> Soundtrack.bossTrack(r.dungeon, r.bossPhase)
            else -> CommunityEnemies.music(e) ?: Soundtrack.battleTrack(r.dungeon)
        }
        if (phase == Phase.victory || phase == Phase.defeat) return null
        return CommunityDungeons.music(r) ?: Soundtrack.exploreTrack(r.dungeon, r.floor)
    }

    /** The dungeon's ambience; none while the Shadow Stalker hunts or the Conductor plays. */
    val ambientKey: String? get() = if (run.stalker != null || run.conductor != null || phase == Phase.defeat) null
        else Soundtrack.ambientKey(run.dungeon, run.difficulty)

    /** showMusicBoxTutorial: the first Music Box fight explains itself first. */
    var musicBoxTutorial by mutableStateOf(false); private set

    fun closeMusicBoxTutorial() {
        musicBoxTutorial = false
        Speech.announce("Begin the fight.", latest = true)
    }

    fun startNewGamePlus() {
        if (phase != Phase.victory) return
        game.updateCharacter(characterIndex) { it.startNewGamePlus() }
        val n = character.ngPlusCount
        restart(when (n) {
            1 -> "New Game Plus! Enemies are stronger. The dungeon has not forgotten you."
            2 -> "NG+2! The dungeon is actively hostile now."
            else -> "NG+$n! You should not still be alive. The dungeon is impressed and furious."
        })
    }

    private fun restart(message: String) {
        log.clear()
        run = newRun()
        phase = Phase.exploring
        shop = emptyList()
        begin()
        Speech.announce(message)
    }

    // MARK: Skills

    val skills: List<Skill> get() = Skills.unlocked(run)
    fun skillCost(s: Skill) = Skills.cost(s, run)

    fun useSkill(effect: String) {
        if (riddle != null || rhythm != null || medusaChoice) return
        if (phase != Phase.fighting) return
        if (run.enemy?.let { TimeDescender.isClock(it) } == true) {
            Speech.announce("Only Attack, Heavy Strike and Defend work against The Clock.")
            return
        }
        val r = run
        val newSkill = effect !in r.skillsUsed
        val result = Skills.use(r, effect, dice, Combat.Options(settings.classTraits))
        if (!result.acted) { Speech.announce(result.announcement ?: "You can't use that now."); return }
        result.log.forEach { add(it) }
        track(r, result)
        Sfx.named(if (result.playerDamage >= 30) "sfx-crit" else if (result.playerDamage > 0) "sfx-attack" else "sfx-confirm")
        if ((result.enemyDamage ?: 0) > 0) Sfx.named("sfx-hurt")
        var questLine = if (newSkill) quest(r, "skilluse") else ""
        if ((result.enemyDamage ?: 0) > 0 && r.hp in 1..10) questLine += quest(r, "survive")
        var spoken = result.log.joinToString(" ") + questLine
        spoken += rewardFallen(result.alsoDefeated, r)
        if (afterTurn(result, spoken)) return
        if (result.enemyDamage != null) result.announcement?.let { spoken += " $it" }
        finish(Phase.fighting, spoken)
    }

    fun pickSkill(effect: String) {
        val r = run
        val repick = (r.skillRepicks ?: 0) > 0
        val s = Skills.pick(r, effect, dice) ?: return
        if (repick && Legacy.isLegacy(character)) game.updateCharacter(characterIndex) { Legacy.keepSkills(it, r) }
        persist()
        bump()
        Sfx.named("sfx-unlock")
        add("✨ You unlocked ${s.name}. ${s.desc}")
        val left = r.skillRepicks ?: 0
        val next = when {
            !repick -> " Continuing your descent."
            left > 0 -> " Choose another skill. $left left to choose."
            else -> " Every forgotten skill is chosen. Continuing your descent."
        }
        Speech.announce("You unlocked: ${s.name}. ${s.desc}$next")
    }

    /** 12.5 multiclass: the class that takes this level. */
    fun takeClassLevel(cls: String) {
        val r = run
        val line = Multiclass.take(r, cls, dice) ?: return
        Sfx.named("sfx-confirm")
        add(line)
        persist()
        bump()
        Speech.announce(line)
    }

    fun moveSkill(effect: String, by: Int) {
        val r = run
        val to = Skills.move(r, effect, by) ?: return
        Sfx.named("sfx-select")
        persist()
        bump()
        val name = Skills.skill(effect, r.cls)?.name ?: "Skill"
        Speech.announce("$name moved ${if (by < 0) "up" else "down"}. Now position ${to + 1} of ${skills.size}.")
    }

    // MARK: Level points and the Level Up panel

    fun openLevelPoints() {
        if (phase != Phase.exploring || levelUp != null || run.levelPoints <= 0) return
        pointsOnly = true
        Sfx.named("sfx-select")
        levelUp = run.level
        Speech.announce("Level Points. You have ${run.levelPoints} to spend.")
    }

    fun spend(stat: Progression.Stat) {
        val r = run
        if (!Progression.spend(r, stat)) return
        game.updateCharacter(characterIndex) { Progression.recordSpend(it, stat) }
        persist()
        bump()
        val msg = "${stat.label} increased. ${r.levelPoints} level points left."
        add(msg)
        Speech.announce(msg)
    }

    fun continueAfterLevelUp() {
        levelUp = null
        if (pointsOnly) {
            pointsOnly = false
            Speech.announce("Back to exploring. ${run.levelPoints} level point${if (run.levelPoints == 1) "" else "s"} left.", 0.6)
            return
        }
        val c = run.skillChoices
        when {
            Multiclass.choosing(run) -> Speech.announce("Choose which class takes level ${run.level - Multiclass.owed(run) + 1}. You are ${Multiclass.summary(run)}.", 0.6)
            c.isEmpty() -> Speech.announce("Continuing your descent. No more skills available.", 0.6)
            else -> {
                val names = c.mapNotNull { Skills.skill(it, run.cls)?.name }
                Speech.announce("New skill available! Level ${run.level}. Choose one of ${c.size} skills. " + names.joinToString(", ") + ".", 0.6)
            }
        }
    }

    // MARK: Items

    private val drinks = setOf("potion", "elixir", "heal", "sp-potion", "atk-potion", "def-potion", "luck-potion", "swift-potion")

    fun useItem(index: Int) {
        if (phase == Phase.victory || phase == Phase.defeat) return
        val r = run
        if (r.inCombat && r.fight.noItems > 0) {
            Speech.announce("The Void Anchor holds you too. No items for ${r.fight.noItems} more turn${if (r.fight.noItems == 1) "" else "s"}.")
            return
        }
        val item = r.inventory.getOrNull(index) ?: return
        if (item.type == "spell-scroll") { readScroll(index); return }
        if (item.type == "gamblers-spirit") { startGamble(index); return }
        if (item.type == "music-player") {
            musicPlayerOpen = true
            Speech.announce("Music Player open. Select a track to play. Back to Dungeon returns to your run.", 0.3)
            return
        }
        val isReveal = item.id == "scroll-reveal"
        val hpBefore = r.hp
        val out = Inventory.use(r, index, dice)
        if (out.gold > 0) game.wallet.addGold(out.gold)
        if (r.hp > hpBefore) r.floorStats.hpHealed += r.hp - hpBefore
        if (out.used && item.type in listOf("potion", "elixir", "heal")) {
            r.potionsUsed += 1
            achievements.trackGlobal("totalPotions")
        }
        if (out.used && (item.type == "elixir" || item.type == "heal")) achievements.record(GameEvent.ElixirUsed)
        if (out.used) Sfx.named(when {
            item.isWeapon || item.isArmor -> "sfx-confirm"
            item.type in drinks || item.type in Alchemy.tacticalTypes -> "sfx-potion"
            else -> "sfx-unlock"
        })
        var msg = out.message
        if (out.used && isReveal) msg += " " + Inventory.reveal(r, dice)
        add(msg)
        if (out.used) saveGear()
        if (out.enemyDied) r.enemy?.let { enemyDefeated(it, msg); return }
        persist()
        bump()
        Speech.announce(msg)
    }

    fun combineElixirs() {
        val r = run
        if (!Inventory.combineElixirs(r)) {
            Speech.announce("You need at least 3 elixirs to combine. You have ${Inventory.elixirCount(r)}.")
            return
        }
        achievements.increment("elixirsCombined")
        Sfx.named("sfx-unlock")
        add("🏆 Three elixirs combine into a single Golden Elixir!")
        persist()
        bump()
        Speech.announce("Three elixirs combined into one Golden Elixir. It fully restores HP and boosts attack when used.")
    }

    fun unequipWeapon() = gearChange(Inventory.unequipWeapon(run))
    fun unequipArmor() = gearChange(Inventory.unequipArmor(run))

    private fun gearChange(msg: String) {
        saveGear()
        persist()
        add(msg)
        bump()
        Speech.announce(msg)
    }

    fun drop(index: Int) {
        if (index !in run.inventory.indices) return
        val name = run.inventory[index].name
        run.inventory.removeAt(index)
        persist()
        bump()
        Speech.announce("$name dropped.")
    }

    /** Gear is saved as soon as it changes. */
    private fun saveGear() = game.globalInventory.saveEquipped(run.equippedWeapon, run.equippedArmor)

    // MARK: Floors and the shop

    fun descend() {
        if (phase != Phase.floorCleared) return
        Haptics.play(Haptics.Kind.SUCCESS)
        Sfx.named("sfx-stairs")
        val r = run
        val d = dice
        r.floor += 1
        r.roomsOnFloor = 0
        CustomSpirits.newFloor(r)?.let {
            add(it)
            // 12.8 (The Big Guy): the lower corruption is saved on the hero.
            r.corruption?.let { c -> game.updateCharacter(characterIndex) { ch -> ch.corruption = c } }
        }
        SkyRuins.newFloor(r).forEach { add(it) }
        r.floorRoomsNeeded = RunModifiers.rooms(Rooms.roomsNeeded(r.floor, r.difficulty, Challenges.bossFloor(r), d), r)
        r.upcomingRooms = emptyList()
        r.gearSavedThisFloor = false
        r.guardianDone = false
        // The way down heals 35% of max HP.
        r.hp = minOf(r.maxHp, r.hp + jsRound(r.maxHp * 0.35))
        var milestone = ""
        if (r.difficulty == Difficulty.ENDLESS && r.floor > 1) {
            if (r.floor % 25 == 0) {
                r.hp = r.maxHp
                r.maxHp += 5
                milestone = " Endless milestone! Floor ${r.floor}. Full heal. Max HP increased. Keep going."
                HighScore.add("dungeon_clears", 500, game.store)
            } else if (r.floor % 10 == 0) {
                r.hp = minOf(r.maxHp, r.hp + jsRound(r.maxHp * 0.30))
                milestone = " Floor ${r.floor} milestone. Bonus heal."
                HighScore.add("dungeon_clears", 200, game.store)
            }
        }
        Subclasses.onFloor(r, d)?.let { add(it) }
        ClassTraits.onFloor(r).forEach { add(it) }
        Blacksmith.onFloor(r)?.let { add(it) }
        var floorLine = ""
        WhisperingForest.onFloor(r)?.let { add(it); floorLine += " $it" }
        Hunter.newFloor(r)?.let { full ->
            val line = if (game.settings.hunterEarsOnly) "🏹 New floor. The hunter falls behind." else full
            add(line)
            floorLine = " $line"
            hunterSounds(r.hunter?.dist ?: 10)
        }
        if (r.voidCurse) { r.voidCurse = false; add("⚗️ The Void Curse lifts on the new floor.") }
        r.event = Events.active()
        if (r.xpBoostFloors > 0) {
            r.xpBoostFloors -= 1
            if (r.xpBoostFloors == 0) add("Your XP boost has worn off.")
        }
        if (r.has("cu-warm-blood") && r.hp > 0) r.hp = minOf(r.maxHp, r.hp + 1)
        r.hpAtFloorStart = r.hp
        r.floorStats = FloorStats(goldStart = r.gold)
        Encounters.planFloor(r, d)
        r.roomGraph = if (threeD) RoomGraph.generate(r.floorRoomsNeeded, d) else null
        if (threeD) Spatial.descent()
        val floor = r.floor
        game.updateCharacter(characterIndex) { it.floor = maxOf(it.floor, floor) }
        shop = withMusicPlayer(Inventory.shopStock(r, d), r)
        roomTitle = Rooms.floorName(floor, r.dungeon)
        add("You descend to floor $floor: $roomTitle.")
        achievements.record(GameEvent.FloorReached(floor))
        achievements.setGlobalMax("bestFloor", floor.toDouble())
        journal("Descended to floor ${r.floor}. Kills so far: ${r.kills}. HP: ${r.hp}/${r.maxHp}.")
        val questLine = milestone + questDone(r, game.dailyQuests.reachedFloor(floor, r.usedPotion)) +
            bounty(Bounties.Event.Floor(floor, r.dungeon, r.diedThisRun)) + floorLine
        if (Challenges.has(r, "no-shop") || Impossible.noMerchant(r, floor)) {
            shop = emptyList()
            phase = Phase.exploring
            r.roomGraph?.let { g ->
                // 3D Mode: you're standing in the floor's first room; walk on yourself.
                persist()
                bump()
                Speech.announce("Floor $floor of ${Challenges.bossFloor(r)}. No merchant today. $roomTitle. ${g.exitsText}$questLine", 0.6)
                Spatial.exitCues(g.here)
                return
            }
            movePrefix = "Floor $floor of ${Challenges.bossFloor(r)}. No merchant today. $questLine "
            enterRoom()
            return
        }
        finish(Phase.shopping, "Floor $floor of ${Challenges.bossFloor(r)}. You reach the stairs. A merchant waits in the passage. " +
            "Shop open. The Wandering Merchant. You have ${r.gold} gold. ${shop.size} items available.$questLine")
    }

    fun wander() {
        if (phase != Phase.floorCleared || !canWander) return
        val r = run
        r.floorRoomsNeeded += 3
        r.floorStats = FloorStats(goldStart = r.gold)
        if (threeD) {
            val g = r.roomGraph
            if (g == null) r.roomGraph = RoomGraph.generate(3, dice) else g.extend(3, dice)
        }
        add("🗺 You wander further. The floor opens up with more rooms to explore.")
        finish(Phase.exploring, "Wandering floor ${r.floor}. 3 more rooms added. Explore carefully.")
    }

    fun price(entry: Inventory.ShopItem): Int =
        Races.shopPrice(Spirits.shopPrice(RunModifiers.potionCost(entry.item, Inventory.price(entry.item, hour, run.event), run), run), run)

    fun buy(id: Int) {
        if (phase != Phase.shopping) return
        val list = shop.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return
        val entry = list[i].copy()
        val out = Inventory.buy(run, entry, game.wallet, hour)
        if (out.used) Sfx.named("sfx-purchase")
        list[i] = entry
        shop = list
        add(out.message)
        if (out.used && entry.item.type == "music-player") {
            game.globalInventory.add(entry.item.copy(cost = null))
            game.store.setItem("dd_mp_owned", "1")
        }
        if (out.used && run.spirit == "market-sprite") {
            game.updateCharacter(characterIndex) { it.extra["marketSpriteUsed"] = JsonPrimitive(true) }
        }
        persist()
        bump()
        Speech.announce(out.message)
    }

    fun refreshShop() {
        if (phase != Phase.shopping) return
        if (run.gold < Inventory.refreshCost || !game.wallet.spendGold(Inventory.refreshCost)) {
            Speech.announce("Not enough gold. Refresh costs ${Inventory.refreshCost} gold.")
            return
        }
        run.gold -= Inventory.refreshCost
        shop = withMusicPlayer(Inventory.shopStock(run, dice), run)
        persist()
        bump()
        Speech.announce("Shop refreshed. New items available. You have ${run.gold} gold remaining.")
    }

    /** Continue Descent: leaves the merchant and walks on. */
    fun leaveShop() {
        if (phase != Phase.shopping) return
        val left = maxOf(0, run.floorRoomsNeeded - run.roomsOnFloor)
        if (left == 0 && run.roomsOnFloor > 0) {
            phase = Phase.floorCleared
            persist()
            Speech.announce("You leave the merchant. " + floorCompleteLine(run), 0.6)
            return
        }
        phase = Phase.exploring
        if (threeD) run.roomGraph?.let { g ->
            persist()
            bump()
            Speech.announce("You leave the merchant. $roomTitle. ${g.exitsText}", 0.6)
            Spatial.exitCues(g.here)
            return
        }
        movePrefix = "You leave the merchant. Continuing your descent. "
        enterRoom()
    }

    fun sell(index: Int) {
        if (phase != Phase.shopping || index !in run.inventory.indices) return
        val name = run.inventory[index].name
        val p = Inventory.sell(run, index, game.wallet, game.store) ?: run {
            Speech.announce("$name is legendary. There is only one, so it can't be sold.")
            return
        }
        achievements.check()
        Sfx.named("sfx-purchase")
        persist()
        bump()
        Speech.announce("Sold $name for $p gold. You now have ${run.gold} gold.")
    }

    // MARK: Spirits

    val earnedSpirits: Set<String>
        get() = (character.extra["earnedSpirits"] as? JsonArray)?.mapNotNull { it.asString() }?.toSet() ?: emptySet()

    private fun earnSpirit(id: String) {
        game.updateCharacter(characterIndex) { ch ->
            val list = (ch.extra["earnedSpirits"] as? JsonArray)?.toMutableList() ?: mutableListOf()
            if (list.none { it.asString() == id }) list.add(JsonPrimitive(id))
            ch.extra["earnedSpirits"] = JsonArray(list)
        }
        achievements.setGlobalMax("spiritsEarned", earnedSpirits.size.toDouble())
    }

    fun switchSpirit(id: String) {
        val sp = Spirits.spirit(id) ?: return
        if (run.spirit == id) return
        val used = character.extra["marketSpriteUsed"] == JsonPrimitive(true)
        if (id == "market-sprite" && used) {
            if (run.gold < 50 || !game.wallet.spendGold(50)) {
                Speech.announce("Not enough gold to reactivate the Market Sprite. You need 50 gold.")
                return
            }
            run.gold -= 50
            add("Paid 50g to reactivate Market Sprite.")
        }
        run.spirit = id
        game.updateCharacter(characterIndex) { it.lastSpirit = id }
        persist()
        bump()
        Speech.announce("You chose ${sp.name}. ${sp.ability}")
    }

    // MARK: Run end and saving

    /** Leaves the dungeon with the run saved. */
    fun fleeDungeon() {
        Sfx.stopLoop()
        Sfx.stopCry()
        stopHeartbeat()
        conductorSleep()
        persist()
        game.saveNow()
    }

    fun manualSave() {
        if (phase == Phase.fighting) {
            Speech.announce("Cannot save during combat.")
            eventText = "The dungeon will not pause for paperwork. Finish the fight first."
            return
        }
        persist()
        game.saveNow()
        Sfx.named("sfx-confirm")
        val t = LocalTime.now()
        eventText = "Progress saved at floor ${run.floor}. ${t.hour}:${"%02d".format(t.minute)}. The dungeon acknowledges your caution."
        Speech.announce("Progress saved. Floor ${run.floor}.")
    }

    // MARK: Boss riddles

    /** The boss's riddle, waiting for an answer. */
    var riddle by mutableStateOf<BossRiddles.Riddle?>(null); private set
    var riddleSeconds by mutableIntStateOf(0); private set
    private val riddleTick = object : Runnable {
        override fun run() {
            if (riddle == null) return
            riddleSeconds -= 1
            if (riddleSeconds == 10) Speech.announce("10 seconds remaining.")
            if (riddleSeconds == 5) Speech.announce("5. 4. 3. 2. 1.")
            if (riddleSeconds <= 0) answerRiddle(null) else main.postDelayed(this, 1000)
        }
    }

    private fun ask(q: BossRiddles.Riddle) {
        riddle = q
        riddleSeconds = BossRiddles.seconds
        add("❓ The boss pauses. It speaks: ${q.question}")
        Speech.announce(BossRiddles.spoken(q), 1.2)
        main.removeCallbacks(riddleTick)
        main.postDelayed(riddleTick, 1000)
    }

    /** An answer, or null when time runs out. */
    fun answerRiddle(choice: Int?) {
        val q = riddle ?: return
        main.removeCallbacks(riddleTick)
        riddle = null
        val (right, message) = BossRiddles.answer(run, q, choice)
        Sfx.named(if (right) "sfx-unlock" else "sfx-hurt")
        persist()
        add(message)
        achievements.increment(if (right) "riddlesCorrect" else "riddlesWrong")
        if (right && run.dungeon == "The Infernal Descent") achievements.increment("infernalRiddlesSolved")
        achievements.check()
        bump()
        Speech.announce(if (right) "Correct answer. The boss falls silent. You recover ${BossRiddles.heal} HP."
            else "Wrong answer. The boss is enraged. Its attack has increased by 25 percent.")
    }

    // MARK: The abyss's rhythm (the Leviathan's fourth phase)

    enum class RhythmStage { listen, beat, tap, won, lost }
    var rhythm by mutableStateOf<RhythmStage?>(null); private set
    /** Which beat is sounding (1 to 3) while [rhythm] is beat. */
    var rhythmBeat by mutableIntStateOf(0); private set
    var rhythmTaps by mutableIntStateOf(0); private set
    private val tapTimes = mutableListOf<Double>()
    private val rhythmTimeout = Runnable { if (rhythm == RhythmStage.tap) endRhythm(false) }

    private fun startRhythm() {
        achievements.increment("phase4Reached")
        achievements.check()
        rhythm = RhythmStage.listen
        rhythmTaps = 0
        tapTimes.clear()
        Speech.announce("The abyss speaks. Listen to the three beats. Then tap the button three times to match the same rhythm.", 1.2)
        for (i in 0 until Rhythm.beats) {
            main.postDelayed({
                if (rhythm != null) {
                    rhythm = RhythmStage.beat
                    rhythmBeat = i + 1
                    Tones.abyssBeat()
                }
            }, (4000 + i * Rhythm.interval * 1000).toLong())
        }
        main.postDelayed({
            if (rhythm != null) {
                rhythm = RhythmStage.tap
                Speech.announce("Now tap the button three times matching the same rhythm.")
                main.postDelayed(rhythmTimeout, (Rhythm.tapTime * 1000).toLong())
            }
        }, (4000 + Rhythm.beats * Rhythm.interval * 1000 + 400).toLong())
    }

    /** The Answer the Call button. */
    fun rhythmTap() {
        if (rhythm != RhythmStage.tap || tapTimes.size >= Rhythm.beats) return
        tapTimes += android.os.SystemClock.uptimeMillis() / 1000.0
        rhythmTaps = tapTimes.size
        Tones.abyssBeat(quiet = true)
        if (tapTimes.size == Rhythm.beats) {
            main.removeCallbacks(rhythmTimeout)
            val won = Rhythm.matches(tapTimes)
            main.postDelayed({ endRhythm(won) }, 300)
        }
    }

    private fun endRhythm(won: Boolean) {
        if (rhythm != RhythmStage.tap) return
        rhythm = if (won) RhythmStage.won else RhythmStage.lost
        val msg = Rhythm.resolve(run, won)
        persist()
        if (won) {
            achievements.increment("rhythmWon")
            Sfx.named("sfx-unlock")
            achievements.check()
            Speech.announce("You answered the call. Power surges through you. Plus 40 percent attack and plus 30 percent defense for 2 turns.")
        } else {
            Speech.announce("You hesitated. The abyss does not forgive. The Leviathan enrages. Its attacks grow 30 percent stronger.")
        }
        main.postDelayed({
            rhythm = null
            add(msg)
            eventText = msg
            bump()
        }, 2000)
    }

    // MARK: The boss timer

    /** Seconds left to bring the boss below half its HP; null when no timer runs. */
    var bossTimerLeft by mutableStateOf<Int?>(null); private set
    private val bossTick = object : Runnable {
        override fun run() {
            var left = bossTimerLeft ?: return
            // The fight ended some other way.
            if (phase != Phase.fighting || run.enemy?.isBoss != true) { stopBossTimer(); return }
            // Skills, spells and items count too, not only attacks.
            if (BossTimer.beaten(run)) { checkBossTimer(); return }
            left -= 1
            bossTimerLeft = left
            when (left) {
                60 -> Speech.announce("One minute remaining on the boss timer.")
                30 -> Speech.announce("30 seconds. Hurry.")
                10 -> Speech.announce("10 seconds!")
            }
            if (left > 0) { main.postDelayed(this, 1000); return }
            stopBossTimer()
            BossTimer.enrage(run, dice)?.let { line ->
                persist()
                add(line)
                achievements.increment("bossEnrages")
                achievements.check()
                bump()
                Speech.announce("Time is up. The boss grows impatient. Attack increased by 25 percent. A ${run.foes.lastOrNull()?.name ?: "minion"} joins the fight.")
            }
        }
    }

    /** 1.5 seconds after the boss appears. */
    private fun startBossTimer() {
        val total = BossTimer.seconds(run)
        main.postDelayed({
            if (phase != Phase.fighting || run.enemy?.isBoss != true) return@postDelayed
            bossTimerLeft = total
            Speech.announce("Boss timer started. You have ${total / 60} minutes to reduce the boss below 50 percent HP.")
            main.removeCallbacks(bossTick)
            main.postDelayed(bossTick, 1000)
        }, 1500)
    }

    /** Below half its HP in time. */
    private fun checkBossTimer() {
        if (bossTimerLeft == null || !BossTimer.beaten(run)) return
        stopBossTimer()
        add("⏱ You beat the timer! The boss staggers.")
        achievements.increment("bossTimerBeaten")
        achievements.check()
        Speech.announce("You beat the boss timer! The boss is staggered.", 1.0)
    }

    private fun stopBossTimer() {
        main.removeCallbacks(bossTick)
        bossTimerLeft = null
    }

    // MARK: Hunter Mode

    /** Fight or run: the hunter is two rooms away or less. */
    var hunterChoice by mutableStateOf(false); private set
    /** The hunter's latest line, said after the room you walked into. */
    private var hunterLine = ""
    /** It just came within two rooms: ask once the room has played out. */
    private var hunterAsk = false
    private val heartbeat = object : Runnable {
        override fun run() {
            val h = run.hunter ?: return
            if (phase == Phase.defeat || phase == Phase.victory) return
            val gap = Hunter.heartbeat(h.dist) ?: return
            Sfx.play(R.raw.hunter_heartbeat, if (h.dist <= 2) 1f else 0.75f)
            if (h.dist <= 2) Haptics.play(Haptics.Kind.HEARTBEAT)
            main.postDelayed(this, (gap * 1000).toLong())
        }
    }

    private fun takeHunterLine(): String {
        val l = hunterLine
        hunterLine = ""
        return if (l.isEmpty()) "" else " $l"
    }

    /** The hunter's turn, after a move or a won fight. False when it caught you (already handled). */
    private fun hunterMoves(prefix: String = ""): Boolean {
        hunterAsk = false
        return when (val step = Hunter.advance(run) ?: return true) {
            // 12.8 (The Big Guy): it catches you and you fight.
            Hunter.Step.Caught -> { startHunterFight(true, prefix); false }
            is Hunter.Step.Closer -> { closer(step.dist, step.line); true }
            is Hunter.Step.Choose -> { closer(step.dist, step.line); true }
        }
    }

    private fun closer(dist: Int, line: String) {
        // Ears Only: no number, only his sounds, until you must choose.
        val heard = if (!game.settings.hunterEarsOnly) line else if (dist <= 2) "🏹 The hunter has found you. Fight or run." else ""
        if (heard.isNotEmpty()) add(heard)
        hunterLine = heard
        hunterAsk = dist <= 2
        hunterSounds(dist)
    }

    /** After the room: two rooms away and not in a fight means choose. */
    private fun hunterAfterRoom() {
        val h = run.hunter ?: return
        if (!hunterAsk || hunterChoice || h.dist > 2 || phase == Phase.fighting || phase == Phase.defeat || phase == Phase.victory || run.stalker != null) return
        if (hunterLine.isNotEmpty()) Speech.announce(takeHunterLine(), 0.8)
        hunterAsk = false
        hunterChoice = true
        bump()
        Speech.announce("The hunter is almost here. Choose: Fight the hunter, or Run and sprint away.", 1.0)
    }

    private fun hunterSounds(dist: Int) {
        Tones.hunterPulse(dist)
        Spatial.hunterSteps(dist, lastMove?.opposite ?: Compass.south)
        startHeartbeat(dist)
    }

    private fun startHeartbeat(dist: Int) {
        main.removeCallbacks(heartbeat)
        if (Hunter.heartbeat(dist) != null) main.post(heartbeat)
    }

    private fun stopHeartbeat() {
        main.removeCallbacks(heartbeat)
        Sfx.stopWalk()
    }

    /** Stand your ground. The Hunter is a boss: there's no fleeing. */
    fun hunterFight() {
        if (!hunterChoice) return
        startHunterFight(false)
    }

    private fun startHunterFight(caught: Boolean, prefix: String = "") {
        hunterChoice = false
        stopHeartbeat()
        val r = run
        val e = Hunter.enemy(r.level)
        r.hunter = null
        Combat.begin(r, e).forEach { add(it) }
        val msg = (if (caught) "🏹 The hunter catches you. There's nowhere left to run: fight! " else "🏹 ") +
            "THE HUNTER attacks! HP: ${e.hp}. ATK: ${e.atk.first}-${e.atk.last}. This is the fight of your life."
        add(msg)
        Sfx.play(R.raw.hunter_jumpscare, if (caught) 1f else 0.6f)
        hunterLine = ""
        finish(Phase.fighting, (if (prefix.isEmpty()) "" else "$prefix ") + msg)
    }

    /** Sprint into the next room with it one room behind you. */
    fun hunterRun() {
        if (!hunterChoice) return
        hunterChoice = false
        val msg = Hunter.sprint(run)
        add(msg)
        hunterSounds(1)
        if (phase == Phase.exploring) {
            movePrefix = "$msg "
            enterRoom()
        } else {
            persist()
            bump()
            Speech.announce(msg)
        }
    }

    /** It caught you: a life lost and it circles back, or the end. */
    private fun hunterCaught(prefix: String) {
        val r = run
        stopHeartbeat()
        hunterChoice = false
        hunterLine = ""
        Sfx.play(R.raw.hunter_jumpscare, 1f)
        val msg = "🏹 The hunter reaches you. There is nowhere left to run. You have been defeated."
        add(msg)
        achievements.record(GameEvent.Died)
        val said = (if (prefix.isEmpty()) "" else "$prefix ") + msg
        if (!Hunter.caught(r)) {
            runOver("The Hunter", "$said Defeated. The hunter claims you. All lives lost.")
            return
        }
        val back = "🏹 The hunter circles back. It is 8 rooms away. Do not waste this chance. Lives remaining: ${r.lives}."
        add(back)
        finish(if (r.roomsOnFloor >= r.floorRoomsNeeded && r.roomsOnFloor > 0) Phase.floorCleared else Phase.exploring, "$said $back")
        hunterSounds(8)
    }

    /** The Hunter is dead: Hunter Mode is over for this run. */
    private fun hunterSlain(spoken: String) {
        val r = run
        stopHeartbeat()
        val (xp, gold) = Hunter.slain(r)
        Sfx.named("sfx-victory")
        r.enemy = null
        r.inCombat = false
        r.gold += gold
        game.wallet.addGold(gold)
        r.kills += 1
        val levels = Progression.gainXP(r, xp)
        achievements.record(GameEvent.EnemyKilled(Hunter.enemy(r.level), r))
        var msg = "🏹 THE HUNTER IS DEAD. You stood your ground and won. The dungeon is yours. Hunter Mode deactivated. Hunter's Trophy, $gold gold and $xp XP."
        add(msg)
        if (levels > 0) {
            if (r.skillChoices.isEmpty()) Skills.offer(r, dice)
            levelUp = r.level
            achievements.record(GameEvent.LevelReached(r.level))
            msg += " Level up! You are now level ${r.level}."
        }
        finish(if (r.roomsOnFloor >= r.floorRoomsNeeded && r.roomsOnFloor > 0) Phase.floorCleared else Phase.exploring, "$spoken $msg")
    }

    /** The run's Hunter switch (iOS's pause menu). */
    fun toggleHunter() {
        val r = run
        val on = r.hunter == null
        if (on) {
            r.hunter = Hunter.State()
            add("🏹 Hunter Mode enabled. Something stirs in the dark. It is 10 rooms behind you.")
        } else {
            r.hunter = null
            hunterChoice = false
            stopHeartbeat()
            add("🏹 Hunter Mode disabled. The dungeon is silent again.")
        }
        game.updateCharacter(characterIndex) { it.hunterMode = on }
        persist()
        bump()
        Speech.announce(if (on) "Hunter Mode enabled. Something stirs in the dark. It is 10 rooms behind you."
            else "Hunter Mode disabled. The dungeon is silent again.")
    }

    /** Hunter Ears Only: hide his distance, or announce it again. */
    fun toggleHunterEars() {
        val said = game.settings.toggleHunterEars()
        bump()
        Speech.announce(said)
    }

    // MARK: Fourth of July

    val canEaglesCry: Boolean get() = phase == Phase.fighting && Festival.canEaglesCry(run)

    /** Eagle's Cry: the enemy's next 3 hits are weaker. A free action. */
    fun eaglesCry() {
        if (!canEaglesCry) return
        val already = run.fight.softenHits > 0
        val msg = Festival.eaglesCry(run)
        add(msg)
        persist()
        bump()
        if (!already) Sfx.play(R.raw.sfx_eagle_cry)
        Speech.announce(msg)
    }

    // MARK: The familiar

    /** gainFamiliarBond: 1 for searching a room, 2 for a win, 15 for a dungeon; a chime and a line at a new level. */
    private fun familiarBond(n: Int) {
        val line = Familiar.gainBond(n, game.store, achievements) ?: return
        Sfx.named("sfx-unlock")
        add("🐾 $line")
        Speech.announce(line, 1.5)
        achievements.check()
    }

    // MARK: Independencia de México

    val canGrito: Boolean get() = phase == Phase.fighting && Festival.canGrito(run) && !run.fight.gritoUsed

    /** ¡El Grito!, once a fight. A free action. */
    fun grito() {
        if (!canGrito) return
        add(Festival.grito(run))
        persist()
        bump()
        Sfx.named("sfx-confirm")
        Speech.announce("Viva México! Your battle cry gives you plus ${run.fight.buffAtk} attack for 3 turns.")
    }

    // MARK: The Echo Chamber (12.5)

    /** The note sounding now, lit on the screen. */
    var echoLit by mutableStateOf<Int?>(null); private set
    /** The notes are playing: the buttons wait. */
    var echoPlaying by mutableStateOf(false); private set
    /** Counts each playing, so leaving the room stops the rest of the notes. */
    private var echoGen = 0

    /** Plays this round's notes, one after another. */
    fun echoListen() {
        if (phase != Phase.event || run.echo == null || echoPlaying) return
        val r = run
        if (!EchoChamber.listen(r)) {
            Speech.announce("You've heard this round twice. Play it from memory.")
            return
        }
        val notes = r.echo?.notes ?: return
        persist()
        bump()
        echoPlaying = true
        val gen = ++echoGen
        // A moment first, so TalkBack's click isn't on the first note.
        val start = 900L
        notes.forEachIndexed { i, n ->
            main.postDelayed({
                if (echoGen == gen) { echoLit = n; Tones.echoNote(n) }
            }, start + i * ECHO_GAP)
        }
        main.postDelayed({
            if (echoGen == gen) {
                echoLit = null
                echoPlaying = false
                Speech.announce("Your turn. ${notes.size} notes.")
            }
        }, start + notes.size * ECHO_GAP + 100)
    }

    /** One of the four note buttons. */
    fun echoPress(note: Int) {
        if (phase != Phase.event || run.echo == null || echoPlaying) return
        Tones.echoNote(note)
        val r = run
        when (val result = EchoChamber.press(note, r) ?: return) {
            is EchoChamber.Press.Right -> { persist(); bump() }
            is EchoChamber.Press.RoundCleared -> {
                val line = "Round ${result.nextRound} of ${EchoChamber.rounds}. The song grows: ${result.length} notes."
                add("🎵 $line")
                persist()
                bump()
                main.postDelayed({ Sfx.named("sfx-confirm") }, 600)
                Speech.announce("Right! $line Press Play the notes.", 1.2)
            }
            is EchoChamber.Press.Wrong -> {
                val left = result.missesLeft
                Tones.echoGrowl(left)
                val line = "Wrong note. Something growls in the dark, closer now. $left wrong note${if (left == 1) "" else "s"} left. The round starts over."
                add("🎵 $line")
                persist()
                bump()
                Speech.announce("$line Press Play the notes.", 1.4)
            }
            EchoChamber.Press.Monster -> {
                echoGen++
                Tones.echoGrowl(0)
                val beast = EchoChamber.beast(r)
                val line = "A third wrong note. The singing stops. Out of the dark comes the thing that was listening."
                add("🎵 $line")
                Combat.begin(r, beast).forEach { add(it) }
                finish(Phase.fighting, "$line ${beast.name}, ${beast.hp} HP." + thirdEye(r))
            }
            is EchoChamber.Press.Won -> {
                echoGen++
                val out = EchoChamber.chest(r, dice, game.wallet)
                Sfx.named("sfx-loot")
                add(out.message)
                out.stat?.let { achievements.increment(it); achievements.check() }
                finishQuietRoom(out.message + questFound(r, out.item, out.gold))
            }
        }
    }

    // MARK: Helpers

    /** Short Combat Lines: the exchange in a few words. */
    private fun brief(action: PlayerAction, result: TurnResult, r: Run): String {
        val parts = mutableListOf<String>()
        if (result.missed) parts += "Miss."
        else if (result.playerDamage > 0) parts += "${if (result.crit) "Crit" else "Hit"} ${result.playerDamage}."
        else if (action == PlayerAction.defend) parts += "Defend."
        result.enemyDamage?.let { parts += if (it > 0) "Took $it." else "No damage." }
        parts += "HP ${r.hp} of ${r.maxHp}."
        r.enemy?.takeIf { !it.isDead }?.let { parts += "${it.name} ${it.hp}." }
        return parts.joinToString(" ")
    }

    // MARK: The Stalker Floor

    private fun startStalker() {
        val s = StalkerFloor.start(dice)
        run.stalker = s
        // The room it took you in doesn't count; it's still new.
        run.roomGraph?.unvisitHere()
        add("🌑 Something stirs in the darkness. The Darkness Swallower is in this room with you.")
        Sfx.startLoop(R.raw.monster_growl, s.growlVolume.toFloat(), s.pan.toFloat())
        finish(Phase.exploring, "Something stirs in the darkness. Move carefully — the Darkness Swallower is somewhere in this room with you. " +
            "It is ${s.distance} step${if (s.distance != 1) "s" else ""} away, to the ${s.direction}. " +
            "Reach the edge of the room ${StalkerFloor.escapesNeeded} times to escape. Use headphones: its growl tells you where it is.")
    }

    private fun stalkerCaught() {
        Sfx.stopLoop()
        Sfx.play(R.raw.jump_scare)
        val dmg = StalkerFloor.caught(run)
        add("💀 THE DARKNESS SWALLOWER CATCHES YOU! $dmg shadow damage!")
        finish(Phase.exploring, "Caught! The Darkness Swallower strikes. $dmg damage. You barely survive.")
    }

    /** A step in the stalker's room: north, south, west or east. */
    fun stalkerMove(dir: String) {
        val s = run.stalker ?: return
        if (phase != Phase.exploring) return
        val out = s.move(dir)
        Sfx.play(R.raw.monster_footstep, s.stepVolume.toFloat(), s.pan.toFloat())
        Sfx.moveLoop(s.growlVolume.toFloat(), s.pan.toFloat())
        when (out) {
            StalkerFloor.Outcome.caught -> stalkerCaught()
            StalkerFloor.Outcome.escaped -> {
                Sfx.stopLoop()
                val item = StalkerFloor.escaped(run, game.wallet, dice)
                add("✨ You escaped the Darkness Swallower! Rare loot awarded.")
                item?.let { add("📦 Found: ${it.name}!") }
                finish(Phase.exploring, "You escaped! The Darkness Swallower retreats into the shadows. 150 gold" +
                    (item?.let { " and ${it.name}" } ?: "") + " for your survival.")
            }
            StalkerFloor.Outcome.escapedOnce -> {
                val left = StalkerFloor.escapesNeeded - s.escapes
                add("You slip away — temporarily. $left more escape${if (left != 1) "s" else ""} needed.")
                finish(Phase.exploring, "You escape — for now. $left more needed. It is ${s.distance} steps away, to the ${s.direction}.")
            }
            StalkerFloor.Outcome.moved -> {
                add(s.report(dir))
                finish(Phase.exploring, when (s.distance) {
                    1 -> "It is right next to you. One step away. The darkness breathes. You can turn and fight it."
                    2 -> "It is 2 steps away, to the ${s.direction}. Listen for the direction."
                    else -> "You move $dir. It is ${s.distance} steps away, to the ${s.direction}."
                })
            }
        }
    }

    /** Face it when it's one step away. */
    fun stalkerFight() {
        val s = run.stalker ?: return
        if (s.distance > 1 || phase != Phase.exploring) return
        Sfx.stopLoop()
        val e = StalkerFloor.fight(run)
        Combat.begin(run, e).forEach { add(it) }
        add("⚔ You turn to face the Darkness Swallower!")
        finish(Phase.fighting, "You face the Darkness Swallower. ${e.hp} HP. It hits hard and adds 2 corruption per hit. Use Purge.")
    }

    /** The dungeon screen is showing (opened, or the app came back): the stalker's growl and the Conductor's song carry on. */
    fun wake() {
        run.stalker?.let { s -> Sfx.startLoop(R.raw.monster_growl, s.growlVolume.toFloat(), s.pan.toFloat()) }
        if (run.conductor != null) conductorWake()
        run.hunter?.let { startHeartbeat(it.dist) }
    }

    // MARK: The Conductor (12.1)

    /** Each verse's timers check this; bumping it cancels them. */
    private var conductorClock = 0
    private var conductorRunning = false
    private var silentSince = 0L
    private var conductorLastStep = 0L
    private fun now() = android.os.SystemClock.uptimeMillis()

    private fun startConductor() {
        val h = ConductorHall.start(run)
        val first = game.store.getItem(CONDUCTOR_MET) != "true"
        game.store.setItem(CONDUCTOR_MET, "true")
        add("🎻 A hall that wasn't there before. At the far end, something with its back to you is conducting a lullaby no one is playing.")
        finish(Phase.exploring, "A hall that wasn't there before. At the far end, something is conducting a lullaby. The Conductor. " +
            "The door out is ${h.length} steps away. Step forward only while the music plays. When it stops, don't move: it listens. " +
            "If the song slows down and goes out of tune, it's about to stop, but not always.")
        // The first time, its containment file.
        if (first) {
            add("📄 " + ConductorHall.files[0])
            Speech.announce(ConductorHall.files[0], 9.0)
        }
        conductorRunning = false
        // Time to hear all that before the first silence.
        conductorWake(if (first) 22.0 else 12.0)
    }

    /** Starts (or restarts, after the app was closed) the song and its clock. */
    fun conductorWake(extra: Double = 5.0) {
        val h = run.conductor ?: return
        if (conductorRunning) return
        conductorRunning = true
        conductorClock++
        ConductorAudio.play(h.near, h.tempo)
        // Closed the app in the silence: it lets the song start again.
        if (h.silent) { h.silent = false; persist(); bump() }
        conductorVerse(extra)
    }

    /** Leaving the dungeon screen: the song and its clock stop until you're back. */
    fun conductorSleep() {
        if (!conductorRunning) return
        conductorRunning = false
        conductorClock++
        ConductorAudio.stop()
    }

    private fun conductorAfter(seconds: Double, then: () -> Unit) {
        val tick = conductorClock
        main.postDelayed({ if (conductorClock == tick && run.conductor != null) then() }, (seconds * 1000).toLong())
    }

    private fun conductorVerse(extra: Double = 0.0) {
        val h = run.conductor ?: return
        val v = h.verse(dice)
        val dragSeconds = 1.8
        conductorAfter(v.play + extra) {
            if (!v.drag) { conductorSilence(v.silence); return@conductorAfter }
            ConductorAudio.drag(dragSeconds)
            conductorAfter(dragSeconds) {
                if (v.stops) conductorSilence(v.silence)
                else { ConductorAudio.recover(); conductorVerse() }
            }
        }
    }

    private fun conductorSilence(seconds: Double) {
        val h = run.conductor ?: return
        h.silent = true
        silentSince = now()
        persist()
        bump()
        ConductorAudio.pause()
        // Something in the silence, so you know it's still there.
        conductorAfter(minOf(1.6, seconds / 2)) { Sfx.play(R.raw.ambient_whisper, 0.35f) }
        conductorAfter(seconds) {
            val g = run.conductor ?: return@conductorAfter
            g.silent = false
            persist()
            bump()
            // Picks up where it stopped (or the close song, if you got there).
            ConductorAudio.play(g.near, g.tempo)
            conductorVerse()
        }
    }

    private fun conductorEnd() {
        conductorRunning = false
        conductorClock++
        ConductorAudio.stop()
    }

    /** A step toward the door. */
    fun conductorStep() {
        val h = run.conductor ?: return
        if (phase != Phase.exploring) return
        // 12.2: one step a second at most.
        if (now() - conductorLastStep < ConductorHall.stepGap * 1000) {
            Speech.announce("Slowly.", latest = true)
            return
        }
        conductorLastStep = now()
        val r = run
        // A step right as the music stops still counts as in time.
        val forgiven = h.silent && now() - silentSince < ConductorHall.grace * 1000
        if (forgiven) h.silent = false
        val wasNear = h.near
        val out = h.move()
        if (forgiven) h.silent = true
        when (out) {
            ConductorHall.Outcome.moved ->
                if (h.near && !wasNear) {
                    if (!h.silent) ConductorAudio.play(true, h.tempo)
                    add("🎻 The song changes. You're close to it now.")
                    finish(Phase.exploring, "The song changes. You're close now. ${h.left} steps to the door.")
                } else {
                    finish(Phase.exploring, if (h.left == 1) "1 step to the door." else "${h.left} steps to the door.")
                }
            ConductorHall.Outcome.caught -> {
                Sfx.play(R.raw.jump_scare)
                val dmg = ConductorHall.heard(r)
                val left = ConductorHall.catchesAllowed - h.caught
                add("💀 IT HEARD YOU. $dmg damage. You're dragged back to step ${h.step}.")
                finish(Phase.exploring, "It heard you. $dmg damage, and you're dragged back. ${h.left} steps to the door. " +
                    if (left == 1) "Once more and it keeps you." else "$left more and it keeps you.")
            }
            ConductorHall.Outcome.taken -> {
                conductorEnd()
                Sfx.play(R.raw.hunter_jumpscare)
                val (damage, gold) = ConductorHall.taken(r)
                val lost = if (gold > 0) ", and $gold gold is gone." else "."
                add("💀 The Conductor turns around. Everything goes quiet. You wake up outside the hall. $damage damage$lost")
                finish(Phase.exploring, "The Conductor turns around. Everything goes quiet. You wake up outside the hall, humming its song. $damage damage$lost")
            }
            ConductorHall.Outcome.escaped -> {
                conductorEnd()
                val (gold, item) = ConductorHall.escaped(r, game.wallet, dice)
                val pages = game.store.getItem(CONDUCTOR_PAGES)?.toIntOrNull() ?: 0
                var page = ""
                if (pages < ConductorHall.files.size - 1) {
                    page = ConductorHall.files[pages + 1]
                    game.store.setItem(CONDUCTOR_PAGES, (pages + 1).toString())
                }
                add("✨ You reach the door. The music stops behind you, and does not start again. $gold gold.")
                item?.let { add("📦 Found: ${it.name}!") }
                if (page.isNotEmpty()) add("📄 $page")
                finish(Phase.exploring, "You reach the door. The music stops behind you, and does not start again. $gold gold" +
                    (item?.let { " and ${it.name}" } ?: "") + "." + if (page.isEmpty()) "" else " A page of its containment file was by the door.")
                if (page.isNotEmpty()) Speech.announce(page, 6.0)
            }
        }
    }

    /** Holding still on purpose: says where you are. */
    fun conductorListen() {
        val h = run.conductor ?: return
        Speech.announce(if (h.silent) "Silence. Don't move. Step ${h.step} of ${h.length}."
            else "The music is playing. Step ${h.step} of ${h.length}. ${h.left} to the door.")
    }

    // MARK: Subclasses

    /** Level 5: choose a path (a multiclass hero's second class chooses at its own level 5). */
    fun chooseSubclass(id: String) {
        val cls = Subclasses.pendingClass(run) ?: return
        val sub = Subclasses.options(cls).firstOrNull { it.id == id } ?: return
        val r = run
        val lines = Subclasses.choose(r, id)
        if (lines.isEmpty()) return
        lines.forEach { add(it) }
        Spells.startingScrolls(r, dice)?.let { add(it) }
        journal("Chose the ${sub.name} subclass.")
        Sfx.named("sfx-unlock")
        persist()
        bump()
        Speech.announce("Subclass chosen. ${sub.name}. ${sub.desc} Passive: ${sub.passive}")
    }

    // MARK: The Security Room

    private var securityGen = 0

    /** The growl from the Darkness Swallower's camera, on its side, and the clock. It waits for the room's announcement first. */
    private fun startSecurityRoom(dir: Compass) {
        val gen = ++securityGen
        var left = ShadowEvents.securitySeconds.toInt() + 8
        val pan = when (dir) { Compass.east -> 0.9f; Compass.west -> -0.9f; else -> 0f }
        // Ahead is louder than behind, so the two can be told apart.
        val vol = if (dir == Compass.south) 0.55f else 0.9f
        main.postDelayed({ if (gen == securityGen) Sfx.play(R.raw.monster_growl, vol, pan) }, 500)
        val tick = object : Runnable {
            override fun run() {
                if (gen != securityGen || phase != Phase.event || ShadowEvents.securityDirection(run.pendingEvent) != dir) return
                left -= 1
                if (left % 4 == 0) Sfx.play(R.raw.monster_growl, vol, pan)
                if (left == 10) Speech.announce("10 seconds remaining.")
                if (left == 5) Speech.announce("5 seconds. Hurry.")
                if (left <= 0) { chooseEvent(-1); return }
                main.postDelayed(this, 1000)
            }
        }
        main.postDelayed(tick, 1000)
    }

    // MARK: The Gambler's Spirit

    /** The coin is in your hand: flip it or keep it. */
    var gambling by mutableStateOf(false); private set

    /** Once per run, outside a fight. */
    private fun startGamble(index: Int) {
        if (run.gamblerUsed) { Speech.announce("Gambler's Spirit already used this run."); return }
        if (run.inCombat) { Speech.announce("Cannot gamble during combat."); return }
        run.gamblerUsed = true
        run.inventory.removeAt(index)
        persist()
        gambling = true
        val stake = Gambler.stake(run)
        Speech.announce(if (stake == 0) "Gambler's Spirit. You haven't earned gold on this floor yet. Keep it for later."
            else "Gambler's Spirit. Bet the $stake gold you earned this floor. Win, plus $stake. Lose, minus ${stake / 2}.", 0.4)
    }

    /** 12.2: a coin flip on this floor's gold, or walk away and keep the spirit for later. */
    fun gamble(roll: Boolean) {
        if (!gambling) return
        gambling = false
        val r = run
        if (!roll) {
            r.gamblerUsed = false
            r.inventory.add(Item(name = "Gambler's Spirit", icon = "🎲", type = "gamblers-spirit",
                desc = "Once per run, outside a fight: bet the gold you earned this floor (up to ${Gambler.MAX_STAKE}) on a coin flip. Win, it doubles. Lose, half of it is gone."))
            persist()
            bump()
            Speech.announce("You keep the Gambler's Spirit for later.")
            return
        }
        val stake = Gambler.stake(r)
        val won = dice.chance(0.5)
        val change = Gambler.change(stake, won)
        r.gold += change
        if (change > 0) game.wallet.addGold(change) else if (change < 0) game.wallet.spendGold(-change)
        persist()
        bump()
        if (won) {
            add("🎲 Gambler's Spirit — HEADS! +$change gold.")
            eventText = "🎲 Gambler's Spirit — Fortune smiles. Your $stake gold doubled!"
            Speech.announce("Gambler's Spirit. You won. Plus $change gold.")
        } else {
            add("🎲 Gambler's Spirit — TAILS. ${-change} gold lost.")
            eventText = "🎲 Gambler's Spirit — The coin was cruel. You lost ${-change} gold."
            Speech.announce("Gambler's Spirit. You lost. ${-change} gold gone.")
        }
    }

    // MARK: Home

    var showingHome by mutableStateOf(false); private set
    /** The dream from the last sleep, shown until you wake up. */
    var dream by mutableStateOf<Home.Dream?>(null)
    /** The weapon on the anvil, waiting to be kept or rerolled. */
    var forged by mutableStateOf<Item?>(null); private set

    fun openHome() {
        if (phase != Phase.exploring && phase != Phase.floorCleared) return
        showingHome = true
        Speech.announce("Home. Your dwelling on the edge of the dungeon. Rest, store gold, and upgrade your skills here.", 0.6)
    }

    fun closeHome() {
        showingHome = false
        dream = null
        Speech.announce("Back in the dungeon.", 0.4)
    }

    /** Home spends and stores your global gold; the run's gold mirrors it. */
    private fun syncGold() {
        run.gold = game.wallet.gold
        persist()
        bump()
    }

    fun buyHome(): String {
        if (!Home.buyHome(game.store, game.wallet)) {
            Speech.announce("Not enough gold.")
            return "Not enough gold. Need ${Home.cost}g, have ${game.wallet.gold}g."
        }
        syncGold()
        Sfx.named("sfx-unlock")
        Speech.announce("Home purchased! Your dwelling is now available from the dungeon action buttons.")
        return ""
    }

    fun buyBed(): String {
        if (!Home.buyBed(game.store, game.wallet)) {
            Speech.announce("Not enough gold.")
            return "Need ${Home.bedCost}g."
        }
        syncGold()
        Sfx.named("sfx-confirm")
        Speech.announce("Bed purchased! Sleep at home to restore HP and SP fully.")
        return ""
    }

    fun sleep() {
        val r = run
        val dr = Home.sleep(r, game.store, dice) ?: run {
            Speech.announce("Not enough rooms explored to sleep yet.")
            return
        }
        game.updateCharacter(characterIndex) { it.extra["dream"] = JsonPrimitive(dr.id) }
        persist()
        bump()
        dream = dr
        Sfx.named("sfx-confirm")
        Speech.announce("You sleep deeply. HP and SP fully restored. ${dr.title}. ${dr.story} ${dr.buff}")
    }

    fun deposit(amount: Int): String {
        if (amount <= 0) return "Enter a valid amount."
        if (amount > game.wallet.gold) return "Only have ${game.wallet.gold}g."
        Home.deposit(amount, game.store, game.wallet)
        syncGold()
        val safe = Home.safe(game.store)
        Speech.announce("Deposited $amount gold. Safe holds $safe gold.")
        return "Deposited ${amount}g. Safe: ${safe}g."
    }

    fun withdraw(amount: Int): String {
        if (amount <= 0) return "Enter a valid amount."
        val safe = Home.safe(game.store)
        if (amount > safe) return "Safe only has ${safe}g."
        Home.withdraw(amount, game.store, game.wallet)
        syncGold()
        Speech.announce("Withdrew $amount gold from the safe.")
        return "Withdrew ${amount}g. Safe remaining: ${safe - amount}g."
    }

    private var fireworksReady = 0L

    /** The Fireworks Corner: 50 to 99 XP, every 8 seconds, July 4th only. */
    fun launchFireworks(): String {
        if (Events.active() != "july4") return "The Fireworks Corner is only available during the Fourth of July event."
        val now = android.os.SystemClock.uptimeMillis()
        if (now < fireworksReady) {
            Speech.announce("The fireworks are reloading. Wait a moment.")
            return "The fireworks are reloading. Wait a moment."
        }
        fireworksReady = now + 8000
        Sfx.named("sfx-firework")
        val xp = 50 + dice.roll(0..49)
        val levels = Progression.gainXP(run, xp)
        add("🎆 You launch fireworks into the night sky! +$xp XP")
        if (levels > 0) levelUp = run.level
        persist()
        bump()
        Speech.announce("Fireworks launched! Beautiful. You earned $xp experience points.")
        return "🎆 +$xp XP!"
    }

    fun useSkillOrb(index: Int): String {
        val (used, msg) = Home.useSkillOrb(index, run.cls, game.store)
        if (used) { Sfx.named("sfx-unlock"); run.skillLevels = Home.skillLevels(game.store); persist(); bump() }
        Speech.announce(msg)
        return msg
    }

    fun upgradeSkill(name: String): String {
        val msg = Home.upgradeSkill(run.cls, name, game.store, game.wallet)
        if ("upgraded" in msg) {
            Sfx.named("sfx-unlock")
            run.skillLevels = Home.skillLevels(game.store)
            syncGold()
            Speech.announce(msg)
            return msg.replace(".", "!")
        }
        Speech.announce(msg)
        return msg
    }

    /** Activate or deactivate a minion; it joins the fight right away. */
    fun toggleMinion(m: Minion): String {
        if (Home.activeMinion(game.store)?.id == m.id) {
            Home.setActive(null, game.store)
            run.minion = null
            persist()
            Speech.announce("${m.name} deactivated.")
            return "Minion deactivated."
        }
        Home.setActive(m.id, game.store)
        run.minion = m
        persist()
        Speech.announce("${m.name} activated. They will fight alongside you.")
        return "${m.name} will fight with you!"
    }

    fun releaseMinion(m: Minion) {
        Home.release(m.id, game.store)
        if (run.minion?.id == m.id) { run.minion = null; persist() }
        Speech.announce("${m.name} released.")
    }

    fun forgeCraft(id: String): String {
        val w = WeaponForge.craft(id, game.store, dice) ?: return "Not enough materials.".also { Speech.announce(it) }
        forged = w
        Sfx.named("sfx-confirm")
        val range = w.weaponAttack
        val fx = w.forgeEffect?.let { WeaponForge.effect(it) }
        Speech.announce("Crafted ${w.name}! ATK ${range.first} to ${range.last}. " + (fx?.let { "Special effect: ${it.name}. ${it.desc}" } ?: "No special effect."))
        return ""
    }

    fun forgeReroll(): String {
        val w = forged ?: return ""
        val out = WeaponForge.reroll(w, game.store, dice) ?: run {
            Speech.announce("Not enough Iron Scraps to reroll. Need 2.")
            return "Need 2 Iron Scraps to reroll."
        }
        forged = out
        out.forgeEffect?.let { WeaponForge.effect(it) }?.let { Speech.announce("Rerolled! New effect: ${it.name}. ${it.desc}") }
        return ""
    }

    fun forgeKeep(): String {
        val w = forged ?: return ""
        val kept = WeaponForge.keep(w, game.store)
        Sfx.named("sfx-loot")
        // Into this run's pack too, so it can be equipped now.
        run.inventory.add(kept)
        forged = null
        achievements.check()
        persist()
        bump()
        Speech.announce("${kept.name} added to your inventory and your stash. Equip it from your inventory.")
        return "${kept.name} added to your inventory!"
    }

    fun buyIngredient(id: String): String {
        val msg = Alchemy.buy(id, game.store, game.wallet)
        if (msg.startsWith("Bought")) Sfx.named("sfx-select")
        syncGold()
        Speech.announce(msg)
        return msg
    }

    fun brew(id: String): String {
        val alch = run.cls == "Alchemist"
        val b = Alchemy.craft(id, alch, game.store, dice) ?: run {
            Speech.announce("Not enough ingredients.")
            return "Not enough ingredients."
        }
        run.inventory.add(b.potion)
        Sfx.named("sfx-confirm")
        persist()
        bump()
        val p = b.potion
        if (b.mishap) {
            Speech.announce("Unstable brew! You got a ${p.name} instead.")
            return "Something went wrong with the brew... You got: ${p.icon} ${p.name}. ${p.desc}"
        }
        Speech.announce("Crafted ${p.name}!" + if (alch) " Alchemist bonus applied." else "")
        return "Crafted: ${p.icon} ${p.name}. ${p.desc}" + if (alch) " (Alchemist bonus applied!)" else ""
    }

    fun sellElixir(name: String) {
        val msg = ElixirVendor.sell(name, run, game.wallet) ?: return
        Sfx.named("sfx-select")
        syncGold()
        Speech.announce(msg)
    }

    fun buyDailyElixir(): String {
        val msg = ElixirVendor.buy(run, game.store, game.wallet)
        if (msg.startsWith("Bought")) Sfx.named("sfx-confirm")
        syncGold()
        Speech.announce(msg)
        return msg
    }

    /** Shown in combat when a Soul Trap is in the bag and the enemy isn't a boss. */
    val canSoulTrap get() = phase == Phase.fighting && run.enemy?.isBoss == false && run.foes.isEmpty() && run.inventory.any { it.type == "soul-trap" }

    /** Capture the enemy as a minion; the fight ends. */
    fun soulTrap() {
        val e = run.enemy ?: return
        if (phase != Phase.fighting) return
        val r = run
        when (val res = Home.capture(r, game.store)) {
            Home.CaptureResult.Boss -> Speech.announce("You cannot capture bosses.")
            Home.CaptureResult.NoTrap -> Speech.announce("No Soul Trap in inventory.")
            Home.CaptureResult.Duplicate -> Speech.announce("You already have a ${e.name} as a minion.")
            Home.CaptureResult.Full -> Speech.announce("You already have ${Home.maxMinions} minions. Release one at Home first.")
            is Home.CaptureResult.Captured -> {
                Sfx.stopCry()
                Sfx.named("sfx-unlock")
                add("🪤 ${e.name} captured as a minion!")
                val done = r.roomsOnFloor >= r.floorRoomsNeeded
                if (done) floorDone(r)
                finish(if (done) Phase.floorCleared else Phase.exploring,
                    "${e.name} has been captured. It is now your minion. You captured ${if (res.minion.tier == "elite") "an Elite " else "a "}${res.minion.name}! Find them in your Home under Minions." +
                        if (done) " " + floorCompleteLine(r) else "")
            }
        }
    }

    // MARK: The Blacksmith

    var blacksmith by mutableStateOf<BlacksmithModel?>(null); private set

    /** From the dungeon: run gold, your bag and your gear. */
    fun openBlacksmith() {
        if (phase != Phase.exploring && phase != Phase.floorCleared) return
        val r = run
        val f = Forge(r.equippedWeapon, r.equippedArmor, r.inventory, r.gold, r.prof)
        blacksmith = BlacksmithModel(game, f, fromMenu = false, sp = r.sp, maxSp = r.maxSp) { forge, sp ->
            r.equippedWeapon = forge.weapon
            r.equippedArmor = forge.armor
            r.inventory = forge.bag
            r.gold = forge.gold
            r.sp = sp
            // Like the web version, gear bought or upgraded here is saved right away.
            forge.stashed.forEach { game.globalInventory.add(it) }
            game.globalInventory.saveEquipped(forge.weapon, forge.armor)
            persist()
            bump()
        }
        val smith = r.prof == "Blacksmith"
        Speech.announce("Blacksmith. " + (if (smith) "10% discount active. " else "") +
            "Upgrade to improve equipped gear. Weapons and Armor to buy gear. Gold available: ${r.gold}.", 0.6)
    }

    fun closeBlacksmith() {
        blacksmith = null
        Speech.announce("Blacksmith closed.", 0.4)
    }

    // MARK: Guns

    /** The equipped gun, in a fight. */
    val gun: Gun? get() = if (phase == Phase.fighting) Guns.equipped(game.store) else null

    /** The gun button: charge it, fire it (your turn's attack; the enemy answers), or wait for the reload. */
    fun pullTrigger() {
        val g = gun ?: return
        if (riddle != null || rhythm != null || medusaChoice) return
        if (run.enemy?.let { TimeDescender.isClock(it) } == true) {
            Speech.announce("Only Attack, Heavy Strike and Defend work against The Clock.")
            return
        }
        when (val step = GunBelt.pull(g)) {
            GunState.Step.Charged -> Speech.announce("${g.name} charged. Ready to fire — ${g.shots} shot${if (g.shots == 1) "" else "s"} available.")
            is GunState.Step.Reloading -> Speech.announce("Gun reloading. ${step.seconds} seconds remaining.")
            GunState.Step.Fire -> {
                val result = Guns.shoot(run, g, dice, Combat.Options(settings.classTraits))
                achievements.trackGlobal("totalDmgDealt", result.playerDamage.toDouble())
                spellDone(result, gun = true)
            }
        }
        bump()
    }

    // MARK: Spells

    val canCast get() = phase == Phase.fighting && run.learnedSpells.isNotEmpty()

    /** From the Spell Book: a free action with a cooldown. */
    fun castSpell(id: String) {
        if (phase != Phase.fighting || riddle != null || rhythm != null || medusaChoice) return
        if (run.enemy?.let { TimeDescender.isClock(it) } == true) {
            Speech.announce("Only Attack, Heavy Strike and Defend work against The Clock.")
            return
        }
        spellDone(Spells.cast(run, id, dice, game.wallet, options = Combat.Options(settings.classTraits)))
    }

    /** A scroll from the bag: one cast, no cooldown. Outside a fight, a magic class with a Spell Book tries to learn it. */
    fun readScroll(index: Int) {
        if (index !in run.inventory.indices) return
        if (!run.inCombat) { learnScroll(index); return }
        if (riddle != null || rhythm != null || medusaChoice) return
        if (run.enemy?.let { TimeDescender.isClock(it) } == true) {
            Speech.announce("Only Attack, Heavy Strike and Defend work against The Clock.")
            return
        }
        spellDone(Spells.read(run, index, dice, game.wallet, options = Combat.Options(settings.classTraits)))
    }

    private fun learnScroll(index: Int) {
        // 12.8: a second tap after the scroll was used is ignored, not a crash.
        if (index !in run.inventory.indices) return
        val r = run
        val item = r.inventory[index]
        val entry = item.extra["spellId"].asString()?.let { Spells.entry(it) } ?: return
        val ch = character
        if (!Spells.hasBook(ch) || !(Spells.isMagic(ch.cls) || Subclasses.has(r, "pure-magic"))) {
            Speech.announce("${item.name}. Read it in combat to cast it once." + if (Spells.isMagic(ch.cls)) " With a Spell Book you could learn it." else "")
            return
        }
        r.inventory.removeAt(index)
        val copy = ch.copy(extra = ch.extra.toMutableMap())
        // A scroll in hand costs nothing more to try.
        val (res, _) = Spells.buy(entry, copy, entry.cost, r.subclass, dice)
        val msg = when (res) {
            Spells.Purchase.LEARNED -> {
                val ids = Spells.learned(copy)
                game.updateCharacter(characterIndex) { Spells.setLearned(ids, it) }
                r.learnedSpells = ids
                "✨ ${entry.name} learned permanently! It is now in your spell book."
            }
            Spells.Purchase.ALREADY_KNOWN -> {
                r.inventory.add(index, item)
                "You already know ${entry.name}. Read it in combat to cast it once."
            }
            else -> "📜 Failed to learn ${entry.name}. The scroll dissolved."
        }
        Sfx.named(if (res == Spells.Purchase.LEARNED) "sfx-unlock" else "sfx-select")
        add(msg)
        persist()
        bump()
        Speech.announce(msg)
    }

    /** [gun]: a shot has its own sound (GunBelt). */
    private fun spellDone(result: TurnResult, gun: Boolean = false) {
        val r = run
        if (!result.acted) {
            Speech.announce(result.announcement ?: "You can't cast that now.")
            return
        }
        result.log.forEach { add(it) }
        track(r, result)
        if (!gun) Sfx.named(if (result.playerDamage > 0) "sfx-crit" else "sfx-unlock")
        if ((result.enemyDamage ?: 0) > 0) Sfx.named("sfx-hurt")
        var spoken = result.announcement ?: result.log.joinToString(" ")
        if (r.spellCooldown > 0) spoken += " Spells ready again in ${r.spellCooldown} turns."
        spoken += rewardFallen(result.alsoDefeated, r)
        if (r.fight.loseRealityUntil > 0) startRealityClock()
        // Fled, the enemy fled, the enemy died or you died: the same as an attack.
        if (afterTurn(result, spoken)) return
        if (r.isDead) { playerDied("a spell gone wrong", spoken); return }
        result.bossPhaseMessage?.let { if (it !in spoken) spoken += " $it" }
        finish(Phase.fighting, spoken)
    }

    /** Lose Reality: a warning each minute, and the end when time's up. */
    private var realityRunning = false

    private fun startRealityClock() {
        if (realityRunning) return
        realityRunning = true
        main.postDelayed(::realityTick, 60_000)
    }

    private fun realityTick() {
        val until = run.fight.loseRealityUntil
        if (until <= 0 || !run.inCombat) { realityRunning = false; return }
        val left = kotlin.math.ceil((until - System.currentTimeMillis() / 1000.0) / 60).toInt()
        if (left > 0) {
            val line = "Reality slipping. $left minute${if (left == 1) "" else "s"} remaining."
            add("🌀 $line")
            Speech.announce(line)
            main.postDelayed(::realityTick, 60_000)
            return
        }
        realityRunning = false
        run.hp = 0
        run.inCombat = false
        add("🌀 You ceased to exist.")
        playerDied("Lose Reality", "Time is up. You ceased to exist.")
    }

    /** The Arcane Shop during a run: run gold (and your saved gold with it). */
    fun buySpell(entry: SpellEntry): String {
        val r = run
        val ch = character.copy(extra = character.extra.toMutableMap())
        val (res, item) = Spells.buy(entry, ch, r.gold, r.subclass, dice)
        val msg = when (res) {
            Spells.Purchase.TOO_POOR -> "Not enough gold. Need ${entry.cost} gold."
            Spells.Purchase.ALREADY_HAVE_BOOK -> "You already have a Spell Book."
            Spells.Purchase.ALREADY_KNOWN -> "You already know ${entry.name}."
            Spells.Purchase.BOOK -> "📖 Spell Book acquired. Magic classes can now learn spells permanently."
            Spells.Purchase.LEARNED -> "✨ ${entry.name} learned permanently! It is now in your spell book."
            Spells.Purchase.FAILED_TO_LEARN -> "📜 Failed to learn ${entry.name}. The scroll dissolved."
            Spells.Purchase.SCROLL -> "${entry.name} added to inventory. One time use in combat."
        }
        if (res !in setOf(Spells.Purchase.TOO_POOR, Spells.Purchase.ALREADY_HAVE_BOOK, Spells.Purchase.ALREADY_KNOWN)) {
            Sfx.named("sfx-purchase")
            r.gold -= entry.cost
            game.wallet.spendGold(entry.cost)
            item?.let { r.inventory.add(it) }
            r.learnedSpells = Spells.learned(ch)
            game.updateCharacter(characterIndex) {
                ch.extra["spellBook"]?.let { v -> it.extra["spellBook"] = v }
                ch.extra["learnedSpells"]?.let { v -> it.extra["learnedSpells"] = v }
            }
            add(msg)
        }
        persist()
        bump()
        return msg
    }

    /** 12.5: rearranging the Spell Book in a run (kept on the hero too). */
    fun moveSpell(id: String, by: Int) {
        val r = run
        val (ids, to) = Spells.move(r.learnedSpells, id, by) ?: return
        Sfx.named("sfx-select")
        r.learnedSpells = ids
        game.updateCharacter(characterIndex) {
            val hero = Spells.learned(it)
            if (id in hero) Spells.setLearned(ids.filter { s -> s in hero } + hero.filter { s -> s !in ids }, it)
        }
        persist()
        bump()
        Speech.announce("${Spells.entry(id)?.name ?: "Spell"} moved ${if (by < 0) "up" else "down"}. Now position ${to + 1} of ${ids.size}.")
    }

    // MARK: The Time Descender

    /** The Clock is striking: your buttons wait for the pause. */
    var clockTicking by mutableStateOf(false); private set
    private var clockWindow = false
    /** Bumped to cancel the clock's pending strikes. */
    private var clockGen = 0

    /** Phase two: the Descender falls and The Clock begins. */
    private fun startClock(spoken: String) {
        val r = run
        r.enemy = TimeDescender.clock
        r.inCombat = true
        r.defending = false
        phase = Phase.fighting
        add("⚡ Switching to Phase 2. The Clock.")
        persist()
        bump()
        if (TimeDescender.hasChronoArmor(r)) {
            clockWindow = true
            add("✨ Chrono Armor resonates. The clock's power is nullified.")
            Speech.announce("$spoken Switching to Phase 2. The Clock. Your Chrono Armor negates the clock. Strike freely.", 0.6)
            return
        }
        Speech.announce("$spoken Switching to Phase 2. The Clock. It strikes 3 times, 5 seconds apart. You cannot act until it pauses. Then strike once.", 0.6)
        clockCycle(4.0)
    }

    private fun onClock() = phase == Phase.fighting && run.enemy?.let { TimeDescender.isClock(it) } == true

    /** Three strikes, 5 seconds apart, then the window. */
    private fun clockCycle(delay: Double) {
        val gen = ++clockGen
        clockWindow = false
        clockTicking = true
        fun later(seconds: Double, then: () -> Unit) =
            main.postDelayed({ if (gen == clockGen && onClock()) then() else if (gen == clockGen) clockTicking = false }, (seconds * 1000).toLong())
        later(delay) {
            add("⏰ The clock begins.")
            Speech.announce("The clock begins.")
            fun strike(n: Int) {
                later(5.0) {
                    if (n > 3) {
                        clockTicking = false
                        clockWindow = true
                        add("⏱ The clock pauses. Attack now.")
                        Speech.announce("The clock pauses. Your turn. Attack precisely. Heavy strike may miss.")
                        return@later
                    }
                    val hit = TimeDescender.tick(run, dice)
                    val line = "⏰ Tick $n of 3. The clock strikes for $hit. HP: ${run.hp} of ${run.maxHp}."
                    add(line)
                    Tones.clockStrike()
                    if (run.isDead) {
                        clockTicking = false
                        playerDied("The Clock", line)
                        // Revived (a Phoenix Feather, a life): the clock starts over.
                        if (!run.isDead && onClock()) clockCycle(3.0)
                        return@later
                    }
                    persist()
                    bump()
                    Speech.announce(line)
                    strike(n + 1)
                }
            }
            strike(1)
        }
    }

    private fun clockHit(action: PlayerAction) {
        if (!clockWindow) {
            Speech.announce(if (clockTicking) "The clock is striking. Wait for it to pause." else "Wait for the clock.")
            return
        }
        if (action == PlayerAction.flee) {
            Speech.announce("You cannot flee from The Clock.")
            return
        }
        val r = run
        val line = TimeDescender.strike(r, action == PlayerAction.heavy, action == PlayerAction.defend, dice)
        Sfx.named(if (line.startsWith("Miss")) "sfx-heavy-miss" else if (action == PlayerAction.defend) "sfx-select" else "sfx-attack")
        add(line)
        if (r.enemy?.isDead == true) { clockVictory(line); return }
        persist()
        bump()
        if (TimeDescender.hasChronoArmor(r)) { Speech.announce(line); return }
        Speech.announce("$line The clock endures. Another cycle begins.")
        clockCycle(2.0)
    }

    private fun clockVictory(spoken: String) {
        clockGen++
        clockTicking = false
        clockWindow = false
        val r = run
        val levelBefore = r.level
        val (gold, armor) = TimeDescender.victory(r, game.store, dice)
        game.wallet.addGold(gold)
        r.kills += 1
        achievements.increment("timeDescenderDefeated")
        Sfx.named("sfx-victory")
        achievements.trackGlobal("totalKills")
        achievements.check()
        var msg = "⏳ The Time Descender crumbles. Time flows normally again. +$gold gold, +120 XP."
        if (armor) msg += " ✨ LEGENDARY DROP: Chrono Armor! The clock will never bind you again."
        add(msg)
        if (r.level > levelBefore) {
            levelUp = r.level
            if (r.skillChoices.isEmpty()) Skills.offer(r, dice)
            msg += " Level up! You are now level ${r.level}."
        }
        finish(if (r.roomsOnFloor >= r.floorRoomsNeeded && r.roomsOnFloor > 0) Phase.floorCleared else Phase.exploring, "$spoken $msg")
    }

    // MARK: Medusa

    /** Medusa is down: raise the shield or lower it. */
    var medusaChoice by mutableStateOf(false); private set
    private var medusaResolved = false

    /** Raise the shield: she turns to stone, and it's a normal kill. */
    fun medusaRaise() {
        val e = run.enemy
        if (!medusaChoice || e == null) return
        medusaChoice = false
        medusaResolved = true
        val line = "You raise the shield. The gaze reflects. Medusa turns to stone."
        add(line)
        enemyDefeated(e, line)
    }

    /** Lower the shield: mercy. She walks with you until her father is found. */
    fun medusaLower() {
        if (!medusaChoice) return
        medusaChoice = false
        val r = run
        val line = Medusa.spare(r)
        add(line)
        var said = line
        if ("medusa-spirit" !in earnedSpirits) {
            earnSpirit("medusa-spirit")
            add("✦ Medusa spirit unlocked permanently. She guards those who showed her mercy.")
            said += " Medusa spirit unlocked permanently. She guards those who showed her mercy."
        }
        achievements.increment("medusaMercy")
        Sfx.named("sfx-unlock")
        achievements.check()
        finish(if (r.roomsOnFloor >= r.floorRoomsNeeded && r.roomsOnFloor > 0) Phase.floorCleared else Phase.exploring, said)
    }

    /** She Still Looks: the run ends with Medusa still searching for her father. */
    private fun medusaStillLooking(r: Run) {
        if (!Medusa.walksWithYou(r)) return
        achievements.increment("medusaStillLooks")
        achievements.check()
        add("🐍 Medusa never found her father. She still looks for him.")
    }

    private fun finish(newPhase: Phase, spoken: String) {
        val r = run
        // When the screen changes, TalkBack moves to the new screen's first
        // button: wait a moment so it doesn't cut this off.
        val screenChanges = newPhase != phase
        val lowHp = r.hp > 0 && r.hp * 4 <= r.maxHp && lastHp * 4 > r.maxHp
        if (lowHp) Sfx.named("sfx-sanity-warning")
        phase = newPhase
        if (newPhase == Phase.fighting) Sfx.stopWalk()  // The hunter's steps wait for the fight.
        lastHp = r.hp
        persist()
        eventText = spoken
        bump()
        var spoken = spoken
        val g = r.roomGraph
        val exits = exitsText
        if (newPhase == Phase.exploring && g != null && exits != null && r.stalker == null && r.conductor == null && g.exitsText !in movePrefix + spoken) {
            spoken += " $exits"
            Spatial.exitCues(g.here, after = 2.5)
        }
        Speech.announce(movePrefix + spoken + (if (lowHp) " Warning: low HP." else "") + takeHunterLine(), if (screenChanges) 0.6 else 0.0)
        movePrefix = ""
        if (newPhase == Phase.exploring || newPhase == Phase.floorCleared) hunterAfterRoom()
        if (newPhase == Phase.fighting && r.fight.rhythmDue && rhythm == null) startRhythm()
    }

    private fun track(r: Run, result: TurnResult) {
        if (result.playerDamage > 0) {
            r.floorStats.damageDealt += result.playerDamage
            r.floorStats.bestHit = maxOf(r.floorStats.bestHit, result.playerDamage)
            r.bestHit = maxOf(r.bestHit, result.playerDamage)
            achievements.trackGlobal("totalDmgDealt", result.playerDamage.toDouble())
        }
        result.enemyDamage?.let { if (it > 0) r.floorStats.damageTaken += it }
    }

    /** addJournalEntry: the line goes in the run's journal and the character's. */
    private fun journal(text: String) {
        val r = run
        val d = LocalDate.now()
        r.journalLog = JournalEntry.trimmed(r.journalLog + JournalEntry("${d.monthValue}/${d.dayOfMonth} Floor ${r.floor}", text))
        val entries = JsonArray(r.journalLog.map { JsonObject(mapOf("time" to JsonPrimitive(it.time), "text" to JsonPrimitive(it.text))) })
        game.updateCharacter(characterIndex) { it.extra["journal"] = entries }
    }

    private fun persist() {
        if (phase == Phase.victory || phase == Phase.defeat || characterGone) return
        game.saveRun(run, characterIndex)
    }

    private fun bump() { version++ }

    private fun add(text: String) {
        log.add(0, text)
        if (log.size > 200) log.removeAt(log.size - 1)
    }

    // MARK: Bounties

    private fun bountyKill(e: Enemy, r: Run): String {
        CommunityEnemies.id(e)?.let { CommunityEnemyStore.killed(game, it) }
        return bounty(Bounties.Event.Kill(e.name, e.isElite, e.isBoss, r.dungeon))
    }
    /** Counts toward the active bounty; pays it out when done. */
    private fun bounty(ev: Bounties.Event): String {
        val done = Bounties.record(ev, game.store)
        bountyBanner = Bounties.banner(game.store)
        val b = done ?: return ""
        Bounties.complete(b, game.store, game.wallet)
        achievements.check()
        add("📋 Bounty Complete! ${b.title}. +${b.gold} gold, +${b.trophies} trophies.")
        Sfx.play(R.raw.sfx_unlock)
        return " Bounty complete! ${b.title} finished. You earned ${b.gold} gold and ${b.trophies} ${if (b.trophies == 1) "trophy" else "trophies"}."
    }

    // MARK: Challenges

    /** The Gauntlet: the next dungeon at once, same character, HP as it is. */
    private fun gauntletNext(stage: Int, spoken: String) {
        val r = run
        val d = dice
        achievements.record(GameEvent.RunWon(r, r.diedThisRun, System.currentTimeMillis() / 1000.0 - r.startedAt))
        game.recordFirstClear(r)
        val next = Challenges.gauntlet[stage]
        r.gauntletStage = stage
        r.dungeon = next
        r.weather = Weather.roll(next, d)
        r.floor = 1
        r.roomsOnFloor = 0
        r.floorRoomsNeeded = RunModifiers.rooms(Rooms.roomsNeeded(1, r.difficulty, dice = d), r)
        r.upcomingRooms = emptyList()
        r.guardianDone = false
        r.enemy = null
        r.foes = emptyList()
        r.inCombat = false
        r.hpAtFloorStart = r.hp
        r.floorStats = FloorStats(goldStart = r.gold)
        Encounters.planFloor(r, d)
        r.roomGraph = if (threeD) RoomGraph.generate(r.floorRoomsNeeded, d) else null
        shop = emptyList()
        roomTitle = Rooms.floorName(1, next)
        roomText = ""
        val left = Challenges.gauntlet.size - stage
        add("⚔ Dungeon $stage of ${Challenges.gauntlet.size} cleared! Entering $next. HP carries over.")
        if (r.roomGraph != null) Spatial.descent()
        finish(Phase.exploring, "$spoken Dungeon $stage cleared! Entering $next. $left ${if (left == 1) "dungeon remains" else "dungeons remain"}. HP ${r.hp} of ${r.maxHp} carries over.")
    }

    /** The end of a Challenge: the Gauntlet's crown, the ladder's score or the Daily Dungeon's time. */
    private fun challengeDone(): String? {
        val r = run
        r.communityDungeon?.let { cd ->
            CommunityDungeonStore.cleared(game, cd.id)
            return "${cd.name} is conquered! ${cd.creator} built it; you beat it. Give it a like in Community Dungeons if you enjoyed it."
        }
        if (r.gauntletStage != null) {
            achievements.trackGlobal("gauntletClears")
            achievements.award("gauntlet_champion")
            game.store.setItem("dd_gauntlet_best", System.currentTimeMillis().toString())
            return "THE GAUNTLET IS COMPLETE! All ${Challenges.gauntlet.size} dungeons cleared. You are the Gauntlet Champion. Title unlocked: Gauntlet Champion."
        }
        if (r.weeklyKey != null) return weeklyDone(r, cleared = true)
        r.dailyKey?.let { key ->
            val time = Challenges.time(System.currentTimeMillis() / 1000.0 - r.dailyStart)
            if (game.store.getItem(key) != null) return "Daily Dungeon cleared again in $time. Your first time today stands."
            game.store.setItem(key, time)
            achievements.trackGlobal("dailyDungeonClears")
            achievements.award("ach-daily-dungeon")
            return "Daily Dungeon complete! Time: $time. Come back tomorrow for a new challenge."
        }
        return null
    }

    /** The Weekly Ladder's score, kept if it's your best this week. The online ladder comes with the online work. */
    private fun weeklyDone(r: Run, cleared: Boolean): String? {
        val key = r.weeklyKey ?: return null
        val score = Challenges.weeklyScore(r.floor, r.kills, cleared)
        val best = Challenges.recordWeekly(score, key, game.store)
        game.pass(BattlePass.Event.WeeklyLadderRun)
        val msg = "📆 Weekly Ladder score: $score." + if (best) " Your best this week!" else " Your best this week is ${Challenges.weeklyBest(game.store)}."
        add(msg)
        return msg
    }

    /** The Challenges (ChallengesView): the next run started is one of these. */
    enum class Challenge { gauntlet, daily, weekly, community, lair }

    companion object {
        /** Set by the Challenges screen just before it opens the dungeon. */
        var pendingChallenge: Challenge? = null
        /** Set by Community Dungeons just before it opens the dungeon. */
        var pendingCommunity: CommunityDungeons.Dungeon? = null
        /** 12.6: set by Heists just before it opens the dungeon. */
        var pendingLair: Lair.Raid? = null
        private const val ECHO_GAP = 750L
        private const val CONDUCTOR_MET = "swift_conductor_met"
        private const val CONDUCTOR_PAGES = "swift_conductor_pages"
        /** Dungeon intros shown since the app opened. */
        private val introShown = mutableSetOf<String>()

        /** Ends text with exactly one full stop. */
        fun sentence(text: String): String {
            val t = text.trim()
            return if (t.endsWith(".") || t.endsWith("!") || t.endsWith("?")) t else "$t."
        }
    }
}
