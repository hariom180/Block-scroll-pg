# Keep Room entities & WorkManager workers
-keep class com.secondmind.app.data.local.** { *; }
-keep class com.secondmind.app.data.worker.** { *; }
# yt-dlp for Android (loads its own classes and Python by name)
-keep class com.yausername.** { *; }
