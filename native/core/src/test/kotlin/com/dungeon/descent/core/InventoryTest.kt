package com.dungeon.descent.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InventoryTest {
    private fun newRun(cls: String = "Warrior", prof: String = "Thief"): Run {
        // No spirit, so the numbers are the bare fight's.
        val r = Run(PlayerCharacter.create("I", cls, "Human", prof, "Crypt of Malachar", Difficulty.WANDERER))
        r.spirit = null
        return r
    }
    private fun item(name: String) = (ItemTables.cryptShop + ItemTables.cryptLoot).first { it.name == name }
    private val shade get() = Enemy.spawn(Bestiary.crypt.t1[0], 1, 1)
    private fun fight(r: Run, e: Enemy) { r.inCombat = true; r.enemy = e }

    @Test fun potionsHealWithHerbalistAndAlchemist() {
        val r = newRun(prof = "Herbalist")
        r.hp = 10
        r.inventory = mutableListOf(item("Health Potion"))
        val out = Inventory.use(r, 0)
        assertEquals(90, r.hp)
        assertTrue(r.inventory.isEmpty())
        assertTrue(out.used)
        assertTrue(r.usedPotion)

        val a = newRun("Alchemist")
        ClassTraits.start(a, true)
        a.hp = 1
        a.inventory = mutableListOf(item("Health Potion"))
        Inventory.use(a, 0)
        assertEquals(81, a.hp)

        val full = newRun()
        full.inventory = mutableListOf(item("Health Potion"))
        assertFalse(Inventory.use(full, 0).used)
        assertEquals(1, full.inventory.size)
    }

    @Test fun fireAndCursePotionsNeedAnEnemy() {
        val r = newRun()
        r.inventory = mutableListOf(item("Fire Potion"), item("Curse Potion"))
        assertFalse(Inventory.use(r, 0).used)
        fight(r, shade)
        val fire = Inventory.use(r, 0)
        assertEquals(24 - 10, r.enemy?.hp)
        assertFalse(fire.enemyDied)
        Inventory.use(r, 0)
        assertEquals(2..5, r.enemy?.currentAtk)
    }

    @Test fun buffPotion() {
        val r = newRun()
        r.inventory = mutableListOf(item("Berserker Draught"))
        Inventory.use(r, 0)
        assertEquals(4, r.totalAtkBonus)
        assertEquals(3, r.tempAtkTurns)
    }

    @Test fun equipWeaponAndArmor() {
        val r = newRun()
        r.inventory = mutableListOf(item("Battle Axe"), item("Chain Mail"))
        Inventory.equip(r, 0)
        assertEquals(10, r.weaponBonus)
        Inventory.equip(r, 0)
        assertEquals(3 + 5, r.totalDef)
        assertTrue(r.inventory.isEmpty())
        r.inventory = mutableListOf(item("Iron Sword"))
        Inventory.equip(r, 0)
        assertEquals(listOf("Battle Axe"), r.inventory.map { it.name })
        fight(r, shade)
        assertEquals("Cannot change armor during combat.", Inventory.unequipArmor(r))
    }

    @Test fun firstSearchAlwaysFindsAndSecondIsBlocked() {
        val r = newRun()
        val w = Wallet(MemoryStore())
        val d = SeededDice(9u)
        val first = Inventory.search(r, d, w)
        assertTrue(first.item != null || first.gold > 0)
        assertTrue(Inventory.search(r, d, w).message.startsWith("You have already searched"))
    }

    @Test fun trapsAndScholar() {
        val r = newRun()
        r.firstSearchDone = true
        val res = Inventory.search(r, LoadedDice(listOf(1), listOf(false, true)), Wallet(MemoryStore()))
        assertEquals("Bone Spike", res.trap)
        assertEquals(100, r.hp)

        val s = newRun(prof = "Scholar")
        s.firstSearchDone = true
        assertEquals("avoided", Inventory.search(s, LoadedDice(chances = listOf(false, true)), Wallet(MemoryStore())).trap)
        assertEquals(120, s.hp)
    }

    @Test fun shopNightDiscountAndBuying() {
        val potion = item("Health Potion")
        assertEquals(12, Inventory.price(potion, 12))
        assertEquals(9, Inventory.price(potion, 22))
        val r = newRun()
        val w = Wallet(MemoryStore())
        w.addGold(22)
        r.gold = 22
        val entry = Inventory.ShopItem(0, item("Greater Potion"))
        assertTrue(Inventory.buy(r, entry, w, 12).used)
        assertEquals(0, w.gold)
        assertTrue(entry.sold)
        assertFalse(Inventory.buy(r, Inventory.ShopItem(1, item("Battle Axe")), w, 12).used)
        val stock = Inventory.shopStock(r, SeededDice(3u))
        assertEquals(5, stock.size)
        assertEquals(Intros.classShopItem(r)?.name, stock.last().item.name)
    }

    @Test fun phoenixFeather() {
        val p = newRun()
        p.inventory = mutableListOf(item("Phoenix Feather"))
        assertFalse(Inventory.use(p, 0).used)
        p.hp = 0
        assertTrue(Inventory.usePhoenixFeather(p))
        assertEquals(36, p.hp)
        assertTrue(p.inventory.isEmpty())
    }

    @Test fun revealQueuesRooms() {
        val r = newRun()
        val d = SeededDice(5u)
        assertTrue(Inventory.reveal(r, d).startsWith("Next 3 rooms: "))
        val shown = r.upcomingRooms
        assertEquals(3, shown.size)
        assertEquals(shown[0], Rooms.next(r, d))
        assertEquals(2, r.upcomingRooms.size)
    }

    @Test fun threeElixirsMakeAGoldenOne() {
        val r = newRun()
        val e = Item(name = "Elixir", icon = "x", type = "elixir", desc = "")
        r.inventory = mutableListOf(e, e)
        assertFalse(Inventory.combineElixirs(r))
        r.inventory.add(e)
        assertTrue(Inventory.combineElixirs(r))
        assertEquals(listOf("Golden Elixir"), r.inventory.map { it.name })
    }

    @Test fun equipmentDropsAndSelling() {
        val r = newRun()
        r.floor = 6
        val dice = SeededDice(2u)
        var drop: Item? = null
        repeat(100) { if (drop == null) drop = Inventory.equipmentDrop(r, dice) }
        assertEquals(3, drop!!.level)
        val w = Wallet(MemoryStore())
        val store = MemoryStore()
        val gold = r.gold
        val price = Inventory.sell(r, r.inventory.indexOf(drop!!), w, store)!!
        assertEquals(gold + price, r.gold)
        assertEquals("1", store.getItem("dd_total_sells"))
    }
}
