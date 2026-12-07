package com.dungeon.descent

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.dungeon.descent.core.Soundtrack

/**
 * The game's music and each dungeon's ambience (AudioEngine.swift): music by
 * track name, crossfaded, looping; the tavern is a playlist. The files are in
 * the "music" asset pack (music/build.gradle.kts), which Google Play installs
 * with the app. Without it (a test, a debug install) everything stays quiet,
 * but what was asked for is still kept in [wanted].
 */
object Music {
    private var app: Context? = null
    private val main = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    fun attach(c: Context) { app = c.applicationContext }

    @Volatile var on = true
    @Volatile var volume = 0.7f

    /** The track the game wants now ("menu", "floor1", "tavern"...), even while music is off. */
    var wanted: String? = null; private set
    /** The Music Player chose the track: the game's own changes leave it alone until it stops. */
    var playerActive = false
    private var player: MediaPlayer? = null
    private var playing: String? = null
    private var playlistFile: String? = null
    private var hidden = false

    val playlists = mapOf("tavern" to (1..5).map { "music-tavern$it.mp3" })

    fun apply(s: Settings) {
        val was = on
        on = s.musicOn
        volume = s.musicVolume
        player?.let { p -> runCatching { p.setVolume(volume, volume) } }
        if (was && !on) { fadeOut(player); player = null; playing = null }
        if (!was && on) wanted?.let { start(it) }
        ambientSettings(s)
    }

    /** The game's music for where you are: "menu" is the menu music of the day. */
    fun track(requested: String) {
        if (playerActive) return
        play(requested)
    }

    /** The Music Player's choice, which the game's own music then leaves alone. */
    fun choose(key: String) {
        playerActive = true
        play(key)
    }

    private fun play(requested: String) {
        val name = if (requested == "menu") Soundtrack.menuTrack() else requested
        if (name == wanted && (player != null || !on || hidden)) return
        wanted = name
        if (on && !hidden) start(name)
    }

    fun stop() {
        playerActive = false
        wanted = null
        fadeOut(player)
        player = null
        playing = null
    }

    private fun fileFor(name: String): String? {
        val list = playlists[name] ?: return Soundtrack.fileForTrack(name)
        return list.filter { it != playlistFile }.random().also { playlistFile = it }
    }

    private fun start(name: String) {
        val file = fileFor(name) ?: return
        val next = open(file) ?: return
        fadeOut(player)
        player = next
        playing = name
        next.isLooping = playlists[name] == null
        if (!next.isLooping) next.setOnCompletionListener { p ->
            // A playlist: the next song, not the one just heard.
            if (p === player && wanted == name) start(name)
        }
        next.setVolume(0f, 0f)
        next.start()
        fadeIn(next, volume, 800)
    }

    /** A player for a file in the music pack, or null when it isn't installed. */
    private fun open(file: String): MediaPlayer? {
        val c = app ?: return null
        return try {
            c.assets.openFd("music/$file").use { fd ->
                MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                    prepare()
                }
            }
        } catch (_: Exception) { null }
    }

    private fun fadeIn(p: MediaPlayer, to: Float, ms: Long) {
        val steps = 10
        for (i in 1..steps) main.postDelayed({
            if (p === player || p === ambience) runCatching { val v = to * i / steps; p.setVolume(v, v) }
        }, ms * i / steps)
    }

    private fun fadeOut(p: MediaPlayer?) {
        p ?: return
        val steps = 8
        for (i in 1..steps) main.postDelayed({
            runCatching {
                if (i == steps) { p.stop(); p.release() }
                else { val v = volume * (steps - i) / steps; p.setVolume(v, v) }
            }
        }, 60L * i)
    }

    // Leaving the app: the game's music stops, unless the Music Player is playing.

    fun pause() {
        if (playerActive) return
        hidden = true
        runCatching { player?.pause() }
        runCatching { ambience?.pause() }
    }

    fun resume() {
        if (!hidden) return
        hidden = false
        val p = player
        if (p != null && playing == wanted) runCatching { if (on) p.start() }
        else wanted?.let { if (on) start(it) }
        val a = ambience
        if (a != null && ambiencePlaying == ambienceWanted) runCatching { a.start() }
        else ambienceWanted?.let { ambient(it) }
    }

    // A dungeon's ambience, by key ("frosthold", "nightmare"...), quieter than the music.

    var ambienceWanted: String? = null; private set
    private var ambience: MediaPlayer? = null
    private var ambiencePlaying: String? = null
    private var ambientOn = true
    private var ambientLevel = 0.35f

    private fun ambientSettings(s: Settings) {
        val was = ambientOn
        ambientOn = s.ambientOn
        ambientLevel = s.ambientVolume * 0.6f
        ambience?.let { a -> runCatching { a.setVolume(ambientLevel, ambientLevel) } }
        if (was && !ambientOn) { val k = ambienceWanted; ambient(null); ambienceWanted = k }
        if (!was && ambientOn) ambienceWanted?.let { ambient(it) }
    }

    fun ambient(key: String?) {
        if (key == ambienceWanted && (ambience != null || !ambientOn || hidden || key == null)) return
        ambienceWanted = key
        val old = ambience
        ambience = null
        ambiencePlaying = null
        old?.let { o -> runCatching { o.stop(); o.release() } }
        if (key == null || !ambientOn || hidden) return
        val next = Soundtrack.fileForAmbient(key)?.let(::open) ?: return
        next.isLooping = true
        next.setVolume(0f, 0f)
        next.start()
        ambience = next
        ambiencePlaying = key
        fadeIn(next, ambientLevel, 1200)
    }

    /**
     * goTo's music per screen (Router.playMusic): the menus' track for each
     * place. "" is silence; null keeps whatever is playing (the place starts
     * its own, like the World Boss or the Mine).
     */
    fun forPlace(id: String): String? = when (id) {
        "menu", "create", "settings" -> "menu"
        "bestiary", "help", "codex", "chronicles", "spire", "graveyard", "credits", "blacksmith", "sanctum", "raid" -> id
        "chat" -> "home"
        "coop", "bounty", "guilds" -> "tavern"
        "mine" -> "mine-explore"
        "hideseek" -> "hideseek-explore"
        "voidreaper", "shadowrealm", "voidmode", "siege" -> "void-reaper"
        "worldboss", "tournament", "pvp", "bossrush" -> "boss"
        "deathlog" -> ""
        else -> null
    }

    /** Plays a place's track ("" stops the music), and ends any dungeon ambience. */
    fun enter(id: String) {
        ambient(null)
        when (val t = forPlace(id)) {
            null -> {}
            "" -> silence()
            else -> track(t)
        }
    }

    /** Whether the music pack is on this device (Google Play installs it with the app). */
    val installed: Boolean get() = runCatching { app?.assets?.list("music")?.isNotEmpty() == true }.getOrDefault(false)

    /** Stops the music, the Music Player's included. */
    fun silence() { if (!playerActive) { wanted = null; fadeOut(player); player = null; playing = null } }

    /** For tests. */
    fun reset() { stop(); ambient(null); ambienceWanted = null; hidden = false }
}
