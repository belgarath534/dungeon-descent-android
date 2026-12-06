package com.dungeon.descent.core

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BlacksmithTest {
    private fun forge(gold: Int, prof: String? = null) =
        Forge(Blacksmith.weapons[1], Blacksmith.armors[0], mutableListOf(), gold, prof)

    private fun enchanter(charges: Int) =
        Item(name = "Enchanter", icon = "✨", type = "enchanter", desc = "", extra = mapOf("charges" to JsonPrimitive(charges.toDouble())))

    @Test fun upgradeCostsAndCap() {
        val store = MemoryStore()
        assertEquals(40, Blacksmith.upgradeCost(1, null, store))
        assertEquals(36, Blacksmith.upgradeCost(1, "Blacksmith", store))
        store.setItem("dd_blacksmith_discount", "{\"pct\":0.10,\"expires\":9999999999999,\"source\":\"Curse Shop\"}")
        assertEquals(72, Blacksmith.upgradeCost(2, null, store))
        val s2 = MemoryStore(mapOf("dd_global_gold" to "100000"))
        val w = Wallet(s2)
        val f = forge(100000)
        repeat(9) { Blacksmith.upgrade(Blacksmith.Slot.armor, f, w, s2) }
        assertEquals(10, f.armor?.level)
        assertEquals(3 + 14, f.armor?.armorDefense)
        w.addGold(1_000_000); f.gold = w.gold
        assertTrue(Blacksmith.upgrade(Blacksmith.Slot.armor, f, w, s2).ok)
        assertEquals(11, f.armor?.level)
    }

    @Test fun enchanterPaysFirst() {
        val store = MemoryStore(mapOf("dd_global_gold" to "0"))
        val w = Wallet(store)
        val f = forge(0)
        f.bag = mutableListOf(enchanter(1))
        assertTrue(Blacksmith.upgrade(Blacksmith.Slot.weapon, f, w, store).ok)
        assertEquals(2, f.weapon?.level)
        assertTrue(f.bag.isEmpty())
        assertFalse(Blacksmith.upgrade(Blacksmith.Slot.weapon, f, w, store).ok)
    }

    @Test fun starterOnceAndArmorOnce() {
        val store = MemoryStore(mapOf("dd_global_gold" to "500"))
        val w = Wallet(store)
        val f = forge(500)
        assertTrue(Blacksmith.buyWeapon(Blacksmith.weapons[0], f, w, store).ok)
        assertFalse(Blacksmith.buyWeapon(Blacksmith.weapons[0], f, w, store).ok)
        assertTrue(Blacksmith.buyArmor(Blacksmith.armors[1], f, w).ok)
        assertFalse(Blacksmith.buyArmor(Blacksmith.armors[1], f, w).ok)
        assertEquals(420, f.gold)
        assertEquals(420, w.gold)
    }

    @Test fun reforgeNeverStacks() {
        val store = MemoryStore(mapOf("dd_global_gold" to "100000"))
        val w = Wallet(store)
        val f = forge(100000)
        val dice = SeededDice(11u)
        repeat(5) { Blacksmith.raiseRarity(f, w, dice) }
        assertEquals(5, Blacksmith.rarityIndex(f.weapon!!))
        assertEquals("Mythic Iron Sword", f.weapon?.name)
        assertEquals(listOf(11, 22), f.weapon?.atkBase)
        repeat(30) {
            Blacksmith.reforge(f, w, dice)
            val name = f.weapon!!.name
            assertTrue(name == "Iron Sword" || name.split(" ").size == 3, name)
        }
    }

    @Test fun durabilityAndRepair() {
        val r = Run(PlayerCharacter.create("B", "Warrior", "Human", "Thief", "Crypt of Malachar", Difficulty.WANDERER))
        r.equippedWeapon = Blacksmith.weapons[1]
        val log = mutableListOf<String>()
        Blacksmith.degrade(r, 61, log)
        assertEquals(1, log.size)
        Blacksmith.degrade(r, 39, log)
        assertEquals(0.5, Blacksmith.damageMultiplier(r))
        assertEquals(24, Blacksmith.repairCost(r.equippedWeapon))
        r.equippedWeapon = Blacksmith.weapons.last()
        assertEquals("💔 The Last Blade degrades to level 9.", Blacksmith.onFloor(r))
    }

    @Test fun fourDaysHalfOffOnceWithoutTouchingABirthdayDiscount() {
        val s = MemoryStore()
        s.setItem("dd_blacksmith_discount", """{"pct":0.15,"source":"Birthday 2025"}""")
        val now = 1_800_000_000_000L
        val day = 86_400_000L
        assertTrue(Blacksmith.grantSorry(s, now))
        assertFalse(Blacksmith.grantSorry(s, now + day))
        assertEquals(0.5, Blacksmith.discount(s, now + 3 * day).pct)
        assertEquals("Apology", Blacksmith.discount(s, now + 3 * day).source)
        val half = Blacksmith.upgradeCost(5, null, s, now) * 2
        val full = Blacksmith.upgradeCost(5, null, MemoryStore(), now)
        assertTrue(kotlin.math.abs(half - full) <= 1)
        assertEquals(0.15, Blacksmith.discount(s, now + 4 * day + 1000).pct)
    }

    @Test fun weaponsUpgradePastTen() {
        val store = MemoryStore()
        val wallet = Wallet(store)
        wallet.addGold(10_000_000)
        val f = Forge(Blacksmith.weapons[1].copy(level = 10), Blacksmith.armors[0].copy(level = 10), mutableListOf(enchanter(3)), wallet.gold, null)
        val goldBefore = f.gold
        assertTrue(Blacksmith.upgrade(Blacksmith.Slot.weapon, f, wallet, store).ok)
        assertEquals(11, f.weapon?.level)
        assertEquals(goldBefore, f.gold)
        assertEquals(2, Blacksmith.charges(f.bag[0]))
        f.bag.clear()
        assertTrue(Blacksmith.upgrade(Blacksmith.Slot.weapon, f, wallet, store).ok)
        assertEquals(Blacksmith.upgradeCost(11, null, store), goldBefore - f.gold)
        assertTrue(Blacksmith.upgradeCost(20, null, store) > 80_000)
    }

    @Test fun equipSellAndStaff() {
        val store = MemoryStore()
        val w = Wallet(store)
        val f = forge(0)
        f.bag.add(Blacksmith.weapons[3])
        val (msg, sp) = Blacksmith.equip(0, f, 5, 30)
        assertEquals("Equipped 🪄 Oak Staff Level 1.", msg)
        assertEquals(15, sp)
        assertEquals("Iron Sword", f.bag[0].name)
        assertTrue(Blacksmith.sell(0, f, w, store).ok)
        assertEquals(14, f.gold)
        assertEquals("1", store.getItem("dd_total_sells"))
        assertEquals("Oak Staff unequipped.", Blacksmith.unequip(Blacksmith.Slot.weapon, f))
    }
}
