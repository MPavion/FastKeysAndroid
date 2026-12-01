package com.martin.snippets

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Short vibration cues, switchable in settings. Uses the vibrator directly so it works from overlays. */
object Haptics {
    private fun vib(c: Context): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= 31)
            (c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") (c.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
    }.getOrNull()

    private fun fire(c: Context, predefined: Int, ms: Long) {
        if (!Store.haptics(c)) return
        val v = vib(c) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(predefined))
            else v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    /** The picker or app opens. */
    fun tick(c: Context) = fire(c, VibrationEffect.EFFECT_TICK, 15)
    /** The tab or square is picked up to be moved. */
    fun pickup(c: Context) = fire(c, VibrationEffect.EFFECT_HEAVY_CLICK, 40)
    /** The tab or square is dropped in its new place. */
    fun drop(c: Context) = fire(c, VibrationEffect.EFFECT_CLICK, 25)
}
