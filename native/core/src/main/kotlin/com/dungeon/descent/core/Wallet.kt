package com.dungeon.descent.core

/** The shared gold, diamond and ruby wallet used across every game mode (Wallet.swift). */
class Wallet(private val store: GameStore, var onAchievement: (String) -> Unit = {}) {
    /** Called whenever gold or diamonds change, so screens can refresh. */
    var onChange: () -> Unit = {}

    private fun read(k: String) = maxOf(0, jsParseInt(store.getItem(k) ?: "0") ?: 0)

    val gold get() = read(StoreKey.globalGold)

    fun setGold(amount: Int) { store.setItem(StoreKey.globalGold, maxOf(0, amount).toString()); onChange() }

    fun addGold(amount: Int) {
        setGold(gold + amount)
        val total = (jsParseInt(store.getItem(StoreKey.totalGoldEver) ?: "0") ?: 0) + amount
        store.setItem(StoreKey.totalGoldEver, total.toString())
        if (gold >= 300) onAchievement("ach-gold-hoarder")
        if (gold >= 1000) onAchievement("ach-gold-rich")
    }

    /** Returns false (and spends nothing) if there isn't enough gold. */
    fun spendGold(amount: Int): Boolean {
        if (gold < amount) return false
        setGold(gold - amount)
        val spent = (jsParseInt(store.getItem(StoreKey.totalGoldSpent) ?: "0") ?: 0) + amount
        store.setItem(StoreKey.totalGoldSpent, spent.toString())
        if (spent >= 600) onAchievement("ach-big-spender")
        if (spent >= 7000) onAchievement("ach-whale")
        return true
    }

    val diamonds get() = read(StoreKey.diamonds)
    fun setDiamonds(amount: Int) { store.setItem(StoreKey.diamonds, maxOf(0, amount).toString()); onChange() }
    fun addDiamonds(amount: Int) { if (amount > 0) setDiamonds(diamonds + amount) }
    fun spendDiamonds(amount: Int): Boolean { if (diamonds < amount) return false; setDiamonds(diamonds - amount); return true }

    /** 12.4: Rubies, found in dungeons and the Mine, never sold. */
    val rubies get() = read("dd_rubies")
    fun setRubies(amount: Int) { store.setItem("dd_rubies", maxOf(0, amount).toString()); onChange() }
    fun addRubies(amount: Int) { if (amount > 0) setRubies(rubies + amount) }
    fun spendRubies(amount: Int): Boolean { if (rubies < amount) return false; setRubies(rubies - amount); return true }
}
