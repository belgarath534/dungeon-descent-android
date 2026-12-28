package com.dungeon.descent.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dungeon.descent.RunModel
import com.dungeon.descent.Speech
import com.dungeon.descent.core.Progression
import com.dungeon.descent.core.Sanity
import com.dungeon.descent.core.SkillTabs
import com.dungeon.descent.core.Skills
import com.dungeon.descent.core.Spirits
import com.dungeon.descent.core.TrueEnding
import kotlinx.coroutines.delay

/** The pages the run's buttons open while exploring (iOS's overlays). */
enum class RunPage { stats, spirits, skills, flee }

/** What Stats says when it opens (statsSpoken). */
fun statsSpoken(model: RunModel): String {
    val r = model.run
    return "${r.name} the ${r.race} ${r.cls} on ${r.difficulty.id}. Level ${r.level}. HP ${r.hp} of ${r.maxHp}. SP ${r.sp} of ${r.maxSp}. " +
        "Attack ${r.atk.first + r.totalAtkBonus} to ${r.atk.last + r.totalAtkBonus}. Defense ${r.totalDef}. Gold ${r.gold}. Kills ${r.kills}. " +
        "Floor ${r.floor} of 10. Skills unlocked: ${model.skills.size} of ${Skills.all(r.cls).size}." +
        if (Sanity.active(r)) " Sanity: ${Sanity.value(r)} percent." else ""
}

/** StatsOverlay: the character, the run so far, skills, the bag and the death log. */
@Composable
fun StatsPage(model: RunModel, close: () -> Unit) {
    val r = model.run
    val needed = if (r.level < r.levelCap) "${Progression.xpNeeded(r.level)}" else "MAX"
    Heading("📊 ${r.name}")
    ActionButton("← Close", { close(); Speech.announce("Stats closed.") }, spoken = "Close stats")
    Heading("Character")
    InfoText("Class: ${r.race} ${r.cls}")
    InfoText("Profession: ${r.prof}")
    InfoText("Dungeon: ${r.dungeon}")
    InfoText("Difficulty: ${r.difficulty.id}")
    Heading("Combat Stats")
    InfoText("Level ${r.level}. XP ${r.xp} of $needed.")
    InfoText("Floor ${r.floor} of 10.")
    InfoText("HP ${r.hp} of ${r.maxHp}. SP ${r.sp} of ${r.maxSp}.")
    InfoText("Lives ${r.lives} of ${r.maxLives}.")
    InfoText("Attack ${r.atk.first + r.totalAtkBonus} to ${r.atk.last + r.totalAtkBonus}. Defense ${r.totalDef}.")
    InfoText("Gold ${r.gold}.")
    Heading("Run Progress")
    InfoText("Enemies slain: ${r.kills}.")
    InfoText("Potions used: ${if (r.usedPotion) "yes" else "none yet"}.")
    InfoText("New Game+: ${if (r.ngPlus) "active" else "no"}.")
    val skills = model.skills
    Heading("Unlocked Skills (${skills.size} of ${Skills.all(r.cls).size})")
    if (skills.isEmpty()) InfoText("No skills unlocked yet. Level up to choose skills.", color = Dim)
    for (s in skills) InfoText("${s.icon} ${s.name}, ${s.tier}. ${model.skillCost(s)} SP.",
        spoken = "${s.name}, ${s.tier}. ${model.skillCost(s)} SP.")
    Heading("Inventory (${r.inventory.size} items)")
    if (r.inventory.isEmpty()) InfoText("Empty satchel.", color = Dim)
    else {
        // 12.8 (FightFireWithFire): the same item once, with how many.
        val stacks = r.inventory.groupBy { it.name + "|" + it.type }.values.map { it.first() to it.size }
        InfoText(stacks.joinToString(", ") { (i, n) -> "${i.icon} ${i.name}" + if (n > 1) " ×$n" else "" },
            spoken = stacks.joinToString(", ") { (i, n) -> i.name + if (n > 1) ", $n of them" else "" } + ".")
    }
    val deaths = model.character.deaths
    if (deaths.isNotEmpty()) {
        Heading("Death Log")
        for (d in deaths) InfoText(
            "☠ Floor ${d.floor} · Lv ${if (d.level > 0) "${d.level}" else "?"} · ${d.date}\n" +
                "Slain by ${d.killedBy}, ${d.kills} kills, ${d.gold}g${if (d.bestDmg > 0) ", best hit ${d.bestDmg}" else ""}.\n${d.flavor}")
    }
}

/** SpiritsOverlay: your companion spirits; activate one. */
@Composable
fun SpiritsPage(model: RunModel, close: () -> Unit) {
    val list = Spirits.available(model.earnedSpirits)
    LaunchedEffect(Unit) { Speech.announce("Your spirits. ${list.size} collected. Swipe through to activate one.", 0.6) }
    Heading("✨ Your Spirits")
    for (sp in list) {
        val active = model.run.spirit == sp.id
        ActionButton("${sp.icon} ${sp.name}${if (active) " ✓" else ""}", { model.switchSpirit(sp.id) },
            spoken = (if (active) "Currently active: " else "Activate ") + "${sp.name}. ${sp.ability}", enabled = !active)
        InfoText(sp.ability, color = Dim)
    }
    ActionButton("← Close", { close(); Speech.announce("Spirits closed.") }, spoken = "Close spirits")
}

/** SkillBookOverlay: your skills in tabs, with Move Up and Move Down on the All tab. */
@Composable
fun SkillBookPage(model: RunModel, close: () -> Unit) {
    val all = model.skills
    val cls = model.run.cls
    var tab by remember { mutableStateOf<SkillTabs.Tab?>(null) }
    LaunchedEffect(Unit) {
        Speech.announce(if (all.isEmpty()) "Skill Book. Level up to unlock skills."
            else "Skill Book. ${all.size} skills unlocked, in tabs: Attack, Healing, Defense and Buffs. Use Move Up and Move Down on the All tab to reorder.", 0.6)
    }
    Heading("📖 Skill Book")
    val effects = all.map { it.effect }
    val tabs = SkillTabs.present(effects, cls)
    if (effects.size > 4 && tabs.size > 1) {
        fun count(t: SkillTabs.Tab) = effects.count { SkillTabs.tab(it, cls) == t }
        ChoiceGroup(listOf(Choice("all", "All (${effects.size})")) + tabs.map { Choice(it.id, "${it.icon} ${it.title} (${count(it)})") },
            selected = tab?.id ?: "all") { id ->
            tab = tabs.firstOrNull { it.id == id }
            Speech.announce("${tab?.title ?: "All"} skills. ${tab?.let(::count) ?: effects.size}.")
        }
    }
    if (all.isEmpty()) InfoText("No skills unlocked yet. Level up to choose your first skill.")
    val list = all.filter { tab == null || SkillTabs.tab(it.effect, cls) == tab }
    list.forEachIndexed { i, sk ->
        InfoText("${sk.icon} ${sk.name} · ${sk.tier}\n${sk.desc}\n${model.skillCost(sk)} SP",
            spoken = "${i + 1} of ${list.size}. ${sk.name}. ${sk.tier}. ${sk.desc} Costs ${model.skillCost(sk)} SP.")
        // Reordering works on the whole list (the All tab).
        if (tab == null) {
            ButtonRow("▲ Up" to { model.moveSkill(sk.effect, -1) }, "Move ${sk.name} up", i > 0,
                "▼ Down" to { model.moveSkill(sk.effect, 1) }, "Move ${sk.name} down", i < list.size - 1)
        }
    }
    ActionButton("← Close", { close(); Speech.announce("Skill book closed.") }, spoken = "Close skill book")
}

/** The title cards: the run's opening quote and the dungeon's intro. */
@Composable
fun StartCardPanel(model: RunModel, card: RunModel.Card) {
    Heading(card.eyebrow)
    if (card.title.isNotEmpty()) Heading(card.title)
    InfoText(card.text)
    card.byline?.let { InfoText(it, color = Dim) }
    ActionButton("Skip", model::skipStartCard, spoken = "Skip the intro")
}

/** BossPreviewOverlay: the boss's card, until you press Face It. */
@Composable
fun BossPreviewPanel(model: RunModel, card: RunModel.Card) {
    Heading(card.eyebrow)
    Heading(card.title, big = true)
    InfoText(card.text)
    card.byline?.let { InfoText(it, color = Gold) }
    ActionButton("⚔ Face It", model::faceBoss, spoken = "Face the boss", primary = true)
}

/** The True Ending: the lines appear one by one, then the title. */
@Composable
fun TrueEndingScreen(model: RunModel, onLeave: () -> Unit) {
    var shown by remember { mutableIntStateOf(0) }
    var titled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        var t = 0.0
        for ((i, line) in TrueEnding.lines.withIndex()) {
            delay(((line.second - t) * 1000).toLong())
            t = line.second
            shown = i + 1
            Speech.announce(line.first)
        }
        delay(((TrueEnding.TITLE_AT - t) * 1000).toLong())
        titled = true
        Speech.announce("Dungeon Master. ${TrueEnding.SUBTITLE}")
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        for (i in 0 until shown) InfoText(TrueEnding.lines[i].first, color = Dim)
        if (titled) {
            Heading(TrueEnding.TITLE, big = true)
            InfoText(TrueEnding.SUBTITLE, color = Gold)
            ActionButton("🏠 Return Home", { model.closeTrueEnding(); onLeave() }, spoken = "Return home", primary = true)
        }
    }
}
