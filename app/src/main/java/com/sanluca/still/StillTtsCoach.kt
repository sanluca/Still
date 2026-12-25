package com.sanluca.still

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.sanluca.still.core.BreathingPhase
import com.sanluca.still.core.BreathingSnapshot
import com.sanluca.still.core.FiveRitesTtsCue
import com.sanluca.still.core.TibetanRite
import com.sanluca.still.core.resolveBreathingCountdownNumber
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

private val SUPPORTED_TTS_LANGUAGES = setOf("en", "it", "es", "fr", "de")
private const val PENDING_CUE_MAX_AGE_MS = 2500L
private const val DEFAULT_TTS_SPEECH_RATE = 0.92f
private const val DEFAULT_TTS_PITCH = 0.98f

internal data class OfflineVoiceDescriptor(
    val name: String,
    val language: String,
    val country: String,
    val isNetworkRequired: Boolean,
    val isInstalled: Boolean,
    val quality: Int,
    val latency: Int
)

/**
 * Risolve la lingua TTS coerente con le 5 localizzazioni effettivamente presenti
 * nelle risorse stringa di Still (EN, IT, ES, FR, DE), ripiegando su EN per altre lingue.
 */
internal fun resolveTtsLocaleForAppLanguage(deviceLocale: Locale): Locale {
    val lang = deviceLocale.language.lowercase(Locale.ROOT)
    return if (lang in SUPPORTED_TTS_LANGUAGES) {
        deviceLocale
    } else {
        Locale.ENGLISH
    }
}

/**
 * Seleziona la migliore voce rigorosamente offline e installata per la lingua richiesta.
 * Esclude qualsiasi voce che richieda connessione di rete o pacchetti non installati.
 */
internal fun selectBestOfflineVoice(
    candidates: List<OfflineVoiceDescriptor>,
    targetLocale: Locale
): String? {
    val targetLang = targetLocale.language.lowercase(Locale.ROOT)
    val targetCountry = targetLocale.country.uppercase(Locale.ROOT)

    return candidates
        .asSequence()
        .filter { !it.isNetworkRequired && it.isInstalled }
        .filter { it.language.lowercase(Locale.ROOT) == targetLang }
        .sortedWith(
            compareByDescending<OfflineVoiceDescriptor> {
                targetCountry.isNotEmpty() && it.country.uppercase(Locale.ROOT) == targetCountry
            }
                .thenByDescending { it.quality }
                .thenBy { it.latency }
                .thenBy { it.name }
        )
        .firstOrNull()
        ?.name
}

/**
 * Converte il volume percentuale (0..100) nel guadagno TTS (0.0f..1.0f)
 * mantenendo la voce chiara anche a livelli bassi ma senza mai superare 1.0f.
 */
internal fun computeTtsGain(volumePercent: Int): Float {
    val clamped = volumePercent.coerceIn(0, 100)
    if (clamped == 0) return 0f
    val normalized = clamped / 100f
    val perceptual = normalized * normalized
    return (0.20f + 0.80f * perceptual).coerceIn(0f, 1f)
}

/**
 * Tiene traccia degli utterance attivi garantendo chiamate bilanciate 1:1
 * verso il callback di ducking (true -> false) anche in caso di flush, errore o stop.
 */
internal class TtsSpeakingTracker(
    private val onSpeakingChanged: (Boolean) -> Unit
) {
    private val lock = Any()
    private val activeUtterances = HashSet<String>()
    private var speaking = false

    fun onStart(utteranceId: String) {
        val shouldNotify: Boolean
        synchronized(lock) {
            activeUtterances.add(utteranceId)
            if (!speaking) {
                speaking = true
                shouldNotify = true
            } else {
                shouldNotify = false
            }
        }
        if (shouldNotify) {
            onSpeakingChanged(true)
        }
    }

    fun onFinish(utteranceId: String) {
        val shouldNotify: Boolean
        synchronized(lock) {
            activeUtterances.remove(utteranceId)
            if (speaking && activeUtterances.isEmpty()) {
                speaking = false
                shouldNotify = true
            } else {
                shouldNotify = false
            }
        }
        if (shouldNotify) {
            onSpeakingChanged(false)
        }
    }

    fun clearAll() {
        val shouldNotify: Boolean
        synchronized(lock) {
            activeUtterances.clear()
            if (speaking) {
                speaking = false
                shouldNotify = true
            } else {
                shouldNotify = false
            }
        }
        if (shouldNotify) {
            onSpeakingChanged(false)
        }
    }

    fun isSpeaking(): Boolean = synchronized(lock) { speaking }
}

internal fun getRiteDisplayName(context: Context, rite: TibetanRite): String = when (rite) {
    TibetanRite.RITE_1 -> context.getString(R.string.rite_name_1)
    TibetanRite.RITE_2 -> context.getString(R.string.rite_name_2)
    TibetanRite.RITE_3 -> context.getString(R.string.rite_name_3)
    TibetanRite.RITE_4 -> context.getString(R.string.rite_name_4)
    TibetanRite.RITE_5 -> context.getString(R.string.rite_name_5)
}

internal fun formatBreathingPhaseCue(context: Context, phase: BreathingPhase): String = when (phase) {
    BreathingPhase.INHALE -> context.getString(R.string.tts_breath_inhale)
    BreathingPhase.HOLD_IN, BreathingPhase.HOLD_OUT -> context.getString(R.string.tts_breath_hold)
    BreathingPhase.EXHALE -> context.getString(R.string.tts_breath_exhale)
}

internal fun formatFiveRitesTtsCue(context: Context, cue: FiveRitesTtsCue): String = when (cue) {
    is FiveRitesTtsCue.StartRite -> {
        val riteName = getRiteDisplayName(context, cue.rite)
        if (cue.isTimed) {
            context.getString(R.string.tts_rite_start_timed, cue.rite.number, riteName, cue.durationSec)
        } else {
            context.getString(R.string.tts_rite_start_reps, cue.rite.number, riteName, cue.targetReps)
        }
    }
    is FiveRitesTtsCue.CountRep -> cue.rep.toString()
    is FiveRitesTtsCue.RestBeforeRite -> {
        val nextName = getRiteDisplayName(context, cue.nextRite)
        context.getString(R.string.tts_rite_rest, cue.nextRite.number, nextName)
    }
    is FiveRitesTtsCue.PrepareNextRite -> {
        val nextName = getRiteDisplayName(context, cue.nextRite)
        val prepareLabel = context.getString(R.string.text_prepare)
        val riteHeader = context.getString(
            R.string.five_rites_rite_header,
            cue.nextRite.number,
            nextName
        ).replace(" · ", ", ")
        "$prepareLabel. $riteHeader."
    }
    FiveRitesTtsCue.SessionComplete -> context.getString(R.string.tts_session_complete)
}

internal data class PendingTtsCue(
    val text: String,
    val volumePercent: Int,
    val flush: Boolean,
    val enqueuedAtMs: Long
)

/**
 * Coda limitata per i cue TTS accodati mentre il motore è ancora in inizializzazione (`onInit`).
 * Un cue con `flush = true` rimpiazza eventuali cue precedenti; un cue con `flush = false`
 * viene accodato in ordine FIFO (es. `StartRite` seguito da `CountRep(1)`).
 */
internal class TtsPendingCueQueue(
    private val maxAgeMs: Long = PENDING_CUE_MAX_AGE_MS,
    private val maxSize: Int = 4
) {
    private val queue = ArrayDeque<PendingTtsCue>()

    fun enqueue(cue: PendingTtsCue) {
        if (cue.flush) {
            queue.clear()
        } else {
            while (queue.size >= maxSize) {
                queue.removeFirst()
            }
        }
        queue.addLast(cue)
    }

    fun enqueueIfAllowed(cue: PendingTtsCue, enqueueIfInitializing: Boolean): Boolean {
        if (!enqueueIfInitializing) return false
        enqueue(cue)
        return true
    }

    fun drainValid(nowMs: Long): List<PendingTtsCue> {
        if (queue.isEmpty()) return emptyList()
        val valid = queue.filter { nowMs - it.enqueuedAtMs <= maxAgeMs }
        queue.clear()
        return valid
    }

    fun clear() {
        queue.clear()
    }
}

internal data class BreathingCountdownKey(
    val cycle: Int,
    val phase: BreathingPhase,
    val number: Int
)

internal enum class BreathingCountdownDecision {
    NONE,
    SPEAK,
    SKIPPED_SPEAKING
}

/**
 * Deduplica i cue di countdown vocale per `(currentCycle, phase, number)` e salta silenziosamente
 * la cifra se il motore TTS sta già parlando (o ha un cue ritardato pendente), evitando
 * sovrapposizioni col nome fase o accumulo di ritardi in coda.
 */
internal class BreathingCountdownCueTracker {
    private var lastHandledKey: BreathingCountdownKey? = null

    fun reset() {
        lastHandledKey = null
    }

    fun evaluate(
        snapshot: BreathingSnapshot,
        phaseChangedOnTick: Boolean,
        isCoachSpeaking: Boolean
    ): Pair<BreathingCountdownDecision, Int?> {
        if (phaseChangedOnTick || snapshot.isCompleted) {
            return BreathingCountdownDecision.NONE to null
        }
        val number = resolveBreathingCountdownNumber(
            phaseDurationSec = snapshot.phaseDurationSec,
            phaseRemainingSec = snapshot.phaseRemainingSec
        ) ?: return BreathingCountdownDecision.NONE to null

        val key = BreathingCountdownKey(
            cycle = snapshot.currentCycle,
            phase = snapshot.phase,
            number = number
        )
        if (key == lastHandledKey) {
            return BreathingCountdownDecision.NONE to null
        }
        lastHandledKey = key
        return if (isCoachSpeaking) {
            BreathingCountdownDecision.SKIPPED_SPEAKING to number
        } else {
            BreathingCountdownDecision.SPEAK to number
        }
    }
}

/**
 * Motore TTS rigorosamente offline per i cue vocali opzionali (Respirazione e 5 Riti Tibetani).
 * - Filtra esclusivamente voci locali installate (`!isNetworkConnectionRequired`) e imposta
 *   `KEY_FEATURE_NETWORK_SYNTHESIS = "false"` su ogni utterance.
 * - Ripiega silenziosamente senza errori se il motore TTS o il pacchetto vocale offline manca.
 * - Espone `onSpeakingStateChanged` bilanciato per coordinare il ducking del sottofondo audio.
 */
internal class StillTtsCoach(
    context: Context,
    onSpeakingStateChanged: (Boolean) -> Unit
) {
    private val appContext = context.applicationContext ?: context
    private val stateLock = Any()
    private val utteranceCounter = AtomicLong(0L)
    private val speakingTracker = TtsSpeakingTracker(onSpeakingStateChanged)

    private var tts: TextToSpeech? = null
    private var isInitializing = false
    private var isReady = false
    private var isOfflineVoiceAvailable = false
    private var isShutdown = false
    private val pendingCues = TtsPendingCueQueue()

    fun warmUp() {
        ensureInitialized()
    }

    fun isSpeaking(): Boolean = synchronized(stateLock) {
        if (isShutdown || !isReady || !isOfflineVoiceAvailable) {
            false
        } else {
            speakingTracker.isSpeaking()
        }
    }

    fun speak(
        text: String,
        volumePercent: Int,
        flush: Boolean = true,
        enqueueIfInitializing: Boolean = true
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || volumePercent <= 0) return

        val readyTts: TextToSpeech?
        synchronized(stateLock) {
            if (isShutdown) return
            if (isReady && isOfflineVoiceAvailable && tts != null) {
                readyTts = tts
            } else {
                readyTts = null
                if (!isReady) {
                    pendingCues.enqueueIfAllowed(
                        cue = PendingTtsCue(
                            text = trimmed,
                            volumePercent = volumePercent,
                            flush = flush,
                            enqueuedAtMs = SystemClock.elapsedRealtime()
                        ),
                        enqueueIfInitializing = enqueueIfInitializing
                    )
                }
            }
        }

        if (readyTts != null) {
            dispatchSpeak(readyTts, trimmed, volumePercent, flush)
        } else {
            ensureInitialized()
        }
    }

    fun stop() {
        val engine: TextToSpeech?
        synchronized(stateLock) {
            pendingCues.clear()
            engine = tts
        }
        try {
            engine?.stop()
        } catch (_: Exception) {
        }
        speakingTracker.clearAll()
    }

    fun shutdown() {
        val engine: TextToSpeech?
        synchronized(stateLock) {
            isShutdown = true
            isReady = false
            isInitializing = false
            isOfflineVoiceAvailable = false
            pendingCues.clear()
            engine = tts
            tts = null
        }
        try {
            engine?.stop()
        } catch (_: Exception) {
        }
        try {
            engine?.shutdown()
        } catch (_: Exception) {
        }
        speakingTracker.clearAll()
    }

    private fun ensureInitialized() {
        synchronized(stateLock) {
            if (isShutdown || isReady || isInitializing) return
            isInitializing = true
        }

        try {
            var createdEngine: TextToSpeech? = null
            createdEngine = TextToSpeech(appContext) { status ->
                onEngineInitialized(createdEngine, status)
            }
            synchronized(stateLock) {
                if (isShutdown) {
                    try {
                        createdEngine.shutdown()
                    } catch (_: Exception) {
                    }
                    return
                }
                tts = createdEngine
            }
        } catch (_: Exception) {
            synchronized(stateLock) {
                isInitializing = false
                isReady = true
                isOfflineVoiceAvailable = false
                pendingCues.clear()
            }
        }
    }

    private fun onEngineInitialized(engine: TextToSpeech?, status: Int) {
        if (engine == null) return

        val shouldShutdownImmediately = synchronized(stateLock) {
            if (isShutdown) {
                true
            } else {
                if (tts == null) tts = engine
                false
            }
        }
        if (shouldShutdownImmediately) {
            try {
                engine.shutdown()
            } catch (_: Exception) {
            }
            return
        }

        var offlineAvailable = false
        if (status == TextToSpeech.SUCCESS) {
            try {
                val deviceLocale = appContext.resources.configuration.locales[0] ?: Locale.getDefault()
                val targetLocale = resolveTtsLocaleForAppLanguage(deviceLocale)

                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                engine.setSpeechRate(DEFAULT_TTS_SPEECH_RATE)
                engine.setPitch(DEFAULT_TTS_PITCH)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        if (utteranceId != null) {
                            speakingTracker.onStart(utteranceId)
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId != null) {
                            speakingTracker.onFinish(utteranceId)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (utteranceId != null) {
                            speakingTracker.onFinish(utteranceId)
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (utteranceId != null) {
                            speakingTracker.onFinish(utteranceId)
                        }
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        if (utteranceId != null) {
                            speakingTracker.onFinish(utteranceId)
                        }
                    }
                })

                offlineAvailable = configureOfflineVoice(engine, targetLocale)
            } catch (_: Exception) {
                offlineAvailable = false
            }
        }

        val cuesToSpeak: List<PendingTtsCue>
        synchronized(stateLock) {
            isInitializing = false
            isReady = true
            isOfflineVoiceAvailable = offlineAvailable
            cuesToSpeak = if (offlineAvailable && !isShutdown) {
                pendingCues.drainValid(SystemClock.elapsedRealtime())
            } else {
                pendingCues.clear()
                emptyList()
            }
        }

        for (cue in cuesToSpeak) {
            dispatchSpeak(engine, cue.text, cue.volumePercent, cue.flush)
        }
    }

    private fun configureOfflineVoice(engine: TextToSpeech, targetLocale: Locale): Boolean {
        val rawVoices: Set<Voice> = try {
            engine.voices ?: emptySet()
        } catch (_: Exception) {
            emptySet()
        }

        val descriptors = rawVoices.map { voice ->
            val features = try {
                voice.features ?: emptySet()
            } catch (_: Exception) {
                emptySet()
            }
            OfflineVoiceDescriptor(
                name = voice.name,
                language = voice.locale?.language.orEmpty(),
                country = voice.locale?.country.orEmpty(),
                isNetworkRequired = voice.isNetworkConnectionRequired,
                isInstalled = !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED),
                quality = voice.quality,
                latency = voice.latency
            )
        }

        val bestName = selectBestOfflineVoice(descriptors, targetLocale)
        if (bestName != null) {
            val selectedVoice = rawVoices.firstOrNull { it.name == bestName }
            if (selectedVoice != null && engine.setVoice(selectedVoice) == TextToSpeech.SUCCESS) {
                return true
            }
        }

        // Fallback sicuro: usa setLanguage solo se la lingua risulta disponibile localmente
        // e non ci sono voci di rete forzate.
        val langResult = engine.setLanguage(targetLocale)
        val langAvailable = langResult != TextToSpeech.LANG_MISSING_DATA &&
            langResult != TextToSpeech.LANG_NOT_SUPPORTED
        if (!langAvailable) return false

        val activeVoice = try {
            engine.voice
        } catch (_: Exception) {
            null
        }
        return activeVoice == null || !activeVoice.isNetworkConnectionRequired
    }

    private fun dispatchSpeak(
        engine: TextToSpeech,
        text: String,
        volumePercent: Int,
        flush: Boolean
    ) {
        val gain = computeTtsGain(volumePercent)
        if (gain <= 0f) return

        val utteranceId = "still_tts_${utteranceCounter.incrementAndGet()}"
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, gain)
            @Suppress("DEPRECATION")
            putString(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS, "false")
        }
        val queueMode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        try {
            if (flush) {
                speakingTracker.clearAll()
            }
            val result = engine.speak(text, queueMode, params, utteranceId)
            if (result != TextToSpeech.SUCCESS) {
                speakingTracker.onFinish(utteranceId)
            }
        } catch (_: Exception) {
            speakingTracker.onFinish(utteranceId)
        }
    }
}
