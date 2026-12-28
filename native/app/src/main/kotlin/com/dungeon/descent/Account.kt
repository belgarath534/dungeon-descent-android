package com.dungeon.descent

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dungeon.descent.core.HighScore
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import java.time.LocalDate
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * The account (CloudAccount.swift): the same Firebase project and sign-in as
 * the iPhone and web versions, so one account and one leaderboard name work
 * everywhere. Email and password, or Google. (Apple sign-in is iPhone only.)
 */
object Account {
    /** The developer's account (Leo), the one the database rules trust. */
    const val developerUID = "WgqZGmnPKeYIymlMkx0aAg8G2T52"

    var user by mutableStateOf<FirebaseUser?>(null); private set
    /** The line under the buttons, and its colour. */
    var message by mutableStateOf(""); private set
    var messageColor by mutableLongStateOf(0xFFFF4444); private set
    var busy by mutableStateOf(false); private set

    private var game: GameModel? = null
    private var listening = false

    val signedIn get() = user != null
    val isDeveloper get() = user?.uid == developerUID

    private val auth: FirebaseAuth? get() = game?.let { g -> Online.db(g.context)?.let { FirebaseAuth.getInstance(it.app) } }
    private val db: FirebaseFirestore? get() = game?.let { g -> Online.db(g.context)?.let { FirebaseFirestore.getInstance(it.app, "dungeon-descent") } }

    init { CloudSave.report = { text, color, spoken -> if (spoken) say(text, color) else note(text, color) } }

    fun start(game: GameModel) {
        this.game = game
        if (listening) return
        val a = auth ?: return
        listening = true
        user = a.currentUser
        a.addAuthStateListener { user = it.currentUser; Friends.signedIn(it.currentUser?.uid, game) }
        Friends.signedIn(user?.uid, game)
        if (user != null) CloudSave.check(game, launch = true)
        // 12.8: the holiday gift, after the cloud save has had its chance to come down (it would replace it).
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (CloudSave.choosing) return@postDelayed
            val lines = com.dungeon.descent.core.HolidayGift.claim(game.store, game.wallet) ?: return@postDelayed
            game.refresh()
            Sfx.named("sfx-unlock")
            Speech.announce(lines.joinToString(" "), 1.0)
            game.holidayNotes = lines
        }, if (user != null) 8000L else 3000L)
    }

    private fun say(text: String, color: Long = 0xFFFF4444) {
        message = text
        messageColor = color
        Speech.announce(text)
    }

    private fun note(text: String, color: Long = 0xFF888888) { message = text; messageColor = color }

    private val now get() = System.currentTimeMillis()

    /** "Leo#x7k" from the email and the account id. */
    fun fallbackName(email: String?, uid: String) = Cloud.fallbackName(email, uid)

    /** The chosen username, or the fallback. */
    val displayName: String
        get() {
            val u = user ?: return "Adventurer"
            game?.store?.getItem("dd_username")?.takeIf { it.isNotEmpty() }?.let { return it }
            return fallbackName(u.email, u.uid)
        }

    val title: String get() = game?.store?.getItem("dd_title")?.takeIf { it.isNotEmpty() } ?: "Wanderer"

    val displayLine: String get() = user?.let { u -> u.email?.let { "$displayName ($it)" } ?: displayName } ?: ""

    // Email

    fun signIn(email: String, password: String) {
        val e = email.trim()
        if (e.isEmpty() || password.isEmpty()) { say("Please enter email and password."); return }
        val a = auth ?: run { say("Cloud not ready. Check your connection."); return }
        busy = true
        note("Signing in...")
        a.signInWithEmailAndPassword(e, password).addOnCompleteListener { t ->
            busy = false
            val u = t.result?.user
            if (t.isSuccessful && u != null) {
                message = ""
                user = u
                Speech.announce("Signed in successfully.")
                game?.let { CloudSave.check(it, launch = true) }
                db?.collection("users")?.document(u.uid)?.set(mapOf("email" to (u.email ?: ""), "updatedAt" to now), SetOptions.merge())
            } else say(signInMessage(t.exception))
        }
    }

    fun signUp(email: String, password: String) {
        val e = email.trim()
        if (e.isEmpty() || password.isEmpty()) { say("Please enter email and password."); return }
        if (password.length < 6) { say("Password must be at least 6 characters."); return }
        val a = auth ?: run { say("Cloud not ready. Check your connection."); return }
        busy = true
        note("Creating account...")
        a.createUserWithEmailAndPassword(e, password).addOnCompleteListener { t ->
            busy = false
            val u = t.result?.user
            if (t.isSuccessful && u != null) {
                message = ""
                user = u
                Speech.announce("Account created! You're signed in.")
                game?.let { CloudSave.check(it, launch = true) }
                db?.collection("users")?.document(u.uid)?.set(mapOf("email" to (u.email ?: ""), "createdAt" to now), SetOptions.merge())
            } else say(when ((t.exception as? FirebaseAuthException)?.errorCode) {
                "ERROR_EMAIL_ALREADY_IN_USE" -> "Email already in use. Try signing in."
                "ERROR_INVALID_EMAIL" -> "Invalid email address."
                "ERROR_WEAK_PASSWORD" -> "Password too weak. Use at least 6 characters."
                else -> if (t.exception is com.google.firebase.FirebaseNetworkException) "Network error. Check your connection."
                    else "Sign up failed: ${t.exception?.localizedMessage ?: "unknown error"}"
            })
        }
    }

    // Google (the old Android app's sign-in: the same Google web client, so the same Firebase account)

    /** The project's Google web client (the old app's SocialLogin webClientId). */
    const val googleWebClientId = "109323203666-sj667ngkft9jr7h85c5338bvllhl3hoq.apps.googleusercontent.com"

    fun signInWithGoogle(activity: androidx.activity.ComponentActivity) {
        val a = auth ?: run { say("Cloud not ready. Check your connection."); return }
        busy = true
        note("Opening Google sign-in...")
        val request = androidx.credentials.GetCredentialRequest.Builder()
            .addCredentialOption(com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption.Builder(googleWebClientId).build())
            .build()
        activity.lifecycleScope.launch {
            val token = try {
                val result = androidx.credentials.CredentialManager.create(activity).getCredential(activity, request)
                com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.createFrom(result.credential.data).idToken
            } catch (e: androidx.credentials.exceptions.GetCredentialCancellationException) {
                busy = false; note("Google sign-in cancelled."); return@launch
            } catch (e: Exception) {
                busy = false; say("Google sign-in failed: ${e.localizedMessage ?: "unknown error"}"); return@launch
            }
            a.signInWithCredential(com.google.firebase.auth.GoogleAuthProvider.getCredential(token, null)).addOnCompleteListener { t ->
                busy = false
                val u = t.result?.user
                if (t.isSuccessful && u != null) {
                    message = ""
                    user = u
                    Speech.announce("Signed in with Google.")
                    game?.let { CloudSave.check(it, launch = true) }
                    db?.collection("users")?.document(u.uid)?.set(mapOf("email" to (u.email ?: ""), "updatedAt" to now), SetOptions.merge())
                } else say(signInMessage(t.exception))
            }
        }
    }

    private fun signInMessage(e: Exception?): String = when ((e as? FirebaseAuthException)?.errorCode) {
        "ERROR_USER_NOT_FOUND" -> "No account found. Try creating one."
        "ERROR_WRONG_PASSWORD" -> "Wrong password."
        "ERROR_INVALID_EMAIL" -> "Invalid email address."
        "ERROR_INVALID_CREDENTIAL" -> "Wrong email or password."
        "ERROR_OPERATION_NOT_ALLOWED" -> "Email sign-in is not enabled."
        else -> if (e is com.google.firebase.FirebaseNetworkException) "Network error. Check your connection."
            else "Sign in failed: ${e?.localizedMessage ?: "unknown error"}"
    }

    fun resetPassword(email: String) {
        val e = email.trim()
        if (e.isEmpty()) { say("Enter your email address first."); return }
        val a = auth ?: run { say("Cloud not ready. Check your connection."); return }
        a.sendPasswordResetEmail(e).addOnCompleteListener { t ->
            if (t.isSuccessful) say("Password reset email sent to $e. Check your inbox.", 0xFF44FF88)
            else say("Could not send reset email. Check the address.")
        }
    }

    fun signOut() {
        auth?.signOut()
        user = null
        say("Signed out successfully. You can sign back in anytime.", 0xFF44FF88)
    }

    /** The profile and its inbox, the leaderboard entry, the reserved username and the cloud save, then the login. */
    fun deleteAccount() {
        val u = user ?: run { say("Not signed in."); return }
        val d = db ?: return
        note("⏳ Deleting account...", 0xFFFFAA44)
        val uid = u.uid
        val profile = d.collection("users").document(uid)
        profile.get().addOnCompleteListener { p ->
            val name = p.result?.getString("username")
            d.collection("saves").document(uid).delete()
            profile.collection("inbox").get().addOnSuccessListener { s -> s.documents.forEach { it.reference.delete() } }
            profile.delete()
            d.collection("leaderboard").document(uid).delete()
            name?.let { d.collection("usernames").document(it.lowercase()).delete() }
            u.delete().addOnCompleteListener { t ->
                if (t.isSuccessful) { user = null; say("Account and cloud save deleted. Saves on this device are untouched.", 0xFF44FF88) }
                else say("Could not delete. Try signing in again first.")
            }
        }
    }

    // Username

    /** checkUsername */
    fun usernameProblem(name: String): String? {
        val n = name.trim()
        return when {
            n.isEmpty() -> "Enter a username."
            n.length < 3 -> "Username must be at least 3 characters."
            n.length > 20 -> "Username must be 20 characters or fewer."
            !n.all { it.code < 128 && (it.isLetterOrDigit() || it == '_' || it == ' ') } -> "Username can only contain letters, numbers, underscores and spaces."
            "  " in n -> "Use one space between words."
            else -> null
        }
    }

    /** Reserved in "usernames" so no one else takes it. */
    fun setUsername(raw: String) {
        val name = raw.trim()
        usernameProblem(name)?.let { say(it); return }
        val u = user ?: run { say("Not signed in."); return }
        val d = db ?: return
        note("Checking availability...", 0xFFFFAA44)
        val ref = d.collection("usernames").document(name.lowercase())
        ref.get().addOnCompleteListener { snap ->
            if (!snap.isSuccessful) { say("Could not save the username. Check your connection."); return@addOnCompleteListener }
            val owner = snap.result?.getString("uid")
            if (owner != null && owner != u.uid) { say("That username is already taken. Try another."); return@addOnCompleteListener }
            ref.set(mapOf("uid" to u.uid, "username" to name)).addOnCompleteListener { w ->
                if (!w.isSuccessful) {
                    say(if ((w.exception as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
                        "Permission denied by server. Try again later." else "Could not save the username. Check your connection.")
                    return@addOnCompleteListener
                }
                d.collection("users").document(u.uid).set(mapOf("username" to name, "email" to (u.email ?: ""), "updatedAt" to now), SetOptions.merge())
                game?.store?.setItem("dd_username", name)
                say("Username set to $name. You are now on the leaderboard.", 0xFF44FF88)
            }
        }
    }

    // Leaderboards

    /** "tournament/{season}/scores/{uid}", under the leaderboard name. */
    fun uploadTournament(game: GameModel, score: Int, season: String, extra: Map<String, Any> = emptyMap(), done: () -> Unit = {}) {
        val u = user ?: run { done(); return }
        val d = db ?: run { done(); return }
        d.collection("tournament").document(season).collection("scores").document(u.uid)
            .set(mapOf("uid" to u.uid, "email" to displayName, "score" to score, "updatedAt" to now, "seasonName" to season) + extra)
            .addOnCompleteListener { done() }
    }

    /** The World Boss and the Weekly Ladder: kept with the Tournament's scores. */
    fun uploadLadder(game: GameModel, score: Int, season: String, character: String, done: () -> Unit = {}) =
        uploadTournament(game, score, season, mapOf("character" to character), done)

    /** Endless Descent rivals: puts your best floor on the ladder (signed in), then
     *  keeps the 50 best floors without your own for the run's notification. */
    fun loadRivals(game: GameModel, best: Int, name: String) {
        fun fetch() {
            val d = db ?: return
            d.collection("tournament").document(com.dungeon.descent.core.AFKRivals.season).collection("scores")
                .orderBy("score", Query.Direction.DESCENDING).limit(51).get()
                .addOnSuccessListener { snap ->
                    val me = user?.uid
                    val list = snap.documents.mapNotNull { doc ->
                        val floor = (doc.get("score") as? Number)?.toInt() ?: return@mapNotNull null
                        if (doc.id == me || floor <= 0) return@mapNotNull null
                        var n = (doc.getString("character") ?: doc.getString("email") ?: "A rival").take(40)
                        if ("@" in n) n = fallbackName(n, doc.id)
                        com.dungeon.descent.core.AFKRivals.Rival(n, floor)
                    }
                    com.dungeon.descent.core.AFKRivals.save(list, game.store)
                }
        }
        if (signedIn && best > 0) uploadLadder(game, best, com.dungeon.descent.core.AFKRivals.season, name) { fetch() } else fetch()
    }

    /** 12.3: a big moment for Dungeon Descent Chat's #hall-of-legends (CloudAccount.postLegend).
     *  The chat's server checks the sign-in and writes a fixed sentence; it only posts for
     *  chat members who haven't turned it off, at most every 10 minutes. */
    fun postLegend(event: String, info: Map<String, Any?>) {
        val u = user ?: return
        // 12.8: players choose whether their big moments are shared (co-op and the Void Reaper are shared moments).
        if (game?.store?.getItem("swift_share_legends") == "0" && event != "coop" && event != "voidreaper") return
        u.getIdToken(false).addOnSuccessListener { result ->
            val token = result.token ?: return@addOnSuccessListener
            val body = org.json.JSONObject()
            for ((k, v) in info) body.put(k, v ?: org.json.JSONObject.NULL)
            body.put("event", event)
            Thread {
                try {
                    val c = java.net.URL("https://us-central1-dungeon-descent-fbaf2.cloudfunctions.net/chatPush/legend").openConnection() as java.net.HttpURLConnection
                    c.requestMethod = "POST"
                    c.connectTimeout = 15000; c.readTimeout = 15000
                    c.doOutput = true
                    c.setRequestProperty("Authorization", "Bearer $token")
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toString().toByteArray()) }
                    c.responseCode
                    c.disconnect()
                } catch (_: Exception) {}
            }.start()
        }
    }

    /** "leaderboard/{uid}" with the High Score total. */
    fun uploadScore(done: (Boolean) -> Unit = {}) {
        val u = user ?: run { Speech.announce("You need to sign in to upload your score. Go to Settings then Account."); done(false); return }
        val store = game?.store ?: return
        val total = HighScore.load(store).total
        if (total <= 0) { Speech.announce("No score to upload yet. Play some runs first."); done(false); return }
        Speech.announce("Uploading your score of ${"%,d".format(total)} points to the leaderboard.")
        db?.collection("leaderboard")?.document(u.uid)?.set(mapOf(
            "uid" to u.uid, "username" to "$displayName · $title", "score" to total, "tag" to title, "updatedAt" to now,
        ))?.addOnCompleteListener { t ->
            Speech.announce(if (t.isSuccessful) "Score uploaded successfully. Check the leaderboard to see your rank." else "Upload failed. Check your connection.")
            done(t.isSuccessful)
        }
    }

    /** The global top 20, readable by everyone. Null when it couldn't load. */
    fun leaderboard(game: GameModel, done: (List<Cloud.Entry>?) -> Unit) =
        game.cloud.query("leaderboard", "score", limit = 20) { docs ->
            val list = docs?.map { (id, x) ->
                Cloud.Entry(x["uid"] as? String ?: id, x["username"] as? String ?: "Anonymous", (x["score"] as? Number)?.toInt() ?: 0)
            }
            list?.let(::checkWeeklyReward)
            done(list)
        }

    /** Number 1 gets 3 Mystery Coins once a week. */
    private fun checkWeeklyReward(list: List<Cloud.Entry>) {
        val me = user?.uid ?: return
        val g = game ?: return
        if (list.firstOrNull()?.id != me) return
        val key = "weekly_reward_" + weekKey()
        if (g.store.getItem(key) != null) return
        g.store.setItem(key, "1")
        g.addMysteryCoins(3)
        Speech.announce("Weekly Champion! You are number 1 on the global leaderboard this week. 3 Mystery Coins have been added to your account.")
    }

    /** "2026_w44", as the web version counts weeks. */
    fun weekKey(now: java.time.ZonedDateTime = java.time.ZonedDateTime.now()): String {
        val start = LocalDate.of(now.year, 1, 1).atStartOfDay(now.zone)
        val startDay = start.dayOfWeek.value % 7
        val days = java.time.Duration.between(start, now).toMillis() / 86_400_000.0
        val week = Math.ceil((days + startDay + 1) / 7.0).toInt()
        return "${now.year}_w$week"
    }

    // Inbox: gifts from the developer

    data class InboxMessage(val id: String, val from: String, val message: String, val coins: Int, val claimed: Boolean, val createdAt: Double)

    fun inbox(done: (List<InboxMessage>?) -> Unit) {
        val u = user ?: run { done(emptyList()); return }
        val d = db ?: run { done(null); return }
        d.collection("users").document(u.uid).collection("inbox").orderBy("createdAt", Query.Direction.DESCENDING).limit(20).get()
            .addOnSuccessListener { s ->
                done(s.documents.map {
                    InboxMessage(it.id, it.getString("from") ?: "Dungeon Descent", it.getString("message") ?: "",
                        (it.get("coins") as? Number)?.toInt() ?: 0, it.getBoolean("claimed") ?: false, (it.get("createdAt") as? Number)?.toDouble() ?: 0.0)
                })
            }.addOnFailureListener { done(null) }
    }

    fun claim(m: InboxMessage, done: (Boolean) -> Unit) {
        val u = user ?: return
        if (m.claimed) return
        db?.collection("users")?.document(u.uid)?.collection("inbox")?.document(m.id)
            ?.update(mapOf("claimed" to true, "claimedAt" to now))
            ?.addOnCompleteListener { t ->
                if (t.isSuccessful && m.coins > 0) {
                    game?.addMysteryCoins(m.coins)
                    Speech.announce("${m.coins} Mystery Coins claimed and added to your account.")
                } else if (!t.isSuccessful) Speech.announce("Could not claim. Try again.")
                done(t.isSuccessful)
            }
    }
}
