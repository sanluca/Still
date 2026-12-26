package com.sanluca.still

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log

private const val DND_LOG_TAG = "DoNotDisturb"
private const val DND_STATE_PREFS_NAME = "still_dnd_state"
private const val KEY_PREV_INTERRUPTION_FILTER = "prev_interruption_filter"

internal enum class DndUiStatus {
    ACTIVE,
    PERMISSION_REQUIRED,
    INACTIVE
}

internal data class DndUiState(
    val status: DndUiStatus,
    val isSwitchChecked: Boolean,
    val showAuthorizeAction: Boolean,
    val showDisableRequestAction: Boolean
)

internal fun resolveDndUiState(autoDndEnabled: Boolean, dndGranted: Boolean): DndUiState {
    return when {
        autoDndEnabled && dndGranted -> DndUiState(
            status = DndUiStatus.ACTIVE,
            isSwitchChecked = true,
            showAuthorizeAction = false,
            showDisableRequestAction = false
        )
        autoDndEnabled && !dndGranted -> DndUiState(
            status = DndUiStatus.PERMISSION_REQUIRED,
            isSwitchChecked = false,
            showAuthorizeAction = true,
            showDisableRequestAction = true
        )
        else -> DndUiState(
            status = DndUiStatus.INACTIVE,
            isSwitchChecked = false,
            showAuthorizeAction = false,
            showDisableRequestAction = false
        )
    }
}

internal fun resolveRestoreInterruptionFilter(
    savedFilter: Int,
    sdkInt: Int = Build.VERSION.SDK_INT
): Int {
    // Su Android 15+ (API 35+) setInterruptionFilter controlla solo la AutomaticZenRule
    // implicita dell'app: passare INTERRUPTION_FILTER_ALL disattiva sempre la regola di Still
    // senza alterare eventuali modalità DND già attivate dall'utente.
    return if (sdkInt >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        NotificationManager.INTERRUPTION_FILTER_ALL
    } else {
        savedFilter.takeIf { it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }
            ?: NotificationManager.INTERRUPTION_FILTER_ALL
    }
}

internal fun isDndPermissionGranted(context: Context): Boolean {
    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    return notificationManager.isNotificationPolicyAccessGranted
}

internal fun enableDoNotDisturb(context: Context) {
    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (!notificationManager.isNotificationPolicyAccessGranted) {
        if (BuildConfig.DEBUG) {
            Log.d(DND_LOG_TAG, "Skipping enableDoNotDisturb: policy access not granted")
        }
        return
    }
    try {
        val prefs = context.getSharedPreferences(DND_STATE_PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_PREV_INTERRUPTION_FILTER)) {
            prefs.edit().putInt(KEY_PREV_INTERRUPTION_FILTER, notificationManager.currentInterruptionFilter).apply()
        }
        notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        if (BuildConfig.DEBUG) {
            Log.d(DND_LOG_TAG, "Enabled DND (INTERRUPTION_FILTER_PRIORITY)")
        }
    } catch (e: Exception) {
        if (BuildConfig.DEBUG) {
            Log.d(DND_LOG_TAG, "Failed to enable DND", e)
        }
    }
}

internal fun disableDoNotDisturb(context: Context) {
    val prefs = context.getSharedPreferences(DND_STATE_PREFS_NAME, Context.MODE_PRIVATE)
    // Ripristina solo se l'abbiamo attivato noi: la seconda chiamata (onDestroy) non deve toccare nulla
    if (!prefs.contains(KEY_PREV_INTERRUPTION_FILTER)) return

    val savedFilter = prefs.getInt(KEY_PREV_INTERRUPTION_FILTER, NotificationManager.INTERRUPTION_FILTER_ALL)
    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    try {
        if (notificationManager.isNotificationPolicyAccessGranted) {
            val restoreFilter = resolveRestoreInterruptionFilter(savedFilter)
            notificationManager.setInterruptionFilter(restoreFilter)
            if (BuildConfig.DEBUG) {
                Log.d(DND_LOG_TAG, "Disabled DND (restored filter=$restoreFilter, saved=$savedFilter)")
            }
        } else if (BuildConfig.DEBUG) {
            Log.d(DND_LOG_TAG, "Clearing orphan DND state: policy access revoked")
        }
    } catch (e: Exception) {
        if (BuildConfig.DEBUG) {
            Log.d(DND_LOG_TAG, "Failed to restore DND filter; clearing saved state", e)
        }
    } finally {
        prefs.edit().remove(KEY_PREV_INTERRUPTION_FILTER).apply()
    }
}

internal fun requestDndAccess(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
    } catch (e: Exception) {
        if (BuildConfig.DEBUG) {
            Log.d(DND_LOG_TAG, "Failed to open DND policy settings", e)
        }
    }
}
