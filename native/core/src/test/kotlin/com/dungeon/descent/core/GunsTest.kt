package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports GunTests, NewGunTests and FrozenGunTests (the Mine shot waits for the Mine). */
class GunsTest {
    private fun fight(foes: Int = 0): Run {
        val r = Run(PlayerCharacter.create("G", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        r.spirit = null
        r.minion = null
        Combat.begin(r, Enemy(name = "Target", icon = "x", hp = 5000, maxHp = 5000, atk = 1..1, gold = 1..1))
        r.foes = List(foes) { Enemy(name = "Other", icon = "x", hp = 500, maxHp = 500, atk = 1..1, gold = 1..1) }
        r.hp = r.maxHp
        return r
    }

    @Test fun craftBuyEquip() {
        val store = MemoryStore()
        val w = Wallet(store)
        assertEquals(17, Guns.all.size)
        assertTrue(Guns.craft("musket", store).startsWith("Not enough parts"))
        for (p in listOf("barrel", "stock", "trigger")) Guns.addPart(p, store)
        assertTrue(Guns.craft("musket", store).startsWith("You crafted"))
        assertEquals(0, Guns.partCounts(store)["barrel"])
        assertEquals(listOf("musket"), Guns.owned(store))
        assertTrue(Guns.buy("crossbow", w, store).startsWith("Not enough diamonds"))
        w.addDiamonds(20)
        assertTrue(Guns.buy("crossbow", w, store).startsWith("You bought"))
        assertEquals(8, w.diamonds)
        Guns.equip("crossbow", store)
        assertEquals("Crossbow", Guns.equipped(store)?.name)
        Guns.equip("ak47", store)
        assertNull(Guns.equipped(store), "can't equip a gun you don't own")
    }

    @Test fun chargeShootReload() {
        val s = GunState()
        val g = Guns.gun("doublebarrel")!!
        assertEquals(GunState.Step.Charged, s.pull(g, 1000.0))
        assertEquals(GunState.Step.Fire, s.pull(g, 1000.0))
        assertEquals(GunState.Step.Fire, s.pull(g, 1000.0))
        assertEquals(GunState.Step.Reloading(16), s.pull(g, 1000.0))
        assertEquals(GunState.Step.Reloading(6), s.pull(g, 1010.0))
        assertEquals(GunState.Step.Charged, s.pull(g, 1016.0))
    }

    @Test fun shotsInFights() {
        val dice = SeededDice(3u)
        val r = fight()
        r.enemy!!.hp = 1000; r.enemy!!.maxHp = 1000
        val t = Guns.shoot(r, Guns.gun("sniper")!!, dice)
        assertTrue(t.playerDamage in 70..100)
        assertNotNull(t.enemyDamage, "the enemy answers a shot")
        var drops = 0
        val store = MemoryStore()
        repeat(1000) { if (Guns.drop(store, dice) != null) drops++ }
        assertTrue(drops in 50..110, "$drops")
    }

    @Test fun everyGunHasItsOwnSound() {
        for (g in Guns.all) assertFalse(Guns.sound(g.id) == Guns.sound("unknown-gun"), g.id)
    }

    @Test fun harpoonPinsFlareBurnsBlunderbussSpreads() {
        val d = LoadedDice(listOf(30))
        var r = fight()
        val h = Guns.shoot(r, Guns.gun("harpoon")!!, d)
        assertTrue(h.log.any { it.contains("pins Target") })
        assertTrue(h.log.any { it.contains("cannot act") })
        r = fight()
        var l = Guns.shoot(r, Guns.gun("flaregun")!!, d)
        assertTrue(l.log.any { it.contains("catches fire") })
        assertEquals(8, r.enemy?.dotDamage)
        r = fight(2)
        l = Guns.shoot(r, Guns.gun("blunderbuss")!!, d)
        assertTrue(l.log.any { it.contains("hits the rest of the ambush") })
        assertTrue(r.foes.all { it.hp < 500 })
    }

    @Test fun teslaCoilBuildsUp() {
        val r = fight()
        val coil = Guns.gun("teslacoil")!!
        val dmg = List(6) { Guns.shoot(r, coil, LoadedDice(listOf(20))).playerDamage }
        assertTrue(dmg[4] > dmg[0])
        assertEquals(dmg[4], dmg[5])
    }

    @Test fun frozenCantShoot() {
        val r = Run(PlayerCharacter.create("T", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        Combat.begin(r, Enemy(name = "Ice Wraith", icon = "❄️", hp = 50, maxHp = 50, atk = 1..1, gold = 1..1))
        r.frozen = true
        val res = Guns.shoot(r, Guns.gun("ak47")!!, SystemDice())
        assertEquals(50, r.enemy?.hp)
        assertFalse(r.frozen)
        assertTrue(res.log.any { it.contains("frozen") })
    }
}
