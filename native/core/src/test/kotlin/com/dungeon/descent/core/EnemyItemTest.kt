package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Ports EnemyScalingTests, the item decode test and GameContentTests (DungeonCoreTests.swift). */
class EnemyItemTest {
    @Test fun normalEnemyScaling() {
        val golem = Bestiary.crypt.t3.first { it.name == "Blood Golem" }
        val e = Enemy.spawn(golem, floor = 7, playerLevel = 3)
        assertEquals(143, e.hp)
        assertEquals(17..28, e.atk)
    }

    @Test fun bossScaling() {
        val malachar = Bestiary.crypt.bosses[0]
        val b1 = Enemy.spawnBoss(malachar, playerLevel = 1, playerMaxAtk = 16)
        assertEquals(120, b1.hp); assertEquals(79, b1.phase1Hp); assertEquals(40, b1.phase2Hp)
        val b5 = Enemy.spawnBoss(malachar, playerLevel = 5, playerMaxAtk = 24)
        assertEquals(192, b5.hp); assertEquals(24..40, b5.atk)
    }

    @Test fun tierByFloor() {
        assertEquals(8, Bestiary.crypt.pool(3).size)
        assertEquals(10, Bestiary.crypt.pool(4).size)
        assertEquals(9, Bestiary.crypt.pool(7).size)
    }

    @Test fun newGamePlusToughens() {
        val t = Bestiary.crypt.t1[0]
        assertEquals(24, Enemy.spawn(t, 1, 1).hp)
        assertEquals(jsRound(24 * 1.25), Enemy.spawn(t, 1, 1, ngPlusCount = 2).hp)
    }

    @Test fun loadsWebItemWithUnknownFields() {
        val text = """{"name":"Cursed Blade","icon":"🗡️","type":"weapon","atkBase":[9,15],"level":3,"rarityEffect":"cursed","gold":[2,5]}"""
        val it = Item.fromJson(GameContent.json.parseToJsonElement(text))
        assertEquals(14..20, it.weaponAttack)
        assertEquals(it, Item.fromJson(it.toJson()))
    }

    @Test fun everyDungeonHasItsTables() {
        for (d in GameData.dungeons) {
            val e = Bestiary.enemies(d)
            assertTrue(e.t1.isNotEmpty(), d); assertTrue(e.t2.isNotEmpty(), d)
            assertTrue(e.bosses.isNotEmpty(), d)
        }
    }
}
