package com.dungeon.descent.core

import kotlinx.serialization.Serializable

/** Tonight's conditions in a dungeon (Weather.swift). */
@Serializable
data class Weather(
    val id: String, val name: String, val icon: String, val desc: String, val effect: String,
    var enemyAtkMult: Double = 1.0, var playerAtkMult: Double = 1.0, var goldMult: Double = 1.0,
    var combatBonus: Double = 0.0, var roomHpLoss: Int = 0, var hpBonus: Int = 0, var spBonus: Int = 0,
    var spDiscount: Int = 0, var potionBoost: Double = 0.0, var damageTaken: Double = 1.0, var hpPerKill: Int = 0,
    /** Ancient Curse: 1 HP more from every enemy hit, whatever your defense. */
    var cursedArmor: Boolean = false,
    /** The Hollow's Silent Night: the Weeping Child comes twice as often. */
    var silentNight: Boolean = false,
    /** The Hollow's Full Moon: enemies 20% stronger. */
    var enemyMult: Double = 1.0,
) {
    val quiet get() = effect.startsWith("No special effects")

    /** What's said when the run begins. */
    val announcement: String
        get() {
            val lead = if (id in setOf("foggy-night", "full-moon", "silent-night", "witching-hour", "still-and-cold")) "Tonight in the Hollow" else "Dungeon condition"
            return "$icon $lead: $name. $desc" + (if (quiet) "" else " Effect: $effect")
        }

    companion object {
        private fun w(id: String, name: String, icon: String, desc: String, effect: String, set: (Weather) -> Unit = {}) =
            Weather(id, name, icon, desc, effect).also(set)

        val common: List<Weather> = listOf(
            w("blood-moon", "Blood Moon", "🩸", "A crimson moon hangs overhead. Violence feels closer tonight.", "Enemies deal +20% damage. You deal +20% damage.") { it.enemyAtkMult = 1.2; it.playerAtkMult = 1.2 },
            w("divine-light", "Divine Blessing", "✨", "A warm golden light fills the dungeon. Something watches over you.", "+15 max HP this run. Potions heal 25% more.") { it.hpBonus = 15; it.potionBoost = 0.25 },
            w("cursed-fog", "Cursed Fog", "🌫️", "A grey mist clings to everything. Navigation feels wrong.", "Combat encounters +20% more frequent.") { it.combatBonus = 0.2 },
            w("dead-calm", "Dead Calm", "🕯️", "Total silence. Not even the rats move.", "Enemies have -15% attack. Gold drops +30%.") { it.enemyAtkMult = 0.85; it.goldMult = 1.3 },
            w("fever-run", "Fever Run", "🔥", "The walls pulse with heat. Your blood is up.", "You deal +30% damage but take +15% more.") { it.playerAtkMult = 1.3; it.damageTaken = 1.15 },
            w("still-air", "Still Air", "💨", "Nothing unusual. The dungeon breathes slowly.", "No special effects."),
        )

        val byDungeon: Map<String, List<Weather>> = mapOf(
            "The Ashbound Wastes" to listOf(
                w("scorching-heat", "Scorching Heat", "☀️", "The air burns your lungs. Every step costs more.", "You lose 2 HP per room entered. Enemies are weakened -15% ATK.") { it.roomHpLoss = 2; it.enemyAtkMult = 0.85 },
                w("ash-storm", "Ash Storm", "🌪️", "A wall of ash blots out the sky. Breathing is difficult.", "Gold drops +50%. Combat encounters +15% more frequent.") { it.goldMult = 1.5; it.combatBonus = 0.15 },
                w("ember-rain", "Ember Rain", "🔥", "Burning cinders fall from above. The ground is hot.", "You deal +25% damage. Enemies deal +25% damage.") { it.playerAtkMult = 1.25; it.enemyAtkMult = 1.25 },
                w("cooled-ashes", "Cooled Ashes", "⚫", "The wastes are quiet today. The fire has burned itself out.", "+20 max HP this run. Potions heal 30% more.") { it.hpBonus = 20; it.potionBoost = 0.3 },
                w("burning-winds", "Burning Winds", "💨", "Hot winds from the east. They carry the scent of something dead.", "Enemies are 20% stronger but drop double gold.") { it.enemyAtkMult = 1.2; it.goldMult = 2.0 },
            ),
            "Frosthold Abyss" to listOf(
                w("blizzard", "Blizzard", "❄️", "A whiteout. You can barely see your hands in front of you.", "Combat chance -10%. Enemy ATK +25% — they hunt by smell.") { it.combatBonus = -0.1; it.enemyAtkMult = 1.25 },
                w("frozen-moon", "Frozen Moon", "🌕", "Ice crystal light everywhere. Beautiful and deadly.", "Enemies deal +20% damage. You deal +30% damage.") { it.enemyAtkMult = 1.2; it.playerAtkMult = 1.3 },
                w("black-ice", "Black Ice", "🖤", "The floor is treacherous. One wrong step.", "You lose 3 HP per room entered. Gold drops +40%.") { it.roomHpLoss = 3; it.goldMult = 1.4 },
                w("cold-clarity", "Cold Clarity", "🌨️", "Crisp cold air sharpens the mind.", "+10 SP max. Skills cost 2 less SP this run.") { it.spBonus = 10; it.spDiscount = 2 },
                w("dead-winter", "Dead Winter", "💀", "The abyss is completely still. Even the ice makes no sound.", "No special effects. The cold is the only enemy."),
            ),
            "The Sunken Archives" to listOf(
                w("rising-tides", "Rising Tides", "🌊", "Water levels are higher than usual. Entire sections are flooded.", "+15% combat encounters. Enemies deal +15% damage.") { it.combatBonus = 0.15; it.enemyAtkMult = 1.15 },
                w("ancient-curse", "Ancient Curse", "📜", "A curse written in an unknown language activates.", "You lose 1 HP per enemy attack regardless of defense.") { it.cursedArmor = true },
                w("library-silence", "Library Silence", "🤫", "An unnatural silence. Even combat feels muted.", "Gold drops +35%. Potions heal 20% more.") { it.goldMult = 1.35; it.potionBoost = 0.2 },
                w("ink-flood", "Ink Flood", "🖋️", "Black ink seeps from the walls. The texts are being erased.", "Enemies are 15% stronger but drop 40% more gold.") { it.enemyAtkMult = 1.15; it.goldMult = 1.4 },
                w("dry-archives", "Dry Archives", "📚", "The water has receded. The archives breathe.", "+20 max HP. No other effects.") { it.hpBonus = 20 },
            ),
            "Crypt of Malachar" to listOf(
                w("dead-restless", "The Dead Stir", "💀", "Something has disturbed the ancient dead. They rise with purpose.", "Enemies deal +20% damage. Gold drops +50%.") { it.enemyAtkMult = 1.2; it.goldMult = 1.5 },
                w("crypt-mist", "Crypt Mist", "🌫️", "A pale mist fills every corridor. The cold seeps into your bones.", "You lose 2 HP per room. Potions heal 30% more.") { it.roomHpLoss = 2; it.potionBoost = 0.3 },
                w("unholy-night", "Unholy Night", "🩸", "The walls weep blood. Something ancient awakens deep below.", "Enemies deal +30% damage. You deal +30% damage.") { it.enemyAtkMult = 1.3; it.playerAtkMult = 1.3 },
                w("hallowed-ground", "Hallowed Ground", "✝️", "Ancient prayers still echo in this crypt. Something protects you.", "+25 max HP this run. Potions heal 40% more.") { it.hpBonus = 25; it.potionBoost = 0.4 },
                w("bone-silence", "The Silence of Bones", "🕯️", "Not even a rattle. The dead sleep deeply tonight.", "No special effects. The crypt is at peace."),
            ),
            "The Whispering Forest" to listOf(
                w("cursed-whispers", "Cursed Whispers", "👁️", "The voices grow louder. They speak of things that should not be.", "You lose 1 HP per room. Enemy ATK +15%.") { it.roomHpLoss = 1; it.enemyAtkMult = 1.15 },
                w("wild-hunt", "The Wild Hunt", "🐺", "Something ancient runs through the forest tonight. It is hunting.", "+30% combat encounters. Enemies deal +20% damage.") { it.combatBonus = 0.3; it.enemyAtkMult = 1.2 },
                w("forest-blessing", "Forest Blessing", "🌿", "The forest chooses to protect you tonight. The whispers are kind.", "+20 max HP. Heal 2 HP per enemy killed.") { it.hpBonus = 20; it.hpPerKill = 2 },
                w("silver-fog", "Silver Fog", "🌙", "A pale moonlit fog rolls in. Gold gleams beneath your feet.", "Gold drops +60%. Combat encounters -10%.") { it.goldMult = 1.6; it.combatBonus = -0.1 },
                w("deep-dark", "The Deep Dark", "🌑", "The forest closes its canopy. No light reaches the floor.", "You deal +25% damage. Enemies deal +25% damage.") { it.playerAtkMult = 1.25; it.enemyAtkMult = 1.25 },
            ),
            "The Abyssal Deep" to listOf(
                w("crushing-depth", "Crushing Depth", "💀", "The pressure at this depth is immense. Every room costs you.", "Lose 2 HP per room. Enemies deal +10% damage.") { it.roomHpLoss = 2; it.enemyAtkMult = 1.1 },
                w("bioluminescent", "Bioluminescent Bloom", "✨", "The water glows with ancient light. Gold shimmers everywhere.", "Gold drops +60%.") { it.goldMult = 1.6 },
                w("dead-calm", "Dead Calm", "🌑", "The abyss is perfectly still. Not even the creatures stir.", "No special effects. An eerie peace."),
                w("thermal-vent", "Thermal Vent", "🌋", "Warm currents from below carry strange energy. Healing flows easier.", "Heal 3 HP per enemy killed.") { it.hpPerKill = 3 },
                w("strong-current", "The Current", "🌊", "A deep current runs through everything. Skills flow easily.", "Skills cost 2 less SP this run.") { it.spDiscount = 2 },
                w("midnight-zone", "Midnight Zone", "🔵", "At this depth no light reaches. Enemies are disoriented.", "Enemy ATK -20%. You deal +15% damage.") { it.enemyAtkMult = 0.8; it.playerAtkMult = 1.15 },
            ),
            "The Hollow" to listOf(
                w("foggy-night", "Foggy Night", "🌫️", "A thick fog fills the Hollow. Visibility is nearly zero. The house feels closer.", "Combat chance +15%. Something is moving in the fog.") { it.combatBonus = 0.15 },
                w("full-moon", "Full Moon", "🌕", "Moonlight pours through broken windows. The shadows are sharp. The dead are restless.", "Enemies are 20% stronger but drop 50% more gold.") { it.enemyMult = 1.2; it.goldMult = 1.5 },
                w("silent-night", "Silent Night", "🤫", "The Hollow is perfectly silent. Even your footsteps make no sound. Something is listening.", "The Weeping Child appears twice as often.") { it.silentNight = true },
                w("witching-hour", "The Witching Hour", "🕛", "It is exactly midnight in the Hollow. The clocks stopped at this moment years ago.", "You deal 25% more damage.") { it.playerAtkMult = 1.25 },
                w("still-and-cold", "Still and Cold", "❄️", "Nothing unusual. The Hollow is quiet and cold. The house is just waiting.", "No special effects. The house observes."),
            ),
        )

        /** rollDungeonWeather: dungeons without their own table share the common one. */
        fun roll(dungeon: String, dice: Dice): Weather { val pool = byDungeon[dungeon] ?: common; return pool[dice.roll(0..pool.size - 1)].copy() }

        /** applyDungeonWeatherBonuses: max HP and SP for the run. */
        fun start(run: Run, dice: Dice) {
            val w = roll(run.dungeon, dice)
            run.weather = w
            if (w.hpBonus > 0) { run.maxHp += w.hpBonus; run.hp = minOf(run.maxHp, run.hp + w.hpBonus) }
            if (w.spBonus > 0) { run.maxSp += w.spBonus; run.sp = minOf(run.maxSp, run.sp + w.spBonus) }
        }
    }
}
