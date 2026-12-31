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
    val activeClinicId: String? = null,
    val selectedPatient: Patient? = null,
    val patientReturnScreen: String = "patients",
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
    private val initialClinicId = ActiveCloudSession.current?.activeClinic?.id
    private val _daoFlow = MutableStateFlow(ClinicDatabase.get(application, initialClinicId).clinicDao())
    val daoFlow: StateFlow<ClinicDao> = _daoFlow.asStateFlow()
    val dao: ClinicDao get() = _daoFlow.value
    val syncManager = ClinicSyncManager(application, _daoFlow.value, viewModelScope)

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
            activeClinicId = initialClinicId,
            isDarkMode = appSettings.getBoolean("dark_mode", false),
            language = initialLanguage
        )
    )
    val uiState: StateFlow<ClinicUiState> = _uiState.asStateFlow()

    init {
        CurrentAppLanguage.current = initialLanguage
    }

    fun navigate(screen: String) {
        _uiState.update { it.copy(currentScreen = screen) }
    }

    fun openPatient(patient: Patient) {
        _uiState.update { state ->
            state.copy(
                selectedPatient = patient,
                patientReturnScreen = if (state.currentScreen == "patientDetail") state.patientReturnScreen else state.currentScreen,
                currentScreen = "patientDetail"
            )
        }
    }

    fun closePatient() {
        _uiState.update { state ->
            state.copy(currentScreen = state.patientReturnScreen, selectedPatient = null)
        }
    }

    fun updateSelectedPatient(patient: Patient?) {
        _uiState.update { it.copy(selectedPatient = patient) }
    }

    fun bumpSessionVersion() {
        val nextClinicId = ActiveCloudSession.current?.activeClinic?.id
        val prevKey = sanitizeClinicStorageKey(_uiState.value.activeClinicId)
        val nextKey = sanitizeClinicStorageKey(nextClinicId)
        val clinicChanged = prevKey != nextKey
        val nextDao = ClinicDatabase.get(getApplication(), nextClinicId).clinicDao()
        _daoFlow.value = nextDao
        syncManager.refreshClinicContext(nextClinicId, nextDao)
        _uiState.update { state ->
            state.copy(
                activeClinicId = nextClinicId,
                selectedPatient = if (clinicChanged) null else state.selectedPatient,
                currentScreen = if (clinicChanged && state.currentScreen in setOf("patientDetail", "odontogram")) "home" else state.currentScreen,
                backupStatus = if (clinicChanged) null else state.backupStatus,
                backupVersion = if (clinicChanged) state.backupVersion + 1 else state.backupVersion,
                sessionVersion = state.sessionVersion + 1
            )
        }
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

    fun exportBackup(destination: Uri, clinicName: String, clinicId: String? = _uiState.value.activeClinicId) {
        val activeDao = _daoFlow.value
        _uiState.update { it.copy(backupBusy = true, backupStatus = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    ClinicBackupManager.exportToUri(getApplication(), activeDao, destination, clinicName, clinicId)
                }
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
        val activeDao = _daoFlow.value
        _uiState.update { it.copy(backupRestorePreview = null, backupBusy = true) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { ClinicBackupManager.restoreFromPreview(activeDao, preview) }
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
