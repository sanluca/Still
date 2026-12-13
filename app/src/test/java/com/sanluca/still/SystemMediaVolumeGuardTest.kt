package com.sanluca.still

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SystemMediaVolumeGuardTest {

    private class FakeMediaVolumeBackend(
        private val maxVolume: Int = 25,
        override var isVolumeFixed: Boolean = false,
        var safeHeadsetLimit: Int? = null,
        var rejectAllSetCalls: Boolean = false
    ) : MediaVolumeBackend {

        private val routeVolumes = mutableMapOf(
            "speaker" to 0,
            "bt" to 0,
            "wired" to 0
        )
        var currentRoute = MediaOutputRoute(routeKey = "speaker", isExternalOrHeadset = false)
        var persisted: PersistedVolumeSnapshot? = null
        var setCallsCount = 0

        fun setRouteVolumeDirect(routeKey: String, vol: Int) {
            routeVolumes[routeKey] = vol
        }

        fun getRouteVolumeDirect(routeKey: String): Int = routeVolumes[routeKey] ?: 0

        override fun getMaxVolume(): Int = maxVolume

        override fun getCurrentVolume(): Int = routeVolumes[currentRoute.routeKey] ?: 0

        override fun setVolume(index: Int): Boolean {
            setCallsCount++
            if (rejectAllSetCalls) return false
            val safeCap = if (currentRoute.isExternalOrHeadset) safeHeadsetLimit else null
            if (safeCap != null && index > safeCap) {
                // Simula AOSP checkSafeMediaVolume: rifiuta silenziosamente senza cambiare il volume
                return true
            }
            routeVolumes[currentRoute.routeKey] = index.coerceIn(0, maxVolume)
            return true
        }

        override fun getActiveRouteInfo(): MediaOutputRoute = currentRoute

        override fun loadPersistedSnapshot(): PersistedVolumeSnapshot? = persisted

        override fun savePersistedSnapshot(snapshot: PersistedVolumeSnapshot) {
            persisted = snapshot
        }

        override fun clearPersistedSnapshot() {
            persisted = null
        }
    }

    @Test
    fun speakerMutedOrLow_raisesToCalibratedCarrierAndRestoresExactOriginal() {
        val backend = FakeMediaVolumeBackend(maxVolume = 25)
        backend.setRouteVolumeDirect("speaker", 0)
        val controller = SystemMediaVolumeController()

        val lease = controller.acquire(backend)
        // round(25 * 0.85) = 21
        assertEquals(21, backend.getCurrentVolume())

        controller.release(backend, lease)
        assertEquals(0, backend.getCurrentVolume())
        assertNull(backend.persisted)
    }

    @Test
    fun speakerAlreadyAboveCarrier_doesNotLowerUserVolume() {
        val backend = FakeMediaVolumeBackend(maxVolume = 25)
        backend.setRouteVolumeDirect("speaker", 24)
        val controller = SystemMediaVolumeController()

        val lease = controller.acquire(backend)
        assertEquals(24, backend.getCurrentVolume())
        assertEquals(0, backend.setCallsCount)

        controller.release(backend, lease)
        assertEquals(24, backend.getCurrentVolume())
        assertEquals(0, backend.setCallsCount)
    }

    @Test
    fun bluetoothHeadsetWithEuSafeVolumeLimit_stepsDownToSafeIndexAndRestoresZero() {
        val backend = FakeMediaVolumeBackend(maxVolume = 15, safeHeadsetLimit = 7)
        backend.currentRoute = MediaOutputRoute(routeKey = "bt", isExternalOrHeadset = true)
        backend.setRouteVolumeDirect("bt", 0)
        val controller = SystemMediaVolumeController()

        // round(15 * 0.55) = 8, ma il limite UE simulato rifiuta 8 e accetta 7
        val lease = controller.acquire(backend)
        assertEquals(7, backend.getCurrentVolume())

        controller.release(backend, lease)
        assertEquals(0, backend.getCurrentVolume())
        assertNull(backend.persisted)
    }

    @Test
    fun overlappingPreviewAndSessionLeases_neverDropsVolumeUntilAllReleased() {
        val backend = FakeMediaVolumeBackend(maxVolume = 15)
        backend.setRouteVolumeDirect("speaker", 2)
        val controller = SystemMediaVolumeController()

        val previewLease = controller.acquire(backend)
        assertEquals(13, backend.getCurrentVolume())

        val sessionLease = controller.acquire(backend)
        // Rilascio anteprima mentre la sessione è attiva: il volume NON deve tornare a 2
        controller.release(backend, previewLease)
        assertEquals(13, backend.getCurrentVolume())

        // Fine sessione: ora torna a 2
        controller.release(backend, sessionLease)
        assertEquals(2, backend.getCurrentVolume())
    }

    @Test
    fun userManuallyMutesWithHardwareButtonsDuringSession_keepsMuteOnStop() {
        val backend = FakeMediaVolumeBackend(maxVolume = 15)
        backend.setRouteVolumeDirect("speaker", 4)
        val controller = SystemMediaVolumeController()

        val lease = controller.acquire(backend)
        assertEquals(13, backend.getCurrentVolume())

        // L'utente azzera il volume coi tasti fisici durante la sessione
        backend.setRouteVolumeDirect("speaker", 0)

        controller.release(backend, lease)
        assertEquals(0, backend.getCurrentVolume())
    }

    @Test
    fun routeSwitchMidSession_doesNotCorruptNewRouteAndRestoresOriginalLater() {
        val backend = FakeMediaVolumeBackend(maxVolume = 15)
        backend.setRouteVolumeDirect("speaker", 0)
        backend.setRouteVolumeDirect("bt", 6)
        val controller = SystemMediaVolumeController()

        // Avvio su speaker (0 -> 13)
        val lease = controller.acquire(backend)
        assertEquals(13, backend.getRouteVolumeDirect("speaker"))

        // Connessione cuffie Bluetooth a metà sessione e stop mentre si è in cuffia
        backend.currentRoute = MediaOutputRoute(routeKey = "bt", isExternalOrHeadset = true)
        controller.release(backend, lease)
        // Il volume delle cuffie BT (6) NON viene sovrascritto con lo 0 dello speaker
        assertEquals(6, backend.getRouteVolumeDirect("bt"))

        // Quando le cuffie vengono scollegate e l'app verifica restoreIfIdle su speaker, ripristina 0
        backend.currentRoute = MediaOutputRoute(routeKey = "speaker", isExternalOrHeadset = false)
        controller.restoreIfIdle(backend)
        assertEquals(0, backend.getRouteVolumeDirect("speaker"))
        assertNull(backend.persisted)
    }

    @Test
    fun crashRecoveryRestoreIfIdle_respectsManualUserChangeAfterProcessDeath() {
        val backend = FakeMediaVolumeBackend(maxVolume = 15)
        backend.setRouteVolumeDirect("speaker", 0)
        val crashedController = SystemMediaVolumeController()

        crashedController.acquire(backend)
        assertEquals(13, backend.getCurrentVolume())

        // Dopo il kill del processo, l'utente cambia manualmente il volume a 9 in un'altra app
        backend.setRouteVolumeDirect("speaker", 9)

        val newProcessController = SystemMediaVolumeController()
        newProcessController.restoreIfIdle(backend)
        assertEquals(9, backend.getCurrentVolume())
        assertNull(backend.persisted)
    }
}
