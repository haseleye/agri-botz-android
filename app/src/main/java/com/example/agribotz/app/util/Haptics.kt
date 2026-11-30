package com.example.agribotz.app.util

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

// Acknowledges an action that has no confirmation message:
// a short vibration, or a short beep on devices without a vibration motor (many tablets)
fun Context.acknowledgeAction(durationMs: Long = 80L) {
    if (!vibrateShort(durationMs)) {
        Log.d("Haptics", "No vibration motor available, playing a short beep instead")
        playShortBeep()
    }
}

// Unlike the system touch sounds, the beep does not depend on the "Touch sounds" setting,
// it only follows the media volume
private fun playShortBeep() {
    try {
        val toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 60)
        toneGenerator.startTone(ToneGenerator.TONE_PROP_ACK, 150)

        Handler(Looper.getMainLooper()).postDelayed({ toneGenerator.release() }, 400L)
    }
    catch (e: RuntimeException) {
        Log.e("Haptics", "Playing the beep failed", e)
    }
}

private fun Context.vibrateShort(durationMs: Long): Boolean {
    val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    if (vibrator == null || !vibrator.hasVibrator()) return false

    when {
        // Touch usage, so the vibration follows the system touch feedback instead of being dropped
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            vibrator.vibrate(
                VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE),
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
            )
        }

        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
            vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
        }

        else -> {
            @Suppress("DEPRECATION")
            vibrator.vibrate(durationMs)
        }
    }

    return true
}