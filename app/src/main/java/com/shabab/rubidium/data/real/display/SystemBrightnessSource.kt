package com.shabab.rubidium.data.real.display

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.shabab.rubidium.data.model.SystemBrightnessState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn

/**
 * W4.3 — system brightness, shared by the real and fake hardware
 * repositories. Reads Settings.System.SCREEN_BRIGHTNESS (0–255) and
 * SCREEN_BRIGHTNESS_MODE, live via a ContentObserver while collected.
 * Writing needs WRITE_SETTINGS (Settings.System.canWrite); without it
 * the caller shows the explainer instead of crashing.
 */
object SystemBrightnessSource {

    fun observe(context: Context): Flow<SystemBrightnessState> = callbackFlow {
        fun read() = readState(context)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(read())
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.System.CONTENT_URI,
                true,
                observer
            )
        }
        trySend(read())
        awaitClose {
            runCatching {
                context.contentResolver.unregisterContentObserver(observer)
            }
        }
    }.flowOn(Dispatchers.IO)

    fun readState(context: Context): SystemBrightnessState {
        val resolver = context.contentResolver
        val value = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, -1)
        val mode = Settings.System.getInt(
            resolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        return SystemBrightnessState(
            brightness255 = value,
            auto = mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
            canWrite = Settings.System.canWrite(context)
        )
    }

    /** Writes the system brightness (0–255). Fails when WRITE_SETTINGS
     *  is not granted — the UI must check [SystemBrightnessState.canWrite]
     *  first and show the explainer instead. */
    fun set(context: Context, value255: Int): Result<Unit> {
        if (!Settings.System.canWrite(context)) {
            return Result.failure(
                SecurityException("WRITE_SETTINGS not granted — open system settings to allow it")
            )
        }
        return runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                value255.coerceIn(0, 255)
            )
            Unit
        }
    }

    /** Switches Auto/Manual brightness mode. Needs WRITE_SETTINGS too.
     *  Manual keeps the current brightness value. */
    fun setAutoMode(context: Context, auto: Boolean): Result<Unit> {
        if (!Settings.System.canWrite(context)) {
            return Result.failure(
                SecurityException("WRITE_SETTINGS not granted — open system settings to allow it")
            )
        }
        return runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (auto) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Unit
        }
    }
}
