package com.dungeon.descent.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/*
 * Shared pieces for the screens, built for TalkBack first:
 * - every section starts with a real heading, so swiping by headings jumps between them;
 * - a button says what it does, with the numbers that matter (cost, HP), in one stop;
 * - a choice list is a radio group, so TalkBack says "selected" and "3 of 8".
 */

val Gold = Color(0xFFE0C080)
val Dim = Color(0xFFB0A890)
val Danger = Color(0xFFE05050)

@Composable
fun Heading(text: String, big: Boolean = false, modifier: Modifier = Modifier) {
    Text(
        text,
        style = if (big) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
        color = Gold,
        modifier = modifier.padding(top = if (big) 8.dp else 16.dp, bottom = 6.dp).semantics { heading() },
    )
}

/** A full-width button. [spoken] replaces the visible text for TalkBack (e.g. without an emoji). */
@Composable
fun ActionButton(
    label: String,
    onClick: () -> Unit,
    spoken: String? = null,
    enabled: Boolean = true,
    primary: Boolean = false,
) {
    val m = Modifier.fillMaxWidth().padding(vertical = 3.dp).let { base ->
        if (spoken != null) base.semantics { contentDescription = spoken } else base
    }
    if (primary) Button(onClick = onClick, enabled = enabled, modifier = m) { Text(label) }
    else OutlinedButton(onClick = onClick, enabled = enabled, modifier = m) { Text(label) }
}

/** Two buttons side by side (e.g. Yes / No). */
@Composable
fun ButtonPair(left: String, onLeft: () -> Unit, right: String, onRight: () -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        Button(onClick = onLeft, modifier = Modifier.weight(1f).padding(end = 4.dp)) { Text(left) }
        OutlinedButton(onClick = onRight, modifier = Modifier.weight(1f).padding(start = 4.dp)) { Text(right) }
    }
}

/** One stop for TalkBack: the whole block is read as [spoken]. */
@Composable
fun InfoText(text: String, spoken: String? = null, color: Color = Color.Unspecified) {
    Text(
        text,
        color = color,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
            .let { if (spoken != null) it.semantics { contentDescription = spoken } else it },
    )
}

data class Choice(val id: String, val label: String, val detail: String = "")

/** A radio group: one row per choice, the label and detail read together. */
@Composable
fun ChoiceGroup(choices: List<Choice>, selected: String?, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        for (c in choices) {
            val on = c.id == selected
            Row(
                Modifier.fillMaxWidth()
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(c.id) })
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = on, onClick = null)
                Column(Modifier.padding(start = 8.dp)) {
                    Text(c.label, style = MaterialTheme.typography.bodyLarge)
                    if (c.detail.isNotEmpty()) Text(c.detail, style = MaterialTheme.typography.bodyMedium, color = Dim)
                }
            }
        }
    }
}

@Composable
fun Block(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), content = content)
}
