# Native Android (Kotlin) port of Dungeon Descent

The iPhone app is Swift: `DungeonCore` (the game's rules, about 27,000 lines,
with 550 tests) and the iPhone screens (about 36,000 lines). This folder is the
native Android version, replacing the Capacitor app in this repo.

- `core/`: the rules, ported file by file from `swift/DungeonCore` in
  belgarath534/dungeon-descent-ios. Plain Kotlin, so its tests run on any
  computer (`./gradlew :core:test`). It reads the same `gamedata.json`.
- `app/`: the Android screens, in Jetpack Compose, with TalkBack labels.

Same app on Google Play: `com.dungeon.descent`. Android 7 and up (the
Capacitor app needs Android 9). Version code starts at 100 (Capacitor is at 74).

## Rules for the port

- Same numbers as the iPhone. Each Kotlin file says which Swift file it ports.
  `jsRound` and `SeededDice` match the iPhone exactly, so a test can pin the
  iPhone's results (FoundationTest pins SeededDice(1)).
- Port the Swift tests with each file.

## Kotlin notes

- Swift structs are values; Kotlin classes are shared. `Run.snapshot()` makes
  a separate copy where the Swift code relies on one.
- Saves are the iPhone's JSON shapes (`GameJson`, `IntRangeSerializer`), so a
  run or character can move between the two.

- The app's file store must set `CloudSync.dirtyKey` (milliseconds) when a
  `CloudSync.progress` key changes value, as the iPhone's FileStore does.

## Order

1. Done: project, `jsRound`, dice, game data (skills).
2. Done: items, enemies, the run, the player character, saves, the wallet,
   weather, spirits (list), the 3D room map, the Stalker Floor, The Conductor.
   Types a run carries whose rules aren't ported yet sit in `RunParts.kt`.
3. Done: enemy abilities and moves, damage types, races, rarity, enchantments,
   the skill table (all 648 skills, generated into `SkillSpecs.kt`), skill
   tabs, learning skills and their SP cost, multiclass, subclasses, class
   traits, boss relics, corruption, the Character menu, level points.
   Spells: the Arcane Shop, learning, types, and the fight hooks.
   Seasonal events and the v11.8 festivals (calendar, bonuses, shops,
   exclusive enemies, Grito, Eagle's Cry, the Muertos ghost, Chaos Day),
   the Mystery Coin Shop with Mastery, titles, the Gambler, the True Ending.
   Community enemies and dungeons, forged spirits (Soul Fragments and their fight hooks), the Weapon Forge,
   the saved items and gear between runs (GlobalInventory), small drops,
   Alchemy (brewing, tactical potions, their fight hooks) and the Elixir Vendor,
   the Sky Ruins (poison, the garden, Queen Verdana, plants and wind), and the
   spirits' fight hooks, rooms (odds, counts, names, descriptions), Impossible's
   rules and the seasonal combat items. Picking enemies: normal, elite guardian,
   bosses, and Endless Descent's own foes. The Wishing Well and the Music Room.
   Intros: boss previews, dungeon intros, run start quotes, class shop items.
   The Blacksmith: upgrades, discounts and the apology sale, buying, equipping,
   reforging, durability and repair, selling. The inventory: using every item,
   equipping, searching, traps, loot rooms, gear drops, the floor shop, the
   Phoenix Feather, Golden Elixirs, the Shapeshifter's Mask. Encounters: special
   rooms, the floor plan, every dungeon event and its choices, Julio's fragments,
   the Sunken pages, the Fairy's Bargain and Relic Altar, the Magic Chamber, the
   Shadow World and its events, the Echo Chamber, player graves, gaining XP, the fight loop (turns, enemy turns, ambushes, boss phases), using skills in a fight, casting spells and reading scrolls, kill rewards, death and revives, the boss timer, boss retry, boss riddles, the pre-boss gauntlet, the Abyssal rhythm, the death gold penalty, dungeon tips, the high score, playtime, offline rest, Home (bed, safe, dreams, skill upgrades, skill orbs, soul traps and minions), achievements, trophies and lifetime stats, guns (parts, crafting, buying, shots, charge and reload), Hunter Mode, daily quests, the Spire (with Ascension and the Time Eater, Unbound), the Daily Descent login rewards, Endless Descent (AFK mode, with its shop, Daily Supplies, stances, stat points, spirits, rivals and the Spire Beyond), the Mine (digging, its foes and deep bosses, the haul), voice commands, numbers spelled out for speech, the soundtrack tables, cloud sync rules, the Advent Calendar, developer tools, the Independence Tournament, the audio map, the Daily World Boss, Hide and Seek, the Shadow Realm, guilds (names, the Guild Boss week, strikes, rewards), the seasonal Tournament, Daily Deals, the familiar, the Guide, the Hunting Grounds, the Bounty Board, the Battle Pass, Boss Rush, Void Mode (with its prizes and the birthday package, given without codes), the Siege, the Command Center, the Daily Raid, the Void Reaper, Tracking in the Hunting Grounds (with its narrator lines), Co-op 2.0 and its Raid Bosses, the new-dungeon news.
   Also done: weapon growth, boss power, the DDDI boss, secret codes,
   prestige stars, Legacy Mode, the Time Descender, run modifiers, Insane
   Mode's sanity, the Gauntlet, Daily Dungeon and Weekly Ladder, the Daily
   Challenge, the Shapeshifter's Mask and the Mountainbreaker (fight parts).
   Prestige rebirth, Daily Challenge completion, the Time Descender's victory,
   the corrupted boss prize, the Coin Shop's Endless upgrades, Mountainbreaker forging.
   Test parity: every Swift test has a Kotlin port (576 tests, all passing),
   including the play bots that fight with every class, race and profession.
   Not ported on purpose: FileStore (the iPhone's save file; Android saves its
   own way) and the one FileStore test.
4. Android screens, built for TalkBack (in progress). Done: the character
   list, character creation, and a dungeon run: exploring, events, fights
   with targets and skills, level up, class levels, skill choice, the
   merchant, the inventory, boss retry, victory and defeat, the Echo Chamber
   (with its notes made on the fly, left to right). App tests run on the JVM
   with Robolectric: a bot plays every class three times through the app's
   RunModel, and a screen test creates a character through the screens and
   checks every button has something for TalkBack to say.
   Endless Descent: the setup, the running run (stances, potions, the log),
   skill choice, the summary with stat points, the Descent Shop with Daily
   Deals, and the Spire Beyond. It keeps going with the app closed: a
   background job about every 15 minutes, and a catch-up when opened. Its
   notification is a Live Update on Android 16 (a status bar chip and a
   progress bar to the next boss) and an ongoing notification before that;
   big moments alert once when the app isn't open. Rivals: see Online.
   Hunter Mode: on at creation or from the run, it closes in a room each
   move and each won fight, with its pulse and heartbeat; fight it or run
   at two rooms; caught costs a life. Sound effects are the game's own files
   (heartbeat, jump scare, growl) in res/raw. The hunter's footsteps get
   faster and louder as he nears, from the way you came (Spatial.hunterSteps);
   Hunter Ears Only hides his distance. Eagle's Cry (July 4th) has its button
   and its eagle, and El Grito (Mexican Independence) its button.
   Boss riddles (with their timer), the boss timer, the Abyssal rhythm and
   the Medusa choice (raise the shield or lower it; she walks with you until
   her father is found) are in, and the Shadow World stalker floor (its
   growl loops on the side it is on and grows louder as it comes), and the
   Conductor's hall (its lullaby slows and goes flat before it stops; step
   only while it plays), and the Time Descender's second phase, The Clock
   (three strikes, then one window to hit back).
   Spells: casting from the Spell Book in a fight (with type tabs and the
   cooldown), reading scrolls from the bag (or learning them outside a fight),
   the Arcane Shop and Spell Book while exploring, and rearranging the book.
   Guns in a fight: the equipped gun's button charges, fires (each gun's own
   shot sound at its pitch) and reloads. Crafting and buying guns come with
   Home and the Blacksmith.
   Sound effects play through MediaPlayer: SoundPool only holds about six
   seconds of sound per file, too short for the growl and the jump scares.
   The Blacksmith in a run: upgrade, weapons (and the Mountainbreaker), armor,
   sell, equip, reforge with the rarity guide, and the gun shop. Its gun
   workshop is shared with Home's.
   Home in a run: buy the home and a bed, sleep (with its dream), the safe,
   skill upgrades and skill orbs, minions (and the Soul Trap in a fight),
   the weapon forge, alchemy and its ingredient shop, the Elixir Vendor and
   the gun workshop. The Spirit Forge comes with the Bestiary.
   The level 5 subclass choice (it was missing), the Gambler's Spirit, and the
   Shadow World's Security Room (the growl on the Darkness Swallower's side,
   and the countdown).
   Stats, the Skill Book (tabs and reordering), Spirits, the flee check, the
   run's opening cards, the boss preview card, the True Ending, the Music
   Box's explanation, and choosing any unlocked dungeon after a win.
   3D Mode: rooms with walls and doors, Echo-Location and the Audio Map.
   Android has no HRTF for this, so sounds are panned in stereo, quieter
   further away, and pitched up ahead and down behind.
   Settings: music, sound effects and ambience (on, volume), the
   accessibility switches, class traits, run modifiers and 3D Mode.
   The Bestiary (enemies with filters and search, and spirits), the
   Graveyard, Help, What's New and Credits. Kills now count in the Bestiary
   with its milestones, and bestiary.json gives the damage rules their
   creature types (beast, demon, spirit...), which Android was missing.
   The menu's places and modes are in: Quests, the Coin Shop, records, the
   menu Blacksmith, the Codex, Chronicles, the Siege, the Mine, the Raid,
   Boss Rush, the Spire, the Sanctum, the Shadow Realm, Void Mode, Hide and
   Seek, the Hunting Grounds and Bounty Board, the Battle Pass, Challenges,
   the Seasonal Shop and Advent Calendar, the Command Center.
5. Online (Firebase, the same project and database as the iPhone): accounts
   (email), usernames and titles, cloud saves (with the choice when both
   changed), Global Chat (Report and Block), who's online, the Void Reaper,
   the Daily World Boss, the Tournament, PvP, Co-op 2.0, Hide and Seek
   together, community dungeons and enemies (with the Enemy Creator), and
   Guilds (chat, the Guild Boss, rankings, leader tools). Each online part
   has an in-memory stand-in so the tests never touch the real database.
   Also: Google sign-in (the old app's Google web client, so the same
   Firebase account; Apple sign-in stays on iPhone), Google Play Games (the
   old app's game project 109323203666: achievements unlock on Google Play
   too, and ones earned before are sent at sign-in; 18 newer achievements
   have no Play Games id yet), Endless Rivals (the afk-rivals ladder, shown
   in the run's notification) and posting Legends to #hall-of-legends.
   Not yet: friends (Game Center only on iPhone).
6. Music: the iPhone's tracks and ambience, crossfaded, chosen per screen
   and from the run's state (exploration, battle, boss, the hunters, the
   clock), the tavern playlist, holiday menu music, and the Music Player (in
   the Chronicles and as the shop item). The files (about 290 MB) are the
   "music" install-time asset pack (music/build.gradle.kts): Google Play
   downloads it with the app, which stays at about 70 MB. It is copied from
   www/audio when the app is built, so a debug APK has no music; Play
   builds do. Your own tracks (the iPhone's My Tracks) aren't ported.

7. 12.9 repairs: the familiar's bond grows (1 a searched room, 2 a win, 15 a
   dungeon), a dream's buff reaches the next run once, and the run plays the
   iPhone's sound effects (blows, cries, loot, death, victory, shops, Home).
   `sfx-error` has no file on either phone, so it stays silent.
