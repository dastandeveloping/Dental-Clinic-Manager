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
import kotlinx.coroutines.delay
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
 * Clinic-scoped offline queue with automatic bidirectional synchronization.
 * A clean device performs a download-only bootstrap; queued offline edits are
 * uploaded only after the server confirms a successful synchronization.
 */
internal class ClinicSyncManager(
    context: Context,
    private val dao: ClinicDao,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    private val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private fun pendingKey(clinicId: String) = "pending_sync_changes_$clinicId"

    private fun pendingFor(clinicId: String?): Int {
        if (clinicId.isNullOrBlank()) return 0
        return prefs.getInt(pendingKey(clinicId), 0)
    }

    private fun migrateLegacyPendingCount(clinicId: String?) {
        if (clinicId.isNullOrBlank()) return
        val legacy = prefs.getInt(KEY_PENDING_CHANGES, 0)
        if (legacy > 0 && pendingFor(clinicId) == 0) {
            prefs.edit().putInt(pendingKey(clinicId), legacy).remove(KEY_PENDING_CHANGES).apply()
        }
    }

    private val initialClinicId = ActiveCloudSession.current?.activeClinic?.id
    private val initialOnline = checkOnline()
    private val _state = MutableStateFlow(
        SyncUiState(
            isOnline = initialOnline,
            pendingChanges = pendingFor(initialClinicId),
            lastSyncAt = initialClinicId?.let { DentalClinicsCloudSync.getLastSyncStamp(appContext, it) }
        )
    )
    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    @Volatile private var lastAutoAttemptMs: Long = 0L
    @Volatile private var syncingClinicId: String? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _state.value = _state.value.copy(isOnline = true)
            val now = System.currentTimeMillis()
            if (now - lastAutoAttemptMs > AUTO_RETRY_INTERVAL_MS) {
                lastAutoAttemptMs = now
                // Always reconcile cloud changes after reconnect, even with no local edits.
                triggerSyncNow(isAutoRetry = true)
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
        migrateLegacyPendingCount(initialClinicId)
        runCatching { connectivity?.registerDefaultNetworkCallback(networkCallback) }
        val pending = pendingFor(initialClinicId)
        if (pending > 0 && !initialOnline) {
            _state.value = _state.value.copy(status = SyncStatus.PendingOffline(pending))
        }
    }

    private fun checkOnline(): Boolean {
        val cm = connectivity ?: return false
        return runCatching {
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(false)
    }

    fun refreshClinicContext(clinicId: String?) {
        migrateLegacyPendingCount(clinicId)
        val pending = pendingFor(clinicId)
        val online = checkOnline()
        val stamp = clinicId?.let { DentalClinicsCloudSync.getLastSyncStamp(appContext, it) }
        _state.value = SyncUiState(
            status = if (!online && pending > 0) SyncStatus.PendingOffline(pending) else SyncStatus.Idle,
            isOnline = online,
            pendingChanges = pending,
            lastSyncAt = stamp
        )
        if (clinicId != null && online) triggerSyncNow(isAutoRetry = true)
    }

    fun markLocalChange() {
        val clinicId = ActiveCloudSession.current?.activeClinic?.id
        if (clinicId.isNullOrBlank()) return
        val nextCount = (pendingFor(clinicId) + 1).coerceAtMost(9999)
        prefs.edit().putInt(pendingKey(clinicId), nextCount).apply()
        val online = checkOnline()
        _state.value = _state.value.copy(
            isOnline = online,
            pendingChanges = nextCount,
            status = if (!online) SyncStatus.PendingOffline(nextCount) else _state.value.status
        )
        if (online) triggerSyncNow(isAutoRetry = true)
    }

    fun triggerSyncNow(isAutoRetry: Boolean = false, onFinished: (() -> Unit)? = null) {
        val session = ActiveCloudSession.current
        val clinic = session?.activeClinic
        if (session == null || clinic == null) {
            if (!isAutoRetry) _state.value = _state.value.copy(status = SyncStatus.Error(lStr("Sign in online to sync clinic records.")))
            return
        }
        if (session.isReadOnly) {
            if (!isAutoRetry) _state.value = _state.value.copy(status = SyncStatus.Error(lStr("Read-only plan: renew subscription to sync new changes.")))
            return
        }
        if (!checkOnline()) {
            val pending = pendingFor(clinic.id)
            _state.value = _state.value.copy(
                isOnline = false,
                pendingChanges = pending,
                status = if (pending > 0) SyncStatus.PendingOffline(pending) else SyncStatus.Idle
            )
            return
        }
        if (syncingClinicId != null) return

        val clinicId = clinic.id
        val pendingAtStart = pendingFor(clinicId)
        syncingClinicId = clinicId
        _state.value = _state.value.copy(isOnline = true, pendingChanges = pendingAtStart, status = SyncStatus.Syncing)

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    var syncSession = session
                    if (syncSession.expiresAtSeconds <= System.currentTimeMillis() / 1000L + 120L) {
                        syncSession = refreshDentalClinicsCloudSession(appContext, syncSession)
                    }
                    try {
                        DentalClinicsCloudSync.syncAllForClinic(appContext, syncSession, clinicId, dao, pendingAtStart > 0)
                    } catch (firstFailure: Exception) {
                        val message = firstFailure.message.orEmpty()
                        val expired = message.contains("HTTP 401", true) || message.contains("JWT expired", true) || message.contains("invalid JWT", true)
                        if (!expired) throw firstFailure
                        syncSession = refreshDentalClinicsCloudSession(appContext, syncSession)
                        DentalClinicsCloudSync.syncAllForClinic(appContext, syncSession, clinicId, dao, pendingAtStart > 0)
                    }
                }
            }

            result.onSuccess { r ->
                // Do not erase edits made while this sync was running.
                val remaining = (pendingFor(clinicId) - pendingAtStart).coerceAtLeast(0)
                prefs.edit().putInt(pendingKey(clinicId), remaining).apply()
                val stamp = DentalClinicsCloudSync.getLastSyncStamp(appContext, clinicId).orEmpty()
                val summary = "${lStr("Synced")} · ${lStr("Patients")} ↑${r.patientsSent} ↓${r.patientsAdded} (${r.patientsUpdated}) · ${lStr("Visits")} ↑${r.appointmentsSent} ↓${r.appointmentsAdded} · ${lStr("Invoices")} ↑${r.invoicesSent} ↓${r.invoicesAdded}"
                _state.value = _state.value.copy(
                    pendingChanges = remaining,
                    lastSyncAt = stamp,
                    status = if (remaining > 0) SyncStatus.PendingOffline(remaining) else SyncStatus.Synced(summary, stamp)
                )
                onFinished?.invoke()
            }.onFailure { err ->
                val remaining = pendingFor(clinicId)
                _state.value = _state.value.copy(
                    pendingChanges = remaining,
                    status = SyncStatus.Error(err.localizedMessage ?: lStr("Cloud sync failed. Changes remain saved locally; retrying automatically."))
                )
            }

            syncingClinicId = null
            val latestClinicId = ActiveCloudSession.current?.activeClinic?.id
            if (latestClinicId != null && latestClinicId != clinicId && checkOnline()) {
                triggerSyncNow(isAutoRetry = true)
            } else if (result.isSuccess && pendingFor(clinicId) > 0 && checkOnline()) {
                triggerSyncNow(isAutoRetry = true)
            } else if (result.isFailure && checkOnline()) {
                // Retry transient server failures without requiring a network transition or user action.
                scope.launch {
                    delay(AUTO_RETRY_INTERVAL_MS)
                    if (ActiveCloudSession.current?.activeClinic?.id == clinicId && checkOnline()) {
                        triggerSyncNow(isAutoRetry = true)
                    }
                }
            }
        }
    }

    fun release() {
        runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
    }

    companion object {
        private const val KEY_PENDING_CHANGES = "pending_sync_changes_count"
        private const val AUTO_RETRY_INTERVAL_MS = 15_000L
    }
}
