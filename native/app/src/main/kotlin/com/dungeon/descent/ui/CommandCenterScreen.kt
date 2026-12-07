package com.dungeon.descent.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.dungeon.descent.GameModel
import com.dungeon.descent.R
import com.dungeon.descent.Sfx
import com.dungeon.descent.Speech
import com.dungeon.descent.core.CommandCenter
import com.dungeon.descent.core.SecretCodes
import com.dungeon.descent.core.jsParseInt

/** One scheduled AFK start (_ccScheduled). It goes off while the app is open. */
object CommandSchedule {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var fire: Runnable? = null
    var pending: Long? = null; private set

    fun schedule(at: Long, run: () -> Unit) {
        cancel()
        pending = at
        val r = Runnable { pending = null; fire = null; run() }
        fire = r
        main.postDelayed(r, maxOf(1000L, at - System.currentTimeMillis()))
    }

    fun cancel() {
        fire?.let(main::removeCallbacks)
        fire = null
        pending = null
    }
}

private val quick = listOf(
    Triple("▶ AFK", "start afk", "Start AFK run"), Triple("⚒ Blacksmith", "go blacksmith", "Go to Blacksmith"),
    Triple("🗼 Spire", "go spire", "Go to Spire"), Triple("🔥 Daily", "claim daily", "Claim daily reward"),
    Triple("💰 Gold", "gold", "Check gold"), Triple("🧙 Create Character", "create character", "Create a new character"),
    Triple("📖 Chronicles", "go chronicles", "Go to Chronicles"), Triple("🎉 Events", "go events", "Check events"),
    Triple("❓ Help", "help", "Show help"),
)

/**
 * #ov-command-center (CommandCenterView.swift): type or speak commands.
 * `act` carries out what a command asks for: opening a place, Endless
 * Descent, the daily reward.
 */
@Composable
fun CommandCenterScreen(game: GameModel, back: () -> Unit, act: (CommandCenter.Action) -> Unit) {
    val cc = remember { CommandCenter() }
    var input by remember { mutableStateOf("") }
    var lines by remember {
        mutableStateOf(listOf(
            CommandCenter.Line("Dungeon Descent Command Center v1.0", CommandCenter.Kind.info),
            CommandCenter.Line("Type help to see all available commands.", CommandCenter.Kind.info),
        ))
    }
    val context = LocalContext.current
    val canListen = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(context.packageManager) != null
    }

    fun execute(raw: String) {
        input = ""
        if (raw.isBlank()) return
        SecretCodes.run(raw, game.store)?.let { secret ->
            lines = lines + CommandCenter.Line("> " + raw.trim(), CommandCenter.Kind.cmd) + CommandCenter.Line(secret, CommandCenter.Kind.ok)
            Speech.announce(secret)
            Sfx.play(R.raw.sfx_unlock)
            game.achievements.check()
            game.refresh()
            return
        }
        val acct = CommandCenter.Account(game.wallet.gold, game.characters.size,
            jsParseInt(game.store.getItem("dd_soul_fragments")) ?: 0, game.mysteryCoins)
        val r = cc.run(raw, acct, scheduled = CommandSchedule.pending != null)
        lines = (lines + r.lines).takeLast(200)
        if (r.spoken.isNotEmpty()) Speech.announce(r.spoken)
        val a = r.action ?: return
        if (a is CommandCenter.Action.Create) {
            if (!game.create(a.character)) {
                lines = lines + CommandCenter.Line("Your roster is full. Delete a character first.", CommandCenter.Kind.err)
                Speech.announce("You already have the most characters you can have. Delete one first.")
                return
            }
            lines = lines + CommandCenter.Line(
                if (a.afk) "${a.character.name} created! Launching AFK mode..." else "${a.character.name} created and saved! Find them in your character list.",
                CommandCenter.Kind.ok)
            Speech.announce(if (a.afk) "${a.character.name} is ready. Launching Endless Descent." else "${a.character.name} created and saved. You can find them in your character list.")
            if (!a.afk) return
        }
        act(a)
    }

    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val heard = if (res.resultCode == Activity.RESULT_OK)
            res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
        if (heard.isNullOrBlank()) {
            lines = lines + CommandCenter.Line("Did not catch that. Try typing instead.", CommandCenter.Kind.err)
            Speech.announce("Did not catch that.")
        } else {
            lines = lines + CommandCenter.Line("Heard: \"$heard\"", CommandCenter.Kind.info)
            execute(heard)
        }
    }

    LaunchedEffect(Unit) {
        Speech.announce("Command Center open. Type a command and press Run${if (canListen) ", or press Speak" else ""}. Type help to see all commands.", 0.6)
    }

    Place("⌨️ Command Center", back) {
        InfoText("Type a command${if (canListen) " or press Speak" else ""}. Type help to see all commands.", color = Dim)
        OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), label = { Text("Command") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { execute(input) }))
        ActionButton("Run ↵", { execute(input) }, spoken = "Run the command", primary = true)
        if (canListen) ActionButton("🎤 Speak", {
            listen.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a command"))
        }, spoken = "Speak a command")
        Heading("Output")
        for (l in lines.takeLast(40)) InfoText(l.text, color = when (l.kind) {
            CommandCenter.Kind.cmd -> Gold
            CommandCenter.Kind.ok -> Color(0xFF44FF88)
            CommandCenter.Kind.err -> Danger
            CommandCenter.Kind.info -> Dim
        })
        Heading("Quick Commands")
        for ((label, cmd, said) in quick) ActionButton(label, { execute(cmd) }, spoken = said)
    }
}
