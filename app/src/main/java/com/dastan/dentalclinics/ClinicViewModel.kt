package com.dastan.dentalclinics

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ClinicUiState(
    val currentScreen: String = "home",
    val selectedPatient: Patient? = null,
    val sessionVersion: Int = 0,
    val showSwitchClinicDialog: Boolean = false,
    val isDarkMode: Boolean = false,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val backupBusy: Boolean = false,
    val backupStatus: String? = null,
    val backupIsError: Boolean = false,
    val backupRestorePreview: ClinicBackupPreview? = null,
    val backupVersion: Int = 0
)

/**
 * Lifecycle-aware ViewModel holding navigation, theme/language, selected patient,
 * backup/restore state, and the online/offline auto-sync queue so state survives
 * screen rotation and configuration changes.
 */
internal class ClinicViewModel(application: Application) : AndroidViewModel(application) {
    private val appSettings = application.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    private val clinicPrefs = application.getSharedPreferences("clinic_accounts", Context.MODE_PRIVATE)
    val dao: ClinicDao = ClinicDatabase.get(application).clinicDao()
    val syncManager = ClinicSyncManager(application, dao, viewModelScope)

    val syncState: StateFlow<SyncUiState> = syncManager.state

    private val initialScreen = if (
        clinicPrefs.getBoolean("clinic_setup_complete", false) ||
        ActiveCloudSession.current?.activeClinic != null
    ) {
        "home"
    } else {
        "clinicSetup"
    }

    private val initialLanguage = runCatching {
        AppLanguage.valueOf(
            appSettings.getString("app_language", AppLanguage.ENGLISH.name) ?: AppLanguage.ENGLISH.name
        )
    }.getOrDefault(AppLanguage.ENGLISH)

    private val _uiState = MutableStateFlow(
        ClinicUiState(
            currentScreen = initialScreen,
            isDarkMode = appSettings.getBoolean("dark_mode", false),
            language = initialLanguage
        )
    )
    val uiState: StateFlow<ClinicUiState> = _uiState.asStateFlow()

    init {
        CurrentAppLanguage.current = initialLanguage
        // The first screen after login must reconcile the active clinic with the cloud.
        syncManager.refreshClinicContext(ActiveCloudSession.current?.activeClinic?.id)
    }

    fun navigate(screen: String) {
        _uiState.update { it.copy(currentScreen = screen) }
    }

    fun openPatient(patient: Patient) {
        _uiState.update { it.copy(selectedPatient = patient, currentScreen = "patientDetail") }
    }

    fun updateSelectedPatient(patient: Patient?) {
        _uiState.update { it.copy(selectedPatient = patient) }
    }

    fun bumpSessionVersion() {
        syncManager.refreshClinicContext(ActiveCloudSession.current?.activeClinic?.id)
        _uiState.update { it.copy(sessionVersion = it.sessionVersion + 1) }
    }

    fun setShowSwitchClinicDialog(show: Boolean) {
        _uiState.update { it.copy(showSwitchClinicDialog = show) }
    }

    fun setDarkMode(enabled: Boolean) {
        appSettings.edit().putBoolean("dark_mode", enabled).apply()
        _uiState.update { it.copy(isDarkMode = enabled) }
    }

    fun setLanguage(language: AppLanguage) {
        CurrentAppLanguage.save(getApplication(), language)
        _uiState.update { it.copy(language = language) }
    }

    fun markLocalDataChanged() {
        syncManager.markLocalChange()
    }

    fun syncNow() {
        syncManager.triggerSyncNow(isAutoRetry = false) {
            _uiState.update { it.copy(backupVersion = it.backupVersion + 1) }
        }
    }

    fun exportBackup(destination: Uri, clinicName: String) {
        _uiState.update { it.copy(backupBusy = true, backupStatus = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { ClinicBackupManager.exportToUri(getApplication(), dao, destination, clinicName) }
            }
            res.onSuccess { preview ->
                _uiState.update {
                    it.copy(
                        backupBusy = false,
                        backupIsError = false,
                        backupStatus = "${lStr("Backup saved")} (${preview.patientsCount} ${lStr("Patients")}, ${preview.appointmentsCount} ${lStr("Visits")}, ${preview.invoicesCount} ${lStr("Invoices")}).",
                        backupVersion = it.backupVersion + 1
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        backupBusy = false,
                        backupIsError = true,
                        backupStatus = err.localizedMessage ?: lStr("Backup export failed.")
                    )
                }
            }
        }
    }

    fun loadBackupPreview(source: Uri) {
        _uiState.update { it.copy(backupBusy = true, backupStatus = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { ClinicBackupManager.readPreview(getApplication(), source) }
            }
            res.onSuccess { preview ->
                _uiState.update { it.copy(backupBusy = false, backupRestorePreview = preview) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        backupBusy = false,
                        backupIsError = true,
                        backupStatus = err.localizedMessage ?: lStr("Invalid backup file.")
                    )
                }
            }
        }
    }

    fun confirmRestoreBackup(preview: ClinicBackupPreview) {
        _uiState.update { it.copy(backupRestorePreview = null, backupBusy = true) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { ClinicBackupManager.restoreFromPreview(dao, preview) }
            }
            res.onSuccess { s ->
                syncManager.markLocalChange()
                _uiState.update {
                    it.copy(
                        backupBusy = false,
                        backupIsError = false,
                        backupStatus = "${lStr("Restored")}: +${s.patientsAdded} ${lStr("Patients")}, +${s.appointmentsAdded} ${lStr("Visits")}, +${s.invoicesAdded} ${lStr("Invoices")}, +${s.paymentsAdded} ${lStr("Payments")}, +${s.odontogramAdded} ${lStr("Odontogram entries")}.",
                        backupVersion = it.backupVersion + 1
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        backupBusy = false,
                        backupIsError = true,
                        backupStatus = err.localizedMessage ?: lStr("Restore failed.")
                    )
                }
            }
        }
    }

    fun dismissRestorePreview() {
        _uiState.update { it.copy(backupRestorePreview = null) }
    }

    override fun onCleared() {
        syncManager.release()
        super.onCleared()
    }
}
