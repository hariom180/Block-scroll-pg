package com.ruko.app.core

/** The apps whose short-video feeds Ruko can stop. */
enum class TargetApp(val packageName: String, val label: String, val letter: String) {
    YOUTUBE("com.google.android.youtube", "YouTube Shorts", "Y"),
    INSTAGRAM("com.instagram.android", "Instagram Reels", "I"),
    SNAPCHAT("com.snapchat.android", "Snapchat Spotlight", "S");

    companion object {
        fun fromPackage(packageName: String): TargetApp? = entries.firstOrNull { it.packageName == packageName }
    }
}
