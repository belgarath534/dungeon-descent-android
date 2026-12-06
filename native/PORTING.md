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

## Order

1. Done: project, `jsRound`, dice, game data (skills).
2. Items, enemies, the run, the player character, saves.
3. Combat, skills (SkillTable, SkillEngine), enemy abilities and moves.
4. Dungeon rooms, events, shops, leveling, multiclass, races, classes.
5. Then the modes: Endless, the Spire, raids, guilds, co-op, and the rest.
6. Screens, alongside: main menu, character creation, a dungeon run and fights first.
7. Firebase (accounts, cloud saves, chat features), Google Play Games, sound.
