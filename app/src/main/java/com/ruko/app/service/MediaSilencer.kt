package com.ruko.app.service

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.view.KeyEvent
import com.ruko.app.data.Store

/** Stops the video's sound while the pause screen is up. */
class MediaSilencer(context: Context, private val store: Store) {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setOnAudioFocusChangeListener { }
        .build()

    fun silence() {
        runCatching {
            audio.requestAudioFocus(focus)
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
            // Mute only if the user had not muted media themselves.
            if (!audio.isStreamMute(AudioManager.STREAM_MUSIC)) {
                store.mutedByUs = true
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            }
        }
    }

    fun restore() {
        runCatching {
            if (store.mutedByUs) {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
                store.mutedByUs = false
            }
            audio.abandonAudioFocusRequest(focus)
        }
    }
}
