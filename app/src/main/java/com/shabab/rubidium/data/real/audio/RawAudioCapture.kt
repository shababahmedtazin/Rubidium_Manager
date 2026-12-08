package com.shabab.rubidium.data.real.audio

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor

/**
 * Shared raw-capture factory (W5.6). The acoustic loopback check and the
 * sound meter both need the least-processed microphone signal Android
 * allows:
 * - `UNPROCESSED` when the device reports
 *   PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED = "true";
 * - otherwise `MIC` with AutomaticGainControl / NoiseSuppressor /
 *   AcousticEchoCanceler explicitly disabled when available (the prompt's
 *   requirement — a "raw" measurement must not have the platform's AGC
 *   quietly re-gaining it mid-sweep).
 *
 * Returns null when no usable recorder could be opened. Callers must
 * treat null as an error state — never as a reason to invent samples.
 * The caller owns the returned AudioRecord (start/stop/release).
 */

/** Disable the three processing effects for [sessionId], best-effort. */
fun disableCaptureProcessingEffects(sessionId: Int) {
    // Create → disable → release: creating attaches the effect to the
    // session, setEnabled(false) turns it off, release detaches it.
    // isAvailable() is a STATIC method on each effect class (there is
    // no instance isAvailable property) — check it before creating.
    runCatching {
        if (AutomaticGainControl.isAvailable()) {
            AutomaticGainControl.create(sessionId)?.apply {
                setEnabled(false)
                release()
            }
        }
    }
    runCatching {
        if (NoiseSuppressor.isAvailable()) {
            NoiseSuppressor.create(sessionId)?.apply {
                setEnabled(false)
                release()
            }
        }
    }
    runCatching {
        if (AcousticEchoCanceler.isAvailable()) {
            AcousticEchoCanceler.create(sessionId)?.apply {
                setEnabled(false)
                release()
            }
        }
    }
}

fun supportsUnprocessedSource(audioManager: AudioManager?): Boolean =
    runCatching {
        audioManager?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)
            .equals("true", ignoreCase = true)
    }.getOrDefault(false)

@Suppress("MissingPermission")
fun openRawAudioRecord(
    audioManager: AudioManager?,
    sampleRate: Int,
    bufferSizeBytes: Int
): AudioRecord? {
    val useUnprocessed = supportsUnprocessedSource(audioManager)
    val source = if (useUnprocessed) {
        MediaRecorder.AudioSource.UNPROCESSED
    } else {
        MediaRecorder.AudioSource.MIC
    }
    val record = runCatching {
        AudioRecord(
            source,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSizeBytes
        ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
    }.getOrNull() ?: return null
    if (!useUnprocessed) {
        // MIC fallback: strip the platform processing the prompt forbids.
        disableCaptureProcessingEffects(record.audioSessionId)
    }
    return record
}
