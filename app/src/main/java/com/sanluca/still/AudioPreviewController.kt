package com.sanluca.still

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.sanluca.still.core.playGongSound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class AudioPreviewController(
    context: Context,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext ?: context
    private var previewGongJob: Job? = null
    private val previewAmbientPlayer = AmbientSoundPlayer(scope)
    private var previewAmbientJob: Job? = null

    fun playBellPreview(freqHz: Double, volumePercent: Int) {
        if (volumePercent <= 0) {
            cancelBellPreview()
            return
        }
        val leaseId = SystemMediaVolumeGuard.acquire(appContext)
        previewGongJob?.cancel()
        val newJob = scope.launch(Dispatchers.Default) {
            playGongSound(appContext, freqHz, repeatCount = 1, volumePercent = volumePercent)
        }
        newJob.invokeOnCompletion {
            SystemMediaVolumeGuard.release(appContext, leaseId)
        }
        previewGongJob = newJob
    }

    fun cancelBellPreview() {
        previewGongJob?.cancel()
        previewGongJob = null
    }

    fun playAmbientPreview(
        soundscape: AmbientSoundscape,
        volumePercent: Int,
        customUri: String? = null,
        durationMs: Long = 4200L,
        fadeInSeconds: Double = 0.6,
        fadeOutSeconds: Double = 0.9,
        onPlaybackError: () -> Unit = {}
    ) {
        if (StillTimerService.isRunning) {
            previewAmbientJob?.cancel()
            previewAmbientJob = null
            previewAmbientPlayer.stopImmediate()
            return
        }
        if (soundscape == AmbientSoundscape.OFF) {
            stopAmbientPreview(fadeOutSeconds = 0.5)
            return
        }
        val leaseId = SystemMediaVolumeGuard.acquire(appContext)
        previewAmbientJob?.cancel()
        val newJob = scope.launch(Dispatchers.Default) {
            previewAmbientPlayer.start(
                context = appContext,
                soundscape = soundscape,
                volumePercent = volumePercent,
                fadeInSeconds = fadeInSeconds,
                fadeOutSeconds = fadeOutSeconds,
                customUri = customUri,
                onPlaybackError = {
                    onPlaybackError()
                    stopAmbientPreview(fadeOutSeconds = 0.0)
                }
            )
            delay(durationMs)
            val fadeJob = previewAmbientPlayer.stop(fadeOutSeconds = fadeOutSeconds)
            fadeJob?.join()
        }
        newJob.invokeOnCompletion {
            SystemMediaVolumeGuard.release(appContext, leaseId)
        }
        previewAmbientJob = newJob
    }

    fun setAmbientVolume(
        volumePercent: Int,
        restartSoundscapeIfIdle: AmbientSoundscape? = null,
        customUri: String? = null,
        durationMs: Long = 4200L,
        fadeOutSeconds: Double = 0.9,
        onPlaybackError: () -> Unit = {}
    ) {
        previewAmbientPlayer.setVolumePercent(volumePercent)
        if (restartSoundscapeIfIdle != null &&
            restartSoundscapeIfIdle != AmbientSoundscape.OFF &&
            !previewAmbientPlayer.isPlaying() &&
            !StillTimerService.isRunning
        ) {
            playAmbientPreview(
                soundscape = restartSoundscapeIfIdle,
                volumePercent = volumePercent,
                customUri = customUri,
                durationMs = durationMs,
                fadeOutSeconds = fadeOutSeconds,
                onPlaybackError = onPlaybackError
            )
        }
    }

    fun stopAmbientPreview(fadeOutSeconds: Double = 0.0) {
        if (fadeOutSeconds > 0.0) {
            val fadeJob = previewAmbientPlayer.stop(fadeOutSeconds = fadeOutSeconds)
            if (fadeJob != null) {
                val leaseId = SystemMediaVolumeGuard.acquire(appContext)
                previewAmbientJob?.cancel()
                val waitJob = scope.launch(Dispatchers.Default) {
                    fadeJob.join()
                }
                waitJob.invokeOnCompletion {
                    SystemMediaVolumeGuard.release(appContext, leaseId)
                }
                previewAmbientJob = waitJob
                return
            }
        }
        previewAmbientJob?.cancel()
        previewAmbientJob = null
        previewAmbientPlayer.stopImmediate()
    }

    fun stopAll() {
        previewGongJob?.cancel()
        previewGongJob = null
        previewAmbientJob?.cancel()
        previewAmbientJob = null
        previewAmbientPlayer.stopImmediate()
    }
}

@Composable
internal fun rememberAudioPreviewController(context: Context): AudioPreviewController {
    val coroutineScope = rememberCoroutineScope()
    val controller = remember(context, coroutineScope) {
        AudioPreviewController(context, coroutineScope)
    }
    DisposableEffect(controller) {
        onDispose {
            controller.stopAll()
        }
    }
    return controller
}
