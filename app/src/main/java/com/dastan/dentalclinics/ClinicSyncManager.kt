package com.dastan.dentalclinics

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed class SyncStatus {
    data object Idle : SyncStatus()
    data object Syncing : SyncStatus()
    data class PendingOffline(val pendingChanges: Int) : SyncStatus()
    data class Synced(val message: String, val timestamp: String) : SyncStatus()
    data class Error(val message: String) : SyncStatus()
}

internal data class SyncUiState(
    val status: SyncStatus = SyncStatus.Idle,
    val isOnline: Boolean = true,
    val pendingChanges: Int = 0,
    val lastSyncAt: String? = null
)

/**
 * Low-egress online/offline sync queue.
 * - Queues a lightweight dirty counter whenever local clinic records change.
 * - Watches ConnectivityManager and automatically retries sync when internet returns.
 * - Keeps clinic records synced to the cloud; media stays local/Drive.
 */
internal class ClinicSyncManager(
    context: Context,
    initialDao: ClinicDao,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    private val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    @Volatile
    private var dao: ClinicDao = initialDao

    @Volatile
    private var activeClinicKey: String = sanitizeClinicStorageKey(ActiveCloudSession.current?.activeClinic?.id)

    private fun pendingKey(clinicKey: String = activeClinicKey): String =
        "${KEY_PENDING_CHANGES}_$clinicKey"

    private val _state = MutableStateFlow(
        SyncUiState(
            isOnline = checkOnline(),
            pendingChanges = prefs.getInt(pendingKey(), 0),
            lastSyncAt = ActiveCloudSession.current?.activeClinic?.id?.let {
                DentalClinicsCloudSync.getLastSyncStamp(appContext, it)
            }
        )
    )
    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    @Volatile
    private var lastAutoAttemptMs: Long = 0L

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _state.value = _state.value.copy(isOnline = true)
            if (_state.value.pendingChanges > 0) {
                val now = System.currentTimeMillis()
                // Throttle automatic retries to keep network usage lightweight
                if (now - lastAutoAttemptMs > 15_000L) {
                    lastAutoAttemptMs = now
                    triggerSyncNow(isAutoRetry = true)
                }
            }
        }

        override fun onLost(network: Network) {
            val stillOnline = checkOnline()
            val pending = _state.value.pendingChanges
            _state.value = _state.value.copy(
                isOnline = stillOnline,
                status = if (!stillOnline && pending > 0) SyncStatus.PendingOffline(pending) else _state.value.status
            )
        }
    }

    init {
        runCatching {
            connectivity?.registerDefaultNetworkCallback(networkCallback)
        }
        val initialPending = _state.value.pendingChanges
        if (initialPending > 0 && !_state.value.isOnline) {
            _state.value = _state.value.copy(status = SyncStatus.PendingOffline(initialPending))
        }
    }

    private fun checkOnline(): Boolean {
        val cm = connectivity ?: return true
        return runCatching {
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(true)
    }

    fun refreshClinicContext(clinicId: String?, activeDao: ClinicDao? = null) {
        val nextKey = sanitizeClinicStorageKey(clinicId)
        activeClinicKey = nextKey
        if (activeDao != null) {
            dao = activeDao
        }
        val pending = prefs.getInt(pendingKey(nextKey), 0)
        val stamp = clinicId?.let { DentalClinicsCloudSync.getLastSyncStamp(appContext, it) }
        _state.value = _state.value.copy(
            pendingChanges = pending,
            lastSyncAt = stamp,
            status = if (pending > 0 && !_state.value.isOnline) {
                SyncStatus.PendingOffline(pending)
            } else {
                SyncStatus.Idle
            }
        )
    }

    fun markLocalChange() {
        val nextCount = (_state.value.pendingChanges + 1).coerceAtMost(9999)
        prefs.edit().putInt(pendingKey(), nextCount).apply()
        val online = checkOnline()
        _state.value = _state.value.copy(
            isOnline = online,
            pendingChanges = nextCount,
            status = if (!online) SyncStatus.PendingOffline(nextCount) else _state.value.status
        )
    }

    fun triggerSyncNow(isAutoRetry: Boolean = false, onFinished: (() -> Unit)? = null) {
        val session = ActiveCloudSession.current
        val clinic = session?.activeClinic
        if (session == null || clinic == null) {
            if (!isAutoRetry) {
                _state.value = _state.value.copy(status = SyncStatus.Error(lStr("Sign in online to sync clinic records.")))
            }
            return
        }
        if (session.isReadOnly) {
            if (!isAutoRetry) {
                _state.value = _state.value.copy(status = SyncStatus.Error(lStr("Read-only plan: renew subscription to sync new changes.")))
            }
            return
        }
        if (!checkOnline()) {
            _state.value = _state.value.copy(
                isOnline = false,
                status = SyncStatus.PendingOffline(_state.value.pendingChanges.coerceAtLeast(1))
            )
            return
        }
        if (_state.value.status is SyncStatus.Syncing) return

        _state.value = _state.value.copy(isOnline = true, status = SyncStatus.Syncing)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    DentalClinicsCloudSync.syncAllForClinic(
                        context = appContext,
                        session = session,
                        clinicId = clinic.id,
                        dao = dao
                    )
                }
            }
            result.onSuccess { r ->
                prefs.edit().putInt(pendingKey(sanitizeClinicStorageKey(clinic.id)), 0).apply()
                val stamp = DentalClinicsCloudSync.getLastSyncStamp(appContext, clinic.id).orEmpty()
                val summary = "${lStr("Synced")} · ${lStr("Patients")} ↑${r.patientsSent} ↓${r.patientsAdded} (${r.patientsUpdated}) · ${lStr("Visits")} ↑${r.appointmentsSent} ↓${r.appointmentsAdded} · ${lStr("Invoices")} ↑${r.invoicesSent} ↓${r.invoicesAdded}"
                _state.value = _state.value.copy(
                    pendingChanges = 0,
                    lastSyncAt = stamp,
                    status = SyncStatus.Synced(summary, stamp)
                )
                onFinished?.invoke()
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    status = SyncStatus.Error(err.localizedMessage ?: lStr("Cloud sync failed. Tap Sync All to retry."))
                )
            }
        }
    }

    fun release() {
        runCatching {
            connectivity?.unregisterNetworkCallback(networkCallback)
        }
    }

    companion object {
        private const val KEY_PENDING_CHANGES = "pending_sync_changes_count"
    }
}
