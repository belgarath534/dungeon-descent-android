package com.dungeon.descent.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.dungeon.descent.Account
import com.dungeon.descent.GameModel
import com.dungeon.descent.Speech
import kotlinx.coroutines.delay

/** Settings, Account (AccountPanel.swift): sign in, the leaderboard name, the developer's gifts. */
@Composable
fun AccountScreen(game: GameModel, back: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var inbox by remember { mutableStateOf<List<Account.InboxMessage>?>(null) }
    var inboxLoads by remember { mutableIntStateOf(0) }
    val signedIn = Account.signedIn

    LaunchedEffect(signedIn, inboxLoads) { if (signedIn) Account.inbox { inbox = it } else inbox = null }
    LaunchedEffect(confirmDelete) { if (confirmDelete) { delay(5000); confirmDelete = false } }

    Place("☁ Account", back) {
        InfoText("This account system is in Alpha. An account is not required to play. The game always saves on this device no matter what. " +
            "Signed in, your World Boss damage and Tournament scores count for everyone, you get a leaderboard name, and the same account works on iPhone and the web.", color = Dim)
        InfoText(if (signedIn) "Signed in as ${Account.displayLine}" else "Not signed in — saving on this device",
            color = if (signedIn) Color(0xFF44FF88) else Dim)
        if (!signedIn) {
            OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email address") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false))
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            ActionButton("Sign In", { Account.signIn(email, password) }, spoken = "Sign in with email and password", enabled = !Account.busy, primary = true)
            ActionButton("Create Account", { Account.signUp(email, password) }, spoken = "Create new account", enabled = !Account.busy)
            ActionButton("Forgot password?", { Account.resetPassword(email) }, spoken = "Forgot password")
        } else {
            InfoText("Leaderboard name: ${Account.displayName} · ${Account.title}", color = Gold)
            OutlinedTextField(username, { username = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("Username (3–20 letters, numbers or _)") }, singleLine = true)
            ActionButton("🏷 Set Username", { Account.setUsername(username) }, spoken = "Set username")
            ActionButton("☁ Sync Save to Cloud", { com.dungeon.descent.CloudSave.sync(game, silent = false) }, spoken = "Sync save to cloud now")
            ActionButton("📥 Load from Cloud", { com.dungeon.descent.CloudSave.load(game) }, spoken = "Load save from cloud, replacing this device's save")
            ActionButton("🏆 Upload High Score", { Account.uploadScore() }, spoken = "Upload your high score to the global leaderboard")
            Heading("📬 Inbox")
            val list = inbox
            when {
                list == null -> InfoText("Loading messages...", color = Dim)
                list.isEmpty() -> InfoText("No messages.", color = Dim)
                else -> for (m in list) {
                    InfoText("From ${m.from}\n${m.message}" + if (m.coins > 0) "\n🪙 ${m.coins} Mystery Coins" else "")
                    if (m.coins > 0 && !m.claimed) ActionButton("Claim ${m.coins} coins", { Account.claim(m) { inboxLoads++ } },
                        spoken = "Claim ${m.coins} Mystery Coins from ${m.from}")
                }
            }
            ActionButton("Sign Out", { Account.signOut() }, spoken = "Sign out")
            ActionButton(if (confirmDelete) "⚠ Press again to delete" else "Delete Account", {
                if (confirmDelete) { confirmDelete = false; Account.deleteAccount() }
                else {
                    confirmDelete = true
                    Speech.announce("Press Delete Account again to confirm. This deletes your account and its cloud data. Saves on this device are kept.")
                }
            }, spoken = if (confirmDelete) "Confirm delete account" else "Delete account and its cloud data")
        }
        if (Account.message.isNotEmpty()) InfoText(Account.message, color = Color(Account.messageColor))
    }
}
