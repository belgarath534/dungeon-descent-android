package com.dungeon.descent.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import com.dungeon.descent.GlobalChat
import com.dungeon.descent.Speech

/** #screen-chat (GlobalChatView): the shared chat, with Report and Block on every message. */
@Composable
fun ChatScreen(chat: GlobalChat, back: () -> Unit) {
    DisposableEffect(chat) { chat.open(); onDispose { chat.close() } }
    @Suppress("UNUSED_EXPRESSION") chat.version
    var draft by remember { mutableStateOf("") }
    var nameDraft by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf("") }
    var askingTerms by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf<GlobalChat.Message?>(null) }
    var reason by remember { mutableStateOf("") }
    var blocking by remember { mutableStateOf<GlobalChat.Message?>(null) }

    fun sendDraft() {
        val problem = chat.send(draft)
        if (problem == null) draft = ""
        else {
            Speech.announce(problem)
            if (problem.startsWith("Your message contains")) draft = ""
        }
    }
    fun trySend() {
        if (!chat.agreed) {
            if (draft.isNotBlank()) askingTerms = true else Speech.announce("Please type a message first.")
            return
        }
        sendDraft()
    }
    fun setName() {
        val e = chat.setUsername(nameDraft)
        nameError = e ?: ""
        e?.let(Speech::announce)
    }

    Place("💬 Global Chat", back) {
        InfoText("Talk to players around the world, on iPhone, Android and the web. By chatting you agree to the Terms of Service at dungen-descent.org/terms: no tolerance for objectionable content or abusive players. Every message has Report and Block buttons.", color = Dim)
        val me = chat.username
        if (me == null) {
            Heading("Choose a username to start chatting")
            OutlinedTextField(nameDraft, { nameDraft = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("Your username") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { setName() }))
            ActionButton("Set Username", ::setName, spoken = "Set username", primary = true)
            if (nameError.isNotEmpty()) InfoText(nameError, color = Danger)
        } else {
            OutlinedTextField(draft, { draft = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Message, ${draft.length} of 200") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { trySend() }))
            ActionButton("Send", ::trySend, spoken = "Send message", primary = true)
        }
        Heading("Messages, newest last")
        if (chat.messages.isEmpty()) InfoText(chat.status, color = Dim)
        for (m in chat.messages) {
            val ago = if (m.timestamp > 0) GlobalChat.ago(m.timestamp) else ""
            InfoText("${m.username} · $ago\n${m.message}", spoken = "${m.username} said ${m.message}. $ago",
                color = if (m.username == me) Gold else androidx.compose.ui.graphics.Color.Unspecified)
            if (m.username != me && !m.system) ButtonRow(
                "Report" to { reason = ""; reporting = m }, "Report message by ${m.username}", true,
                "Block" to { blocking = m }, "Block ${m.username}", true)
        }
    }

    if (askingTerms) AlertDialog(
        onDismissRequest = { askingTerms = false },
        title = { Text("Before you post") },
        text = { Text("Chat messages and community enemies are seen by all players. By continuing you agree to the Dungeon Descent Terms of Service at dungen-descent.org/terms. There is no tolerance for objectionable content or abusive players. Content that breaks the rules is removed. You can report or block anyone. Do you agree?") },
        confirmButton = { TextButton({ askingTerms = false; chat.agree(); sendDraft() }) { Text("I agree") } },
        dismissButton = { TextButton({ askingTerms = false; Speech.announce("You need to agree to the Terms of Service to post.") }) { Text("Cancel") } },
    )
    reporting?.let { m ->
        AlertDialog(
            onDismissRequest = { reporting = null },
            title = { Text("Report this message") },
            text = {
                OutlinedTextField(reason, { reason = it.take(200) }, Modifier.fillMaxWidth(),
                    label = { Text("Reason (optional): for example offensive, harassment, spam") })
            },
            confirmButton = { TextButton({ chat.report(m, reason); reporting = null }) { Text("Send report") } },
            dismissButton = { TextButton({ reporting = null; Speech.announce("Report cancelled.") }) { Text("Cancel") } },
        )
    }
    blocking?.let { m ->
        AlertDialog(
            onDismissRequest = { blocking = null },
            title = { Text("Block ${m.username}?") },
            text = { Text("You will no longer see their chat messages or community enemies. You can unblock everyone later in Settings, Chat.") },
            confirmButton = { TextButton({ chat.block(m.username); blocking = null }, Modifier.semantics { contentDescription = "Block ${m.username}, confirm" }) { Text("Block", color = Danger) } },
            dismissButton = { TextButton({ blocking = null }) { Text("Cancel") } },
        )
    }
}
