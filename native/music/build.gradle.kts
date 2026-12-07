// The game's music and ambience (www/audio, about 290 MB): too big for the
// app's own download on Google Play (200 MB), so it's an install-time asset
// pack, which Play downloads with the app. The files are copied here when the
// app is built, so they're kept once in git, with the web version's.
plugins {
    id("com.android.asset-pack")
}

assetPack {
    packName.set("music")
    dynamicDelivery {
        deliveryType.set("install-time")
    }
}

val syncMusic = tasks.register<Sync>("syncMusic") {
    from(rootDir.resolve("../www/audio")) {
        include("music-*.mp3", "ambient-*.mp3", "hunter-music*.mp3")
    }
    into(layout.projectDirectory.dir("src/main/assets/music"))
}
tasks.configureEach { if (name != "syncMusic" && !name.startsWith("clean")) dependsOn(syncMusic) }
