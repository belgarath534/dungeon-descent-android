package com.dungeon.descent

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.Blacksmith
import com.dungeon.descent.core.Forge
import com.dungeon.descent.core.Item
import com.dungeon.descent.core.Mountainbreaker
import com.dungeon.descent.core.SystemDice

/**
 * Holds the Blacksmith's [Forge] and writes every change back: into the run
 * in a dungeon, or into the saved gear and stash on the main menu
 * (BlacksmithModel.swift).
 */
class BlacksmithModel(
    val game: GameModel,
    val forge: Forge,
    val fromMenu: Boolean,
    private var sp: Int = 0,
    private val maxSp: Int = 0,
    private val commit: (Forge, Int) -> Unit,
) {
    var message by mutableStateOf("")
    /** The forge changes in place: this tells the screen to look again. */
    var version by mutableIntStateOf(0); private set

    private fun done(ok: Boolean, msg: String) {
        message = msg
        if (ok) {
            Sfx.play(R.raw.sfx_unlock, 0.5f)
            commit(forge, sp)
            forge.stashed.clear()
            game.achievements.check()
        }
        version++
        Speech.announce(msg)
    }
    private fun done(r: Blacksmith.Result) = done(r.ok, r.message)

    fun upgrade(slot: Blacksmith.Slot) = done(Blacksmith.upgrade(slot, forge, game.wallet, game.store))
    fun buyWeapon(i: Item) = done(Blacksmith.buyWeapon(i, forge, game.wallet, game.store))
    fun buyArmor(i: Item) = done(Blacksmith.buyArmor(i, forge, game.wallet))
    fun sell(index: Int) = done(Blacksmith.sell(index, forge, game.wallet, game.store))
    fun repair() = done(Blacksmith.repair(forge, game.wallet))
    fun reforge() = done(Blacksmith.reforge(forge, game.wallet, SystemDice()))
    fun raiseRarity() = done(Blacksmith.raiseRarity(forge, game.wallet, SystemDice()))
    fun raiseArmorRarity() = done(Blacksmith.raiseArmorRarity(forge, game.wallet, SystemDice()))

    fun equip(index: Int) {
        val (msg, newSp) = Blacksmith.equip(index, forge, sp, maxSp)
        sp = newSp
        done(true, msg)
    }

    fun unequip(slot: Blacksmith.Slot) = done(true, Blacksmith.unequip(slot, forge))

    /** 12.2: the Mountainbreaker, from 5 Heartstone Shards. Saved like a bought weapon. */
    fun forgeMountainbreaker() {
        val (ok, msg) = Mountainbreaker.forge(game.store, forge.bag)
        if (ok) forge.stashed.add(Mountainbreaker.weapon)
        done(ok, msg)
    }

    /** 12.2.1: a forged Mountainbreaker that went missing comes back. */
    fun recoverMountainbreaker() {
        val (ok, msg) = Mountainbreaker.recover(game.store)
        if (ok) forge.bag.add(Mountainbreaker.recovered)
        done(ok, msg)
    }

    /** The guns tab changes the store, not the forge. */
    fun said(msg: String) {
        message = msg
        version++
        Speech.announce(msg)
    }

    companion object {
        /** On the main menu: the saved gear, the stash and your global gold. */
        fun menu(game: GameModel): BlacksmithModel {
            val stash = game.globalInventory
            val f = Forge(stash.equippedWeapon, stash.equippedArmor, stash.items.toMutableList(), game.wallet.gold, null)
            return BlacksmithModel(game, f, fromMenu = true) { forge, _ ->
                stash.save(forge.bag)
                stash.saveEquipped(forge.weapon, forge.armor)
            }
        }
    }
}
