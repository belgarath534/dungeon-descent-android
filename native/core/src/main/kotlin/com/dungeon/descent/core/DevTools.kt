package com.dungeon.descent.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Settings → Developer Tools (DevTools.swift): password protected, the password
 * in "dd_dev_pw" ("67" until it's changed).
 */
object DevTools {
    fun password(store: GameStore): String = store.getItem("dd_dev_pw") ?: "67"

    /** confirmChangeDevPassword. Returns the problem, or null when saved. */
    fun changePassword(new: String, confirm: String, store: GameStore): String? {
        if (new.isEmpty()) return "Please enter a new password."
        if (new.length < 2) return "Password must be at least 2 characters."
        if (new != confirm) return "Passwords do not match."
        store.setItem("dd_dev_pw", new)
        return null
    }

    /** devUnlockAll: every dungeon, including the ones unlocked by trophies and clears. */
    fun unlockAll(store: GameStore) {
        val u = listOf("The Ashbound Wastes", "Frosthold Abyss", "The Sunken Archives", "The Hollow", "The Whispering Forest")
            .associateWith { JsonPrimitive(true) }
        store.setItem(StoreKey.unlocks, JsonObject(u).toString())
        store.setItem("dd_infernal_unlocked", "1")
        store.setItem("dd_dev_mode", "1")
    }

    /** devResetUnlocks: back to the Crypt only. */
    fun resetUnlocks(store: GameStore) {
        store.setItem(StoreKey.unlocks, "{}")
        store.removeItem("dd_dev_mode")
    }

    /** Every gun, and 99 of every gun part. */
    fun unlockAllGuns(store: GameStore) = Guns.all.forEach { Guns.addOwned(it.id, store) }

    fun giveAllGunParts(store: GameStore) {
        val p = Guns.partCounts(store).toMutableMap()
        for (part in Guns.parts) p[part.id] = (p[part.id] ?: 0) + 99
        Guns.savePartCounts(p, store)
    }
}
