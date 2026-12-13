package com.sanluca.still

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import kotlin.math.roundToInt

/**
 * Astrazione interna del mixer STREAM_MUSIC e dello storage di ripristino per consentire
 * test unitari deterministici della macchina a stati senza dipendere dall'hardware audio.
 */
internal interface MediaVolumeBackend {
    val isVolumeFixed: Boolean
    fun getMaxVolume(): Int
    fun getCurrentVolume(): Int
    fun setVolume(index: Int): Boolean
    fun getActiveRouteInfo(): MediaOutputRoute
    fun loadPersistedSnapshot(): PersistedVolumeSnapshot?
    fun savePersistedSnapshot(snapshot: PersistedVolumeSnapshot)
    fun clearPersistedSnapshot()
}

internal data class MediaOutputRoute(
    val routeKey: String,
    val isExternalOrHeadset: Boolean
)

internal data class PersistedVolumeSnapshot(
    val originalVolume: Int,
    val appliedVolume: Int,
    val routeKey: String
)

internal class SystemMediaVolumeController(
    private val speakerCarrierFraction: Float = SPEAKER_CARRIER_FRACTION,
    private val headsetCarrierFraction: Float = HEADSET_CARRIER_FRACTION
) {
    private val lock = Any()
    private val activeLeases = LinkedHashSet<Long>()
    private var nextLeaseId = 1L
    private var activeSnapshot: PersistedVolumeSnapshot? = null

    fun acquire(backend: MediaVolumeBackend): Long = synchronized(lock) {
        val leaseId = nextLeaseId++
        val wasEmpty = activeLeases.isEmpty()
        activeLeases.add(leaseId)

        if (!wasEmpty) {
            return@synchronized leaseId
        }

        if (backend.isVolumeFixed) {
            return@synchronized leaseId
        }
        val maxVol = backend.getMaxVolume()
        if (maxVol <= 0) {
            return@synchronized leaseId
        }

        val route = backend.getActiveRouteInfo()
        val currentVol = backend.getCurrentVolume().coerceIn(0, maxVol)

        // Verifica eventuale snapshot pendente su disco (es. cambio route durante sessione precedente)
        val pendingSnapshot = backend.loadPersistedSnapshot()
        if (pendingSnapshot != null) {
            if (pendingSnapshot.routeKey == route.routeKey &&
                currentVol == pendingSnapshot.appliedVolume
            ) {
                activeSnapshot = pendingSnapshot
                return@synchronized leaseId
            } else {
                backend.clearPersistedSnapshot()
            }
        }

        val targetFraction = if (route.isExternalOrHeadset) {
            headsetCarrierFraction
        } else {
            speakerCarrierFraction
        }
        val desiredVol = (maxVol * targetFraction).roundToInt().coerceIn(1, maxVol)

        // Alza STREAM_MUSIC solo se inferiore alla portante calibrata:
        // - Da 0 o volume basso garantisce sempre il livello di riferimento (85% speaker, 55% cuffie).
        // - Se l'utente aveva già alzato manualmente il telefono oltre la portante (es. 100%), lo rispetta.
        if (currentVol >= desiredVol) {
            return@synchronized leaseId
        }

        val appliedVol = applyVolumeWithSafeHeadsetFallback(
            backend = backend,
            desiredVol = desiredVol,
            maxVol = maxVol,
            isExternalOrHeadset = route.isExternalOrHeadset
        )

        if (appliedVol != currentVol) {
            val snapshot = PersistedVolumeSnapshot(
                originalVolume = currentVol,
                appliedVolume = appliedVol,
                routeKey = route.routeKey
            )
            activeSnapshot = snapshot
            backend.savePersistedSnapshot(snapshot)
        }

        leaseId
    }

    fun release(backend: MediaVolumeBackend, leaseId: Long) {
        if (leaseId == SystemMediaVolumeGuard.NO_LEASE) return
        synchronized(lock) {
            if (!activeLeases.remove(leaseId)) return
            if (activeLeases.isNotEmpty()) return

            val snapshot = activeSnapshot ?: backend.loadPersistedSnapshot()
            activeSnapshot = null
            if (snapshot == null) {
                backend.clearPersistedSnapshot()
                return
            }

            val currentRoute = backend.getActiveRouteInfo()
            if (currentRoute.routeKey == snapshot.routeKey) {
                val maxVol = backend.getMaxVolume()
                if (!backend.isVolumeFixed && maxVol > 0) {
                    val currentVol = backend.getCurrentVolume()
                    // Se durante la sessione l'utente ha azzerato manualmente il volume coi tasti fisici,
                    // rispettiamo il muto esplicito senza rialzarlo allo stop.
                    val restoreTarget = if (currentVol == 0 && snapshot.originalVolume > 0) {
                        0
                    } else {
                        snapshot.originalVolume.coerceIn(0, maxVol)
                    }
                    if (currentVol != restoreTarget) {
                        backend.setVolume(restoreTarget)
                    }
                }
                backend.clearPersistedSnapshot()
            }
            // Se la route è cambiata durante la sessione (es. cuffie collegate/scollegate),
            // non sovrascriviamo il volume della nuova route con quello della route precedente;
            // lo snapshot resta su disco per un eventuale restoreIfIdle sulla route originaria.
        }
    }

    fun restoreIfIdle(backend: MediaVolumeBackend) = synchronized(lock) {
        if (activeLeases.isNotEmpty()) return@synchronized
        val snapshot = backend.loadPersistedSnapshot() ?: return@synchronized
        try {
            if (!backend.isVolumeFixed) {
                val maxVol = backend.getMaxVolume()
                val currentRoute = backend.getActiveRouteInfo()
                val currentVol = backend.getCurrentVolume()
                if (maxVol > 0 &&
                    currentRoute.routeKey == snapshot.routeKey &&
                    currentVol == snapshot.appliedVolume
                ) {
                    val restoreTarget = snapshot.originalVolume.coerceIn(0, maxVol)
                    if (currentVol != restoreTarget) {
                        backend.setVolume(restoreTarget)
                    }
                }
            }
        } finally {
            activeSnapshot = null
            backend.clearPersistedSnapshot()
        }
    }

    private fun applyVolumeWithSafeHeadsetFallback(
        backend: MediaVolumeBackend,
        desiredVol: Int,
        maxVol: Int,
        isExternalOrHeadset: Boolean
    ): Int {
        if (!backend.setVolume(desiredVol)) {
            return backend.getCurrentVolume()
        }
        val firstActual = backend.getCurrentVolume()
        if (firstActual == desiredVol || !isExternalOrHeadset) {
            return firstActual
        }

        // Su dispositivi con limite udito UE (Safe Media Volume) attivo in cuffia,
        // AudioService rifiuta silenziosamente indici sopra la soglia di sicurezza lasciando il volume invariato:
        // scendiamo a passi proporzionali finché il sistema accetta il livello massimo sicuro consentito.
        val step = (maxVol / 15).coerceAtLeast(1)
        var candidate = desiredVol - step
        while (candidate >= 1) {
            if (!backend.setVolume(candidate)) {
                return backend.getCurrentVolume()
            }
            val actual = backend.getCurrentVolume()
            if (actual == candidate) {
                return actual
            }
            candidate -= step
        }
        backend.setVolume(1)
        return backend.getCurrentVolume()
    }

    companion object {
        internal const val SPEAKER_CARRIER_FRACTION = 0.85f
        internal const val HEADSET_CARRIER_FRACTION = 0.55f
    }
}

/**
 * Gestore singleton "Save -> Set -> Restore" dello stream multimediale (STREAM_MUSIC) per Still:
 * garantisce che il volume percentuale scelto per campane e sottofondo funzioni anche quando il
 * volume multimediale del telefono è basso o a zero, proteggendo l'udito in cuffia e ripristinando
 * il volume originale del dispositivo al termine dell'anteprima o della meditazione.
 */
internal object SystemMediaVolumeGuard {
    const val NO_LEASE = 0L

    private const val VOLUME_STATE_PREFS_NAME = "still_volume_guard_state"
    private const val KEY_ORIGINAL_VOLUME = "prev_music_volume"
    private const val KEY_APPLIED_VOLUME = "applied_music_volume"
    private const val KEY_ROUTE_KEY = "music_route_key"

    private const val ROUTE_SPEAKER = "speaker"
    private const val ROUTE_WIRED = "wired"
    private const val ROUTE_BLUETOOTH = "bt"

    private val controller = SystemMediaVolumeController()

    fun acquire(context: Context): Long {
        val backend = createAndroidBackend(context) ?: return NO_LEASE
        return controller.acquire(backend)
    }

    fun release(context: Context, leaseId: Long) {
        if (leaseId == NO_LEASE) return
        val backend = createAndroidBackend(context) ?: return
        controller.release(backend, leaseId)
    }

    fun restoreIfIdle(context: Context) {
        val backend = createAndroidBackend(context) ?: return
        controller.restoreIfIdle(backend)
    }

    private fun createAndroidBackend(context: Context): MediaVolumeBackend? {
        val appContext = context.applicationContext ?: context
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return null
        return AndroidMediaVolumeBackend(appContext, audioManager)
    }

    private class AndroidMediaVolumeBackend(
        private val appContext: Context,
        private val audioManager: AudioManager
    ) : MediaVolumeBackend {

        override val isVolumeFixed: Boolean
            get() = try {
                audioManager.isVolumeFixed
            } catch (_: Exception) {
                false
            }

        override fun getMaxVolume(): Int = try {
            audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        } catch (_: Exception) {
            0
        }

        override fun getCurrentVolume(): Int = try {
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        } catch (_: Exception) {
            0
        }

        override fun setVolume(index: Int): Boolean = try {
            // flags = 0: nessuna UI di sistema mostrata sullo schermo e nessun suono di feedback
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
            true
        } catch (_: SecurityException) {
            // Può verificarsi se il dispositivo è in DND "Silenzio totale" senza permesso policy
            false
        } catch (_: Exception) {
            false
        }

        override fun getActiveRouteInfo(): MediaOutputRoute {
            val devices = try {
                audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            } catch (_: Exception) {
                emptyArray()
            }
            var hasBluetoothMedia = false
            var hasWiredOrUsb = false
            for (device in devices) {
                when {
                    isBluetoothMediaOutputType(device.type) -> hasBluetoothMedia = true
                    isWiredOrUsbOutputType(device.type) -> hasWiredOrUsb = true
                }
            }
            return when {
                hasBluetoothMedia -> MediaOutputRoute(routeKey = ROUTE_BLUETOOTH, isExternalOrHeadset = true)
                hasWiredOrUsb -> MediaOutputRoute(routeKey = ROUTE_WIRED, isExternalOrHeadset = true)
                else -> MediaOutputRoute(routeKey = ROUTE_SPEAKER, isExternalOrHeadset = false)
            }
        }

        override fun loadPersistedSnapshot(): PersistedVolumeSnapshot? {
            val prefs = appContext.getSharedPreferences(VOLUME_STATE_PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.contains(KEY_ORIGINAL_VOLUME)) return null
            val original = prefs.getInt(KEY_ORIGINAL_VOLUME, -1)
            val applied = prefs.getInt(KEY_APPLIED_VOLUME, -1)
            val route = prefs.getString(KEY_ROUTE_KEY, null)
            if (original < 0 || applied < 0 || route.isNullOrBlank()) return null
            return PersistedVolumeSnapshot(
                originalVolume = original,
                appliedVolume = applied,
                routeKey = route
            )
        }

        override fun savePersistedSnapshot(snapshot: PersistedVolumeSnapshot) {
            val prefs = appContext.getSharedPreferences(VOLUME_STATE_PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putInt(KEY_ORIGINAL_VOLUME, snapshot.originalVolume)
                .putInt(KEY_APPLIED_VOLUME, snapshot.appliedVolume)
                .putString(KEY_ROUTE_KEY, snapshot.routeKey)
                .apply()
        }

        override fun clearPersistedSnapshot() {
            val prefs = appContext.getSharedPreferences(VOLUME_STATE_PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.contains(KEY_ORIGINAL_VOLUME)) {
                prefs.edit().clear().apply()
            }
        }
    }

    private fun isWiredOrUsbOutputType(type: Int): Boolean = when (type) {
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE -> true
        else -> false
    }

    /**
     * Rileva solo gli endpoint Bluetooth su cui Android instrada effettivamente USAGE_MEDIA (A2DP,
     * LE Audio, ASHA), escludendo TYPE_BLUETOOTH_SCO (es. smartwatch Wear OS o vivavoce HFP collegato
     * per le sole chiamate mentre STREAM_MUSIC esce dallo speaker del telefono).
     */
    private fun isBluetoothMediaOutputType(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            type == AudioDeviceInfo.TYPE_HEARING_AID
        ) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        ) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            type == AudioDeviceInfo.TYPE_BLE_BROADCAST
        ) {
            return true
        }
        return false
    }
}
