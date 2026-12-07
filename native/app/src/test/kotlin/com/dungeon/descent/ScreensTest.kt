package com.dungeon.descent

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import org.junit.Assert.assertTrue
import com.dungeon.descent.core.CommunityEnemies
import org.junit.rules.ExternalResource
import org.junit.Rule
import androidx.work.testing.WorkManagerTestInitHelper
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Plays through the real screens: create a character, enter the dungeon, take a few steps. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScreensTest {
    /** Before the app opens: a fresh shared GameModel, the work scheduler, and notifications allowed. */
    @get:Rule(order = 0) val fresh = object : ExternalResource() {
        override fun before() {
            val app = RuntimeEnvironment.getApplication()
            GameModel.forgetShared()
            VoidReaperLive.reset()
            WorkManagerTestInitHelper.initializeTestWorkManager(app)
            shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()


    /** Every button TalkBack can reach says something. */
    private fun assertEveryButtonIsLabelled(where: String) {
        val nodes = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        val silent = nodes.filter { n ->
            val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
            val desc = n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("").orEmpty()
            // Merged children count too (a button's Text inside it).
            val childText = n.children.joinToString("") { c ->
                c.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
            }
            (text + desc + childText).isBlank()
        }
        assertTrue("$where: ${silent.size} button(s) with nothing for TalkBack to say", silent.isEmpty())
    }

    @Test fun createAPlayAndLeave() {
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        assertTrue(rule.onAllNodes(isHeading()).fetchSemanticsNodes().size >= 6)
        assertEveryButtonIsLabelled("Character creation")

        rule.onNode(hasSetTextAction()).performTextInput("Tester")
        rule.onNodeWithText("Ranger").performScrollTo().performClick()
        rule.onNodeWithText("Create character").performScrollTo().performClick()

        rule.onNodeWithText("Tester").assertExists()
        assertEveryButtonIsLabelled("Character list")
        rule.onNodeWithContentDescription("Play Tester", substring = true).performScrollTo().performClick()

        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Floor 1", substring = true)).assertExists()
        assertEveryButtonIsLabelled("Dungeon")
        // A few rooms: whatever comes, the screen keeps a way forward.
        repeat(6) {
            val north = rule.onAllNodesWithText("North")
            if (north.fetchSemanticsNodes().isNotEmpty()) north.onFirst().performClick()
            else clickFirstOf(rule.onAllNodes(hasClickAction()))
            assertEveryButtonIsLabelled("Dungeon, step $it")
        }
        rule.onNodeWithContentDescription("Open inventory", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Inventory")
    }

    @Test fun blacksmithAndSpellsInARun() {
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Smith")
        rule.onNodeWithText("Create character").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Play Smith", substring = true).performScrollTo().performClick()

        rule.onNodeWithContentDescription("Open blacksmith", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Blacksmith", substring = true)).assertExists()
        for (tab in listOf("Upgrade", "Weapons", "Armor", "Sell", "Inventory", "Reforge", "Guns")) {
            rule.onAllNodesWithText(tab, substring = true).onFirst().performScrollTo().performClick()
            assertEveryButtonIsLabelled("Blacksmith, $tab tab")
        }
        rule.onNodeWithContentDescription("Close blacksmith").performScrollTo().performClick()

        rule.onNodeWithContentDescription("Open your home", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("🏠 Your Home")).assertExists()
        for (tab in listOf("Minions", "Forge", "Alchemy", "Vendor", "Guns", "Home")) {
            rule.onAllNodesWithText(tab, substring = true).onFirst().performScrollTo().performClick()
            assertEveryButtonIsLabelled("Home, $tab tab")
        }
        rule.onNodeWithContentDescription("Close home and return to dungeon").performScrollTo().performClick()

        rule.onNodeWithContentDescription("Open Arcane Shop", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Arcane Shop", substring = true)).assertExists()
        assertEveryButtonIsLabelled("Arcane Shop")
        rule.onNodeWithContentDescription("Open Spell Book", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Spell Book")
        rule.onNodeWithContentDescription("Back to the dungeon").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Open blacksmith", substring = true).assertExists()
    }

    @Test fun statsSkillsSpiritsAndFlee() {
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Pages")
        rule.onNodeWithText("Create character").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Play Pages", substring = true).performScrollTo().performClick()

        rule.onNodeWithContentDescription("View character stats").performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Combat Stats")).assertExists()
        assertEveryButtonIsLabelled("Stats")
        rule.onNodeWithContentDescription("Close stats").performScrollTo().performClick()

        rule.onNodeWithContentDescription("Open skill book", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("📖 Skill Book")).assertExists()
        assertEveryButtonIsLabelled("Skill book")
        rule.onNodeWithContentDescription("Close skill book").performScrollTo().performClick()

        rule.onNodeWithContentDescription("Your spirits", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("✨ Your Spirits")).assertExists()
        assertEveryButtonIsLabelled("Spirits")
        rule.onNodeWithContentDescription("Close spirits").performScrollTo().performClick()

        rule.onNodeWithContentDescription("Flee the dungeon and return to character select").performScrollTo().performClick()
        rule.onNodeWithText("Keep Fighting").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Flee the dungeon and return to character select").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Flee the dungeon and return to the character list").performScrollTo().performClick()
        rule.onNodeWithText("Pages").assertExists()
    }

    @Test fun settingsHideTheCommandCenterAndResetEverything() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Doomed")
        rule.onNodeWithText("Create character").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Command Center:", substring = true).performScrollTo().assertExists()
        rule.onNodeWithContentDescription("Settings", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("⌨️ Command Center", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Repair dungeon unlocks now").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Reset game, delete all progress permanently").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Cancel, keep all progress").performClick()
        assertTrue("kept", game.characters.size == 1)
        rule.onNodeWithContentDescription("Reset game, delete all progress permanently").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Confirm reset, delete everything permanently").performClick()
        assertTrue("everything is gone", game.characters.isEmpty() && game.store.getItem("dd_command_center") == null)
        // Back on the menu, the Command Center shows again (its setting was reset too).
        rule.onNodeWithContentDescription("Command Center:", substring = true).performScrollTo().assertExists()
        rule.onNodeWithText("No characters yet", substring = true).assertExists()
    }

    @Test fun settingsTurnOn3DMode() {
        rule.onNodeWithContentDescription("Settings", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("🧪 Beta Features")).assertExists()
        assertEveryButtonIsLabelled("Settings")
        rule.onNodeWithContentDescription("🧊 3D Mode", substring = true).performScrollTo().performClick()
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        assertTrue("3D Mode is on", com.dungeon.descent.core.ThreeDMode.isOn(game.store))
        rule.onNodeWithContentDescription("Sound Effects", substring = true).performScrollTo().performClick()
        assertTrue("sound effects off", !game.settings.sfxOn && !Sfx.on)
        rule.onAllNodesWithContentDescription("Close settings").onFirst().performScrollTo().performClick()

        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Echo")
        rule.onNodeWithText("Create character").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Play Echo", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Echo-location", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Audio map", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Dungeon in 3D Mode")
    }

    @Test fun theMenusOtherPlaces() {
        // A character laid to rest, for the Graveyard.
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Brom")
        rule.onNodeWithText("Create character").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Delete Brom").performScrollTo().performClick()
        rule.onAllNodesWithText("Delete").onLast().performClick()

        for ((button, heading) in listOf("Bestiary" to "📖 The Bestiary", "Graveyard" to "⚰️ The Graveyard",
            "Codex" to "📚 The Codex", "Challenges:" to "🔥 Challenges", "Arcane Shop:" to "✨ Arcane Shop", "Spell Book:" to "📖 Spell Book", "Void Mode:" to "🌑 Void Mode", "The Spire:" to "🗼 The Spire", "Bounty Board:" to "📋 The Bounty Board", "Battle Pass:" to "🏆 Battle Pass", "High score" to "🏆 High Score", "Death log" to "☠ Death Log", "Help and guide" to "❓ Help & Guide", "What's new" to "What's New", "Credits" to "Credits", "Hide and Seek:" to "🕯️ Hide and Seek", "Command Center:" to "⌨️ Command Center")) {
            rule.onNodeWithContentDescription(button, substring = true).performScrollTo().performClick()
            rule.onAllNodes(isHeading() and androidx.compose.ui.test.hasText(heading)).onFirst().assertExists()
            assertEveryButtonIsLabelled(heading)
            if (button == "Graveyard") rule.onNode(isHeading() and androidx.compose.ui.test.hasText("⚰ Brom")).assertExists()
            if (button == "Bestiary") {
                rule.onNodeWithText("Spirits").performClick()
                rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Starter Spirits")).assertExists()
            }
            rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()
        }
        rule.onNodeWithContentDescription("Quests and achievements", substring = true).performScrollTo().performClick()
        for (t in listOf("Achievements", "Quests", "Daily Challenge")) {
            rule.onAllNodesWithText(t).onFirst().performScrollTo().performClick()
            assertEveryButtonIsLabelled("Quests, $t")
        }
        rule.onNodeWithContentDescription("Register for today's Daily Challenge").performScrollTo().assertExists()
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Hall of Records", substring = true).performScrollTo().performClick()
        for (t in listOf("🏅 Milestones", "👑 Legends", "📊 Stats")) {
            rule.onNodeWithText(t).performScrollTo().performClick()
            assertEveryButtonIsLabelled("Records, $t")
        }
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Mystery Coin Shop", substring = true).performScrollTo().performClick()
        for (section in listOf("Dungeon Runs", "Endless", "Mastery", "Daily Deals")) {
            rule.onAllNodesWithText(section).onFirst().performScrollTo().performClick()
            assertEveryButtonIsLabelled("Coin Shop, $section")
        }
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Blacksmith:", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Blacksmith", substring = true)).assertExists()
        assertEveryButtonIsLabelled("Menu blacksmith")
        rule.onNodeWithContentDescription("Close blacksmith and return to main menu").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Create a new character").assertExists()
    }

    @Test fun theChroniclesAndTheCharacterMenu() {
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Ada")
        rule.onNodeWithText("Create character").performScrollTo().performClick()

        rule.onNodeWithContentDescription("The Chronicles", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Chronicles, Lore")
        rule.onNodeWithText("Library").performClick()
        assertEveryButtonIsLabelled("Chronicles, Library")
        val first = com.dungeon.descent.core.ChroniclesData.library(GameModel.get(RuntimeEnvironment.getApplication()).store).first().story
        rule.onNodeWithContentDescription(first.title, substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText(first.title, substring = true)).assertExists()
        rule.onNodeWithContentDescription("Close story and return to library").performScrollTo().performClick()
        assertTrue("the read counts", GameModel.get(RuntimeEnvironment.getApplication()).achievements.stat("storiesRead") >= 1.0)
        rule.onNodeWithText("Journal").performClick()
        rule.onNodeWithText("Ada has not yet descended", substring = true).assertExists()
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()

        rule.onNodeWithContentDescription("Character:", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Character")
        rule.onNodeWithContentDescription("Ironblood", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("Ada now plays on Ironblood", substring = true).assertExists()
        val c = com.dungeon.descent.core.CharacterTuning.classChoices(GameModel.get(RuntimeEnvironment.getApplication()).characters.first()).first()
        rule.onAllNodesWithContentDescription("Press to make it Ada's second class", substring = true).onFirst().performScrollTo().performClick()
        rule.onNodeWithContentDescription("Remove the second class", substring = true).performScrollTo().assertExists()
        assertTrue("the second class is $c", com.dungeon.descent.core.CharacterTuning.secondClass(GameModel.get(RuntimeEnvironment.getApplication()).characters.first()) == c)
    }

    @Test fun eventsAndTheAdventCalendar() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        game.store.setItem("dd_dev_mode", "1")
        rule.onNodeWithContentDescription("Seasonal events", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("🎃 Seasonal Events")).assertExists()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText(com.dungeon.descent.core.Events.list.first().title)).assertExists()
        assertEveryButtonIsLabelled("Events")
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()

        val gold = game.gold
        rule.onNodeWithContentDescription("Advent Calendar", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Advent")
        rule.onNodeWithContentDescription("Door 1, ready to open").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Door 1, opened: 500 gold").performScrollTo().assertExists()
        assertTrue("door 1 pays 500 gold", game.gold == gold + 500)
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()

        com.dungeon.descent.core.Events.current()?.currency?.let { cur ->
            rule.onNodeWithContentDescription("Open seasonal shop", substring = true).performScrollTo().performClick()
            rule.onNode(isHeading() and androidx.compose.ui.test.hasText(cur.shop)).assertExists()
            assertEveryButtonIsLabelled("Seasonal shop")
        }
    }

    @Test fun registeringABounty() {
        rule.onNodeWithContentDescription("Bounty Board:", substring = true).performScrollTo().performClick()
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        val first = com.dungeon.descent.core.Bounties.today(game.store, com.dungeon.descent.core.SystemDice()).first()
        rule.onNodeWithContentDescription("Register for ${first.title}").performScrollTo().performClick()
        rule.onNodeWithText("📋 Active: ${first.title}", substring = true).assertExists()
        assertEveryButtonIsLabelled("Bounty Board, active")
        rule.onNodeWithContentDescription("Abandon ${first.title}").performScrollTo().performClick()
        assertTrue("abandoned", com.dungeon.descent.core.Bounties.active(game.store) == null)
    }

    @Test fun bossRushFights() {
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Rush")
        rule.onNodeWithText("Create character").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Boss Rush:", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Boss Rush")
        rule.onNodeWithContentDescription("Begin Boss Rush").performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText(com.dungeon.descent.core.BossRush.bosses[0].name, substring = true)).assertExists()
        assertEveryButtonIsLabelled("Boss Rush fight")
        rule.onNodeWithContentDescription("Attack").performScrollTo().performClick()
        rule.onAllNodesWithText("Boss 1 of 9", substring = true).onFirst().assertExists()
    }

    @Test fun voidModeFights() {
        rule.onNodeWithContentDescription("Void Mode:", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Begin Void Mode", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Wandering Warrior", substring = true)).assertExists()
        assertEveryButtonIsLabelled("Void Mode fight")
        rule.onNodeWithContentDescription("Dark Strike", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("Turn 2", substring = true).assertExists()
    }

    @Test fun theShadowRealmAndTheSanctum() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        game.store.setItem("dd_shadow_realm_unlocked", "true")
        game.globalInventory.saveEquipped(com.dungeon.descent.core.RewardCodes.goldenSword, null)
        game.wallet.addGold(5000)
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Shade")
        rule.onNodeWithText("Create character").performScrollTo().performClick()

        rule.onNodeWithContentDescription("The Shadow Realm:", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Enter the Shadow Realm — select your character").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Begin the Shadow Realm with selected character").performScrollTo().performClick()
        assertEveryButtonIsLabelled("Shadow Realm fight")
        rule.onNodeWithContentDescription("Attack the shadow entity").performScrollTo().assertExists()
        // Leaving mid-fight counts as falling, and the run goes on the board.
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Consumed by Shadow")).assertExists()
        rule.onNodeWithText("Shade (", substring = true).assertExists()
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()

        rule.onNodeWithContentDescription("Enchanter's Sanctum", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Sanctum")
        rule.onNodeWithContentDescription("The Golden Sword (equipped weapon)", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Staggering Blow.", substring = true).performScrollTo().performClick()
        assertTrue("enchanted", com.dungeon.descent.core.Enchantments.list(game.globalInventory.equippedWeapon!!) == listOf("staggering-blow"))
        rule.onNodeWithContentDescription("Remove Staggering Blow", substring = true).performScrollTo().assertExists()
    }

    @Test fun buyingASpellBookFromTheMenu() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        game.wallet.addGold(20000)
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Sage")
        rule.onNodeWithText("Create character").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Arcane Shop:", substring = true).performScrollTo().performClick()
        val bookEntry = com.dungeon.descent.core.Spells.shop.first { it.spellId == null }
        rule.onNodeWithContentDescription("${bookEntry.name}.", substring = true).performScrollTo().performClick()
        assertTrue("the hero has a spell book", com.dungeon.descent.core.Spells.hasBook(game.characters.first { it.name == "Sage" }))
        rule.onNodeWithContentDescription("Open Spell Book", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("📖 Spell Book")).assertExists()
        assertEveryButtonIsLabelled("Menu spell book")
    }

    @Test fun diggingInTheMine() {
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Delver")
        rule.onNodeWithText("Create character").performScrollTo().performClick()
        rule.onNodeWithContentDescription("The Mine:", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Mine entrance")
        rule.onNodeWithContentDescription("Enter the mine").performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Depth 1", substring = true)).assertExists()
        assertEveryButtonIsLabelled("Mine")
        rule.onNodeWithContentDescription("Dig").performScrollTo().performClick()
        rule.onNodeWithText("⛏ Digging…").assertExists()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        rule.waitForIdle()
        rule.onAllNodesWithText("⛏ Digging…").assertCountEquals(0)
        // Nothing carried yet past one dig at most: leaving may ask first, then goes home.
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()
        if (rule.onAllNodesWithContentDescription("Back to the main menu").fetchSemanticsNodes().isNotEmpty() &&
            rule.onAllNodesWithContentDescription("Enter the mine").fetchSemanticsNodes().isEmpty() &&
            rule.onAllNodesWithContentDescription("The Mine:", substring = true).fetchSemanticsNodes().isEmpty())
            rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()
        rule.onNodeWithContentDescription("The Mine:", substring = true).assertExists()
    }

    @Test fun hideAndSeekAndTheCommandCenter() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        val gold = game.wallet.gold
        // The Daily Descent badge, and claiming it.
        rule.onNodeWithContentDescription("Daily Descent. Day 1 reward ready. Open to claim.").performScrollTo().performClick()
        assertEveryButtonIsLabelled("Daily Descent")
        rule.onNodeWithContentDescription("Claim your daily reward").performScrollTo().performClick()
        assertTrue("the gold came", game.wallet.gold > gold)
        rule.onNodeWithText("Today's reward is claimed", substring = true).assertExists()
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Daily Descent. Day 1 streak. Already claimed today. Come back tomorrow.").performScrollTo().assertExists()

        rule.onNodeWithContentDescription("Hide and Seek:", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Begin Hide and Seek alone").performScrollTo().performClick()
        assertEveryButtonIsLabelled("Hide and Seek")
        rule.onNodeWithContentDescription("Hide and try to lose the thing following you").performScrollTo().performClick()
        rule.onAllNodesWithText("rooms away", substring = true).onFirst().assertExists()
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()

        rule.onNodeWithContentDescription("Command Center:", substring = true).performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("gold")
        rule.onNodeWithContentDescription("Run the command").performScrollTo().performClick()
        rule.onAllNodesWithText("${game.wallet.gold}", substring = true).onFirst().assertExists()
        rule.onNodeWithContentDescription("Go to Spire").performScrollTo().performClick()
        rule.onAllNodes(isHeading() and androidx.compose.ui.test.hasText("🗼 The Spire")).onFirst().assertExists()
    }

    @Test fun trackingInTheHuntingGrounds() {
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Ranger")
        rule.onNodeWithText("Create character").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Bounty Board:", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Enter the Hunting Grounds", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("🌲 Hunting Grounds")).assertExists()
        assertEveryButtonIsLabelled("Hunting Grounds")
        rule.onNodeWithContentDescription("Free hunt, a random beast").performScrollTo().performClick()
        assertEveryButtonIsLabelled("Tracking")
        rule.onNodeWithContentDescription("Listen. Its call comes from where it is").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Sneak north").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Give up the hunt").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Send hunter into the forest").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Call hunter back from the forest").performScrollTo().performClick()
        rule.onAllNodesWithText("Hunt ended.", substring = true).onFirst().assertExists()
    }

    @Test fun chattingReportingAndBlocking() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        val posted = mutableListOf<Map<String, Any>>()
        game.chatBackend = object : ChatBackend {
            override fun listen(onList: (List<GlobalChat.Message>) -> Unit, onError: () -> Unit): () -> Unit {
                onList(listOf(GlobalChat.Message("m1", "Troll", "hello there", System.currentTimeMillis() - 120_000.0, false)))
                return {}
            }
            override fun post(fields: Map<String, Any>, onError: () -> Unit) { posted += fields }
        }
        rule.onNodeWithContentDescription("Global Chat:", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Chat")
        rule.onNodeWithContentDescription("Troll said hello there. 2m ago").assertExists()
        rule.onNode(hasSetTextAction()).performTextInput("x")
        rule.onNodeWithContentDescription("Set username").performScrollTo().performClick()
        rule.onNodeWithText("Username must be at least 2 characters.").assertExists()
        rule.onNode(hasSetTextAction()).performTextInput("ena")
        rule.onNodeWithContentDescription("Set username").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Good class, assassin")
        rule.onNodeWithContentDescription("Send message").performScrollTo().performClick()
        rule.onNodeWithText("I agree").performClick()
        assertTrue("sent once, as xena", posted.size == 1 && posted[0]["username"] == "xena" && posted[0]["message"] == "Good class, assassin")
        rule.onNodeWithContentDescription("Block Troll").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Block Troll, confirm").performClick()
        rule.onAllNodesWithContentDescription("Troll said hello there.", substring = true).assertCountEquals(0)
    }

    /** The database's void_reaper record, in memory. */
    private class MemoryRecord(var value: Map<String, Any?>?) : SharedRecord {
        val watchers = mutableListOf<(Map<String, Any?>?) -> Unit>()
        override fun observe(onValue: (Map<String, Any?>?) -> Unit): () -> Unit { watchers += onValue; onValue(value); return {} }
        override fun transact(change: (Map<String, Any?>) -> Map<String, Any?>?, done: (Boolean, Boolean, Map<String, Any?>?) -> Unit) {
            val out = value?.let(change)
            if (out == null) { done(false, false, value); return }
            value = out
            done(false, true, out)
            watchers.forEach { it(out) }
        }
        override fun seedIfEmpty(value: Map<String, Any?>) { if (this.value == null) this.value = value }
    }

    @Test fun fightingTheVoidReaper() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        val posts = mutableListOf<Map<String, Any>>()
        game.chatBackend = object : ChatBackend {
            override fun listen(onList: (List<GlobalChat.Message>) -> Unit, onError: () -> Unit): () -> Unit = {}
            override fun post(fields: Map<String, Any>, onError: () -> Unit) { posts += fields }
        }
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Paladin")
        rule.onNodeWithText("Create character").performScrollTo().performClick()
        val now = System.currentTimeMillis().toDouble()
        val record = MemoryRecord(mapOf("awake" to true, "awakenedAt" to now - 3_600_000, "countdownStart" to now - 9e8,
            "targetWakeDate" to now - 3_600_000, "currentHp" to 5000L, "totalHp" to 5000L, "defeated" to false, "killCount" to 0L))
        rule.runOnUiThread { VoidReaperLive.start(game, record) }
        rule.onNodeWithText("THE VOID REAPER AWAKENS", substring = true).performScrollTo().assertExists()
        rule.onNodeWithContentDescription("Face the Void Reaper, the world boss", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Void Reaper choose")
        rule.onNodeWithContentDescription("Face the Void Reaper").performScrollTo().performClick()
        assertEveryButtonIsLabelled("Void Reaper fight")
        // Swing until a blow lands on the shared HP (a heavy strike can miss).
        repeat(10) {
            if (VoidReaperLive.state!!.currentHp == 5000 && rule.onAllNodesWithContentDescription("Attack with your weapon").fetchSemanticsNodes().isNotEmpty())
                rule.onNodeWithContentDescription("Attack with your weapon").performScrollTo().performClick()
        }
        assertTrue("the shared HP went down", VoidReaperLive.state!!.currentHp < 5000)
        assertTrue("the strike is remembered for the reward", game.store.getItem("dd_vr_struck_cycle") != null)
        // A finished cycle pays everyone who struck it, once.
        val cycle = game.store.getItem("dd_vr_struck_cycle")!!.toDouble()
        val gold = game.wallet.gold
        rule.runOnUiThread {
            record.value = record.value!! + mapOf("lastDefeatedCycle" to cycle)
            record.watchers.forEach { it(record.value) }
            record.watchers.forEach { it(record.value) }
        }
        assertTrue("paid once", game.wallet.gold == gold + com.dungeon.descent.core.VoidReaper.goldReward)
    }

    @Test fun theDailyRaid() {
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Raider")
        rule.onNodeWithText("Create character").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Daily Raid:", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Raid")
        rule.onNodeWithText("💀 Hard (+50% gold)").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Begin today's raid").performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Wave 1 of 5")).assertExists()
        assertEveryButtonIsLabelled("Raid fight")
        repeat(3) {
            if (rule.onAllNodesWithContentDescription("Attack current enemy").fetchSemanticsNodes().isNotEmpty())
                rule.onNodeWithContentDescription("Attack current enemy").performScrollTo().performClick()
        }
        rule.onAllNodesWithText("Combat log").onFirst().assertExists()
    }

    /** Firestore's shared lists, in memory. */
    private class MemoryCloud : CloudStore {
        val lists = mutableMapOf<String, MutableList<Doc>>()
        override fun query(collection: String, orderBy: String?, descending: Boolean, limit: Long?,
                           whereIn: Pair<String, List<Any>>?, done: (List<Doc>?) -> Unit) {
            var l: List<Doc> = lists[collection].orEmpty()
            if (whereIn != null) l = l.filter { it.second[whereIn.first] in whereIn.second }
            if (orderBy != null) l = l.sortedByDescending { (it.second[orderBy] as? Number)?.toDouble() ?: 0.0 }
            done(if (limit != null) l.take(limit.toInt()) else l)
        }
        override fun add(collection: String, fields: Map<String, Any?>, done: (String?) -> Unit) {
            val id = "doc${lists.values.sumOf { it.size } + 1}"
            lists.getOrPut(collection) { mutableListOf() } += id to fields
            done(id)
        }
        override fun update(collection: String, id: String, fields: Map<String, Any?>, done: (Boolean) -> Unit) {
            val l = lists[collection] ?: return done(false)
            val i = l.indexOfFirst { it.first == id }.takeIf { it >= 0 } ?: return done(false)
            l[i] = id to (l[i].second + fields)
            done(true)
        }
        override fun increment(collection: String, id: String, field: String) {
            val n = ((lists[collection]?.firstOrNull { it.first == id }?.second?.get(field) as? Number)?.toLong() ?: 0) + 1
            update(collection, id, mapOf(field to n))
        }
    }

    @Test fun theObituaryAndGraveGifts() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        val cloud = MemoryCloud()
        game.cloud = cloud
        cloud.add("deaths", mapOf("name" to "Mortarion", "dungeon" to "The Crypt", "killedBy" to "a lich", "floor" to 7L,
            "timestamp" to System.currentTimeMillis() - 7_200_000))
        rule.onNodeWithContentDescription("Obituary, see recent deaths", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Obituary")
        rule.onNodeWithContentDescription("Mortarion fell on Floor 7 of The Crypt, slain by a lich. 2h ago").assertExists()
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()

        // A death here goes to the Obituary and becomes this device's grave; a gift left at it is collected.
        val r = com.dungeon.descent.core.Run(com.dungeon.descent.core.PlayerCharacter.create("Fallen", "Warrior", "Human", "Blacksmith",
            com.dungeon.descent.core.GameData.dungeons[0], com.dungeon.descent.core.Difficulty.WANDERER))
        rule.runOnUiThread { game.recordDeath(r, "a rat") }
        val mine = com.dungeon.descent.core.Graves.mine(game.store)
        assertTrue("posted and remembered", cloud.lists["deaths"]!!.size == 2 && mine.size == 1)
        cloud.add("graveGifts", mapOf("graveId" to mine[0], "from" to "Kind Soul", "gold" to 50L, "coins" to 0L, "timestamp" to 1L))
        val gold = game.wallet.gold
        rule.runOnUiThread { Cloud.collectGraveGifts(game) }
        assertTrue("the gift's gold came", game.wallet.gold == gold + 50)
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("🕯 Gifts at Your Graves")).performScrollTo().assertExists()
        rule.onNodeWithContentDescription("Dismiss the grave gifts").performScrollTo().performClick()
        rule.onAllNodesWithText("🕯 Gifts at Your Graves").assertCountEquals(0)
    }

    @Test fun theWorldBossTheTournamentAndTheAccount() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        val cloud = MemoryCloud()
        game.cloud = cloud
        val day = com.dungeon.descent.core.WorldBoss.day()
        cloud.add("tournament/${day.season}/scores", mapOf("uid" to "u1", "email" to "Slayer", "score" to 1234L))
        rule.onNodeWithContentDescription("Daily World Boss", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("World Boss")
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText(day.boss.name)).assertExists()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("🏆 Today's Top Damage")).performScrollTo().assertExists()
        rule.onNodeWithText("1. Slayer — 1,234").performScrollTo().assertExists()
        rule.onNodeWithText("Sign in (Settings, Account)", substring = true).performScrollTo().assertExists()
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()

        rule.onNodeWithContentDescription("Tournament, compete", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Tournament")
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Choose Your Champion")).performScrollTo().assertExists()
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()

        rule.onNodeWithContentDescription("Account: sign in", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Account")
        rule.onNodeWithText("Not signed in", substring = true).assertExists()
        rule.onNodeWithContentDescription("Sign in with email and password").performScrollTo().performClick()
        rule.onNodeWithText("Please enter email and password.").performScrollTo().assertExists()
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("Email address")).performTextInput("hero@example.com")
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("Password")).performTextInput("abc")
        rule.onNodeWithContentDescription("Create new account").performScrollTo().performClick()
        rule.onNodeWithText("Password must be at least 6 characters.").performScrollTo().assertExists()
        rule.onNodeWithContentDescription("Sign in with email and password").performScrollTo().performClick()
        rule.onNodeWithText("Cloud not ready. Check your connection.").performScrollTo().assertExists()
    }

    @Test fun aPvPFightAgainstAnotherPlayer() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        val tree = MemoryTree()
        game.tree = tree
        rule.runOnUiThread { game.create(com.dungeon.descent.core.PlayerCharacter.create("Aria", "Warrior", "Human", "Blacksmith",
            com.dungeon.descent.core.GameData.dungeons[0], com.dungeon.descent.core.Difficulty.WANDERER)) }
        rule.onNodeWithContentDescription("PVP Arena", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("PVP lobby")
        rule.onNodeWithContentDescription("Select Aria for PVP battle").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Create a new PVP room and get a code to share").performScrollTo().performClick()
        val code = (tree.get("pvp_rooms") as Map<*, *>).keys.single() as String
        rule.onNodeWithContentDescription("Room code ${code.toList().joinToString(" ")}").assertExists()

        // Someone on another device joins with the code.
        val them = PvPArena(tree)
        rule.runOnUiThread { them.select(com.dungeon.descent.core.PlayerCharacter.create("Bram", "Mage", "Elf", "Blacksmith",
            com.dungeon.descent.core.GameData.dungeons[0], com.dungeon.descent.core.Difficulty.WANDERER)); them.join(code) }
        rule.onNodeWithText("Bram the Mage joined", substring = true).assertExists()
        rule.onNodeWithContentDescription("Ready to fight").performScrollTo().performClick()
        rule.runOnUiThread { them.ready() }
        rule.onNodeWithContentDescription("Bram HP", substring = true).performScrollTo().assertExists()
        assertEveryButtonIsLabelled("PVP battle")
        if (!them.myTurn) rule.onNodeWithContentDescription("Attack").performScrollTo().performClick()
        else rule.runOnUiThread { them.act(PvPArena.Action.taunt) }
        rule.onAllNodesWithText("⚔️ The battle begins!").onFirst().performScrollTo().assertExists()
        rule.onNodeWithContentDescription("Back to the main menu").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue("leaving mid-battle tells the other player", them.stage == PvPArena.Stage.over)
    }

    @Test fun buildingAndPlayingACommunityDungeon() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        val tree = MemoryTree()
        val cloud = MemoryCloud()
        game.tree = tree
        game.cloud = cloud
        CommunityEnemyStore.reset()
        CommunityDungeonStore.reset(game.context)
        cloud.add(CommunityEnemyStore.collection, mapOf("name" to "Gloomfang", "desc" to "A wolf of shadow", "type" to "common", "dungeon" to "all",
            "creator" to "Wren", "icon" to "🐺", "hp" to 30L, "atk" to 6L, "def" to 2L, "approved" to true))
        rule.runOnUiThread { game.create(com.dungeon.descent.core.PlayerCharacter.create("Aria", "Warrior", "Human", "Blacksmith",
            com.dungeon.descent.core.GameData.dungeons[0], com.dungeon.descent.core.Difficulty.WANDERER)) }
        rule.onNodeWithContentDescription("Community Dungeons", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Community browse")
        rule.onNodeWithText("No community dungeons yet", substring = true).assertExists()

        rule.onNodeWithText("Create").performClick()
        assertEveryButtonIsLabelled("Community create")
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("Dungeon name", substring = true)).performTextInput("Wolf Den")
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("Description", substring = true)).performTextInput("Mind the teeth")
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("Your name as the creator")).performTextInput("Leo")
        rule.onNodeWithContentDescription("Publish dungeon").performScrollTo().performClick()
        rule.onNodeWithText("Choose at least one enemy to roam your dungeon.").performScrollTo().assertExists()
        rule.onNodeWithContentDescription("🐺 Gloomfang — by Wren", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("🐺 Gloomfang as the boss", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Publish dungeon").performScrollTo().performClick()
        rule.onNodeWithText("I agree").performClick()
        val id = (tree.get("pvp_rooms") as Map<*, *>).keys.single() as String
        assertTrue(id.startsWith("cdun_"))

        // Browse: it's listed; like it once, then enter it.
        rule.onNodeWithContentDescription("Wolf Den, by Leo", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("Boss: 🐺 Gloomfang").performScrollTo().assertExists()
        rule.onNodeWithText("You built this one", substring = true).performScrollTo().assertExists()
        rule.onNodeWithContentDescription("Like Wolf Den").performScrollTo().performClick()
        assertTrue(tree.get("pvp_rooms/$id/likes") == 1L)
        rule.onNodeWithContentDescription("Enter Wolf Den", substring = true).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue("a play is counted", tree.get("pvp_rooms/$id/plays") == 1L)
        val run = game.savedRun(0)
        assertTrue("the run is in the community dungeon: ${run?.communityDungeon}", run?.communityDungeon?.id == id)
    }

    @Test fun communityEnemiesInTheBestiaryAndTheCreator() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        val cloud = MemoryCloud()
        game.cloud = cloud
        CommunityEnemyStore.reset()
        for ((n, who) in listOf("Gloomfang" to "Wren", "Rotjaw" to "Moss"))
            cloud.add(CommunityEnemyStore.collection, mapOf("name" to n, "desc" to "", "type" to "common", "dungeon" to "all",
                "creator" to who, "icon" to "🐺", "hp" to 30L, "atk" to 6L, "def" to 2L, "kills" to 3L, "approved" to true))
        rule.onNodeWithContentDescription("Bestiary", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("Community").performClick()
        assertEveryButtonIsLabelled("Community bestiary")
        rule.onNodeWithContentDescription("Gloomfang, created by Wren, 3 kills.", substring = true).performScrollTo().assertExists()

        // Report hides it here; blocking hides everything its maker made.
        rule.onNodeWithContentDescription("Report enemy by Wren").performScrollTo().performClick()
        rule.onNodeWithText("Send report").performClick()
        rule.onAllNodesWithContentDescription("Gloomfang, created by Wren", substring = true).assertCountEquals(0)
        assertTrue(CommunityEnemies.pool.none { it.name == "Gloomfang" })
        rule.onNodeWithContentDescription("Block Moss").performScrollTo().performClick()
        rule.onNode(androidx.compose.ui.test.hasText("Block") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick()
        rule.onNodeWithText("No community enemies to show.").performScrollTo().assertExists()

        // My Enemies needs an account.
        rule.onNodeWithContentDescription("My enemies", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("Sign in (Settings, Account) to edit your enemies", substring = true).assertExists()
        rule.onNodeWithContentDescription("Back to community enemies").performScrollTo().performClick()

        rule.onNodeWithContentDescription("Create your own community enemy").performScrollTo().performClick()
        assertEveryButtonIsLabelled("Enemy Creator")
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("Enemy name", substring = true)).performTextInput("The Hollow Watcher")
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("Your creator name", substring = true)).performTextInput("Leo")
        rule.onNodeWithContentDescription("Submit your enemy to the community pool").performScrollTo().performClick()
        rule.onNodeWithText("Please add a description.").performScrollTo().assertExists()
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("Enemy description", substring = true)).performTextInput("It watches from the dark")
        rule.onNodeWithContentDescription("Submit your enemy to the community pool").performScrollTo().performClick()
        rule.onNodeWithText("I agree").performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Enemy Unleashed.")).performScrollTo().assertExists()
        val made = cloud.lists[CommunityEnemyStore.collection]!!.last().second
        assertTrue("sent with its maker: $made", made["name"] == "The Hollow Watcher" && made["creator"] == "Leo" && made["ownerUid"] != null && made["approved"] == true)
    }

    @Test fun hostingACoopRoom() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        val tree = MemoryTree()
        game.tree = tree
        rule.runOnUiThread { game.create(com.dungeon.descent.core.PlayerCharacter.create("Aria", "Warrior", "Human", "Blacksmith",
            com.dungeon.descent.core.GameData.dungeons[0], com.dungeon.descent.core.Difficulty.WANDERER)) }
        rule.onNodeWithContentDescription("Co-op Dungeon", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Co-op choose")
        rule.onNodeWithContentDescription("Host a co-op room in", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Co-op lobby")
        rule.onNodeWithContentDescription("Room code:", substring = true).assertExists()
        rule.onNodeWithContentDescription("Start the run").performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("The Party")).performScrollTo().assertExists()
        assertEveryButtonIsLabelled("Co-op fight")
        rule.onNodeWithContentDescription("Attack,", substring = true).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("What Happened")).performScrollTo().assertExists()
        rule.onNodeWithContentDescription("Leave the run").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Host a co-op room in", substring = true).performScrollTo().assertExists()
    }

    @Test fun hideAndSeekWithFriends() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        val tree = MemoryTree()
        game.tree = tree
        rule.onNodeWithContentDescription("Hide and Seek", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Multiplayer, up to five players together").performScrollTo().performClick()
        assertEveryButtonIsLabelled("Hide and Seek lobby")
        rule.onNodeWithContentDescription("Create a room and get a code to share").performScrollTo().performClick()
        assertEveryButtonIsLabelled("Hide and Seek room")
        rule.onNodeWithContentDescription("Room code", substring = true).assertExists()
        rule.onNodeWithContentDescription("Start the run").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Start the run").performScrollTo().performClick()
        assertEveryButtonIsLabelled("Hide and Seek together")
        rule.onNodeWithContentDescription("Move south").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Leave the run").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Begin Hide and Seek alone").performScrollTo().assertExists()
    }

    @Test fun startingAGuildAndTalkingInIt() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        game.guilds = MemoryGuilds()
        GuildStore.reset()
        GuildStore.uid = { "me" }
        game.store.setItem("dd_ugc_terms_ok", "1")
        rule.runOnUiThread { game.create(com.dungeon.descent.core.PlayerCharacter.create("Aria", "Warrior", "Human", "Blacksmith",
            com.dungeon.descent.core.GameData.dungeons[0], com.dungeon.descent.core.Difficulty.WANDERER)) }
        rule.onNodeWithContentDescription("Guilds, up to 20 players", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Guilds home")
        rule.onNodeWithContentDescription("Create a guild and lead it").performScrollTo().performClick()
        assertEveryButtonIsLabelled("Create a guild")
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("Iron Wolves")
        rule.onNodeWithContentDescription("Create guild").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Guild chat, talk to your guild").performScrollTo().performClick()
        assertEveryButtonIsLabelled("Guild chat")
        rule.onNode(hasSetTextAction()).performTextInput("Hello, wolves")
        rule.onNodeWithContentDescription("Send message").performScrollTo().performClick()
        rule.onNodeWithContentDescription("said Hello, wolves", substring = true).performScrollTo().assertExists()
        rule.onNodeWithContentDescription("Back to your guild").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Guild Boss, this week's boss", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Guild boss")
        rule.onNodeWithContentDescription("Strike ", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Strike log")).performScrollTo().assertExists()
        org.junit.Assert.assertEquals(1, GuildStore.hits.size)
        rule.onNodeWithContentDescription("Back to your guild").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Manage guild", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Manage guild")
        rule.onNodeWithContentDescription("Disband", substring = true).performScrollTo().performClick()
        rule.onNode(androidx.compose.ui.test.hasText("Disband") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick()
        rule.onNodeWithContentDescription("Find a guild to join").performScrollTo().assertExists()
        GuildStore.reset()
    }

    @Test fun theMusicPlayerInTheChronicles() {
        rule.onNodeWithContentDescription("Chronicles", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("Music").performScrollTo().performClick()
        assertEveryButtonIsLabelled("Music player")
        rule.onNodeWithContentDescription("Play selected track").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Next track").performScrollTo().performClick()
        org.junit.Assert.assertTrue(Music.playerActive)
        rule.onNodeWithContentDescription("Stop music").performScrollTo().performClick()
        org.junit.Assert.assertFalse(Music.playerActive)
    }

    @Test fun theSiegeBegins() {
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Warden")
        rule.onNodeWithText("Create character").performScrollTo().performClick()
        rule.onNodeWithContentDescription("The Siege:", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Siege hub")
        rule.onNodeWithContentDescription("Start The Siege — begin wave 1").performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Wave 1:", substring = true)).assertExists()
        assertEveryButtonIsLabelled("Siege battle")
        rule.onNodeWithContentDescription("Attack the enemy").performScrollTo().performClick()
        rule.onAllNodesWithText("Wave 1 of", substring = true).onFirst().assertExists()
    }

    @Test fun forgingASpiritInTheBestiary() {
        val game = GameModel.get(RuntimeEnvironment.getApplication())
        game.store.setItem("dd_soul_fragments", "25")
        rule.onNodeWithContentDescription("Bestiary", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Spirit Builder", substring = true).performScrollTo().performClick()
        assertEveryButtonIsLabelled("Spirit Builder")
        rule.onNode(hasSetTextAction()).performTextInput("Ember")
        rule.onNodeWithText(com.dungeon.descent.core.CustomSpirits.abilities.first().label).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Build spirit for 25 soul fragments").performScrollTo().performClick()
        rule.onNodeWithText("Spirit created!", substring = true).assertExists()
        assertTrue("the fragments were spent", com.dungeon.descent.core.CustomSpirits.fragments(game.store) == 0)
        rule.onNodeWithText("Done").performClick()
        rule.onNodeWithText("Spirits").performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Your Forged Spirits")).assertExists()
        rule.onAllNodesWithText("Ember", substring = true).onFirst().assertExists()
    }

    @Test fun endlessDescentStartsFromTheMenu() {
        // Make a character first, through the screens.
        rule.onNodeWithContentDescription("Create a new character").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Idler")
        rule.onNodeWithText("Create character").performScrollTo().performClick()

        rule.onNodeWithContentDescription("Endless Descent", substring = true).performScrollTo().performClick()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Endless Descent")).assertExists()
        assertEveryButtonIsLabelled("Endless Descent setup")
        rule.onNodeWithContentDescription("Begin Endless Descent AFK mode").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(isHeading() and androidx.compose.ui.test.hasText("Floor", substring = true)).assertExists()
        rule.onNodeWithContentDescription("Use health potion", substring = true).assertExists()
        assertEveryButtonIsLabelled("Endless Descent running")
        rule.onNodeWithContentDescription("End the run", substring = true).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        assertEveryButtonIsLabelled("Endless Descent end")
    }

    private fun clickFirstOf(c: SemanticsNodeInteractionCollection) {
        if (c.fetchSemanticsNodes().isNotEmpty()) c.onFirst().performScrollTo().performClick()
    }
}
