package com.sanluca.still

import android.app.NotificationManager
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoNotDisturbLogicTest {

    @Test
    fun resolveDndUiState_enabledAndGranted_isActiveWithCheckedSwitch() {
        val state = resolveDndUiState(autoDndEnabled = true, dndGranted = true)

        assertEquals(DndUiStatus.ACTIVE, state.status)
        assertTrue(state.isSwitchChecked)
        assertFalse(state.showAuthorizeAction)
        assertFalse(state.showDisableRequestAction)
    }

    @Test
    fun resolveDndUiState_enabledWithoutPermission_isPermissionRequiredWithUncheckedSwitch() {
        val state = resolveDndUiState(autoDndEnabled = true, dndGranted = false)

        assertEquals(DndUiStatus.PERMISSION_REQUIRED, state.status)
        assertFalse(state.isSwitchChecked)
        assertTrue(state.showAuthorizeAction)
        assertTrue(state.showDisableRequestAction)
    }

    @Test
    fun resolveDndUiState_disabledWithPermission_isInactiveWithUncheckedSwitch() {
        val state = resolveDndUiState(autoDndEnabled = false, dndGranted = true)

        assertEquals(DndUiStatus.INACTIVE, state.status)
        assertFalse(state.isSwitchChecked)
        assertFalse(state.showAuthorizeAction)
        assertFalse(state.showDisableRequestAction)
    }

    @Test
    fun resolveDndUiState_disabledWithoutPermission_isInactiveWithUncheckedSwitch() {
        val state = resolveDndUiState(autoDndEnabled = false, dndGranted = false)

        assertEquals(DndUiStatus.INACTIVE, state.status)
        assertFalse(state.isSwitchChecked)
        assertFalse(state.showAuthorizeAction)
        assertFalse(state.showDisableRequestAction)
    }

    @Test
    fun resolveRestoreInterruptionFilter_android14AndLower_preservesValidPreviousFilter() {
        val api34 = Build.VERSION_CODES.UPSIDE_DOWN_CAKE

        assertEquals(
            NotificationManager.INTERRUPTION_FILTER_ALL,
            resolveRestoreInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL, sdkInt = api34)
        )
        assertEquals(
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            resolveRestoreInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY, sdkInt = api34)
        )
        assertEquals(
            NotificationManager.INTERRUPTION_FILTER_NONE,
            resolveRestoreInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE, sdkInt = api34)
        )
        assertEquals(
            NotificationManager.INTERRUPTION_FILTER_ALARMS,
            resolveRestoreInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS, sdkInt = api34)
        )
    }

    @Test
    fun resolveRestoreInterruptionFilter_android14AndLower_unknownFallsBackToAll() {
        assertEquals(
            NotificationManager.INTERRUPTION_FILTER_ALL,
            resolveRestoreInterruptionFilter(
                savedFilter = NotificationManager.INTERRUPTION_FILTER_UNKNOWN,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            )
        )
    }

    @Test
    fun resolveRestoreInterruptionFilter_android15And16_alwaysReturnsAllToDeactivateImplicitRule() {
        val filters = listOf(
            NotificationManager.INTERRUPTION_FILTER_UNKNOWN,
            NotificationManager.INTERRUPTION_FILTER_ALL,
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            NotificationManager.INTERRUPTION_FILTER_NONE,
            NotificationManager.INTERRUPTION_FILTER_ALARMS
        )

        for (sdkInt in listOf(Build.VERSION_CODES.VANILLA_ICE_CREAM, 36)) {
            for (saved in filters) {
                assertEquals(
                    "Expected INTERRUPTION_FILTER_ALL on API $sdkInt for saved=$saved",
                    NotificationManager.INTERRUPTION_FILTER_ALL,
                    resolveRestoreInterruptionFilter(savedFilter = saved, sdkInt = sdkInt)
                )
            }
        }
    }
}
