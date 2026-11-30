package com.hos.rushdpatients.ui.settings

import com.hos.rushdpatients.ui.components.UiStrings

import com.hos.rushdpatients.R

import com.hos.rushdpatients.config.AppConstants
import com.hos.rushdpatients.data.repository.SettingsRepository
import com.hos.rushdpatients.data.repository.DisplayPreferencesStore
import com.hos.rushdpatients.domain.patient.PatientCardStyle
import com.hos.rushdpatients.pdf.PdfColorPreset
import com.hos.rushdpatients.pdf.PdfRowShading
import com.hos.rushdpatients.pdf.PdfPaperSize
import com.hos.rushdpatients.pdf.PdfStyle
import com.hos.rushdpatients.ui.theme.AppFontScale
import com.hos.rushdpatients.ui.theme.AppAppearance
import com.hos.rushdpatients.ui.theme.AppThemePreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Shares the screen state and ViewModel scope; does not create a second lifecycle. */
internal class SettingsPreferences(
    private val uiText: UiStrings,
    private val _state: MutableStateFlow<SettingsUiState>,
    private val viewModelScope: kotlinx.coroutines.CoroutineScope,
    private val settingsRepository: SettingsRepository,
    private val displayPreferences: DisplayPreferencesStore
) {

    private val uiPreferencesWrites = Mutex()

    fun setReportAsPdf(value: Boolean) {
        viewModelScope.launch {
            settingsRepository.setReportAsPdf(value)
            _state.update { it.copy(reportAsPdf = value) }
        }
    }

    fun setPdfStyle(value: PdfStyle) {
        viewModelScope.launch {
            settingsRepository.put(AppConstants.SETTING_PDF_STYLE, value.name)
            _state.update { it.copy(pdfStyle = value) }
        }
    }

    fun setPdfPatientCardStyle(value: PatientCardStyle) {
        viewModelScope.launch {
            settingsRepository.put(AppConstants.SETTING_PDF_PATIENT_CARD_STYLE, value.name)
            _state.update { it.copy(pdfPatientCardStyle = value) }
        }
    }

    fun setPdfPaperSize(value: PdfPaperSize) {
        viewModelScope.launch {
            settingsRepository.put(AppConstants.SETTING_PDF_PAPER_SIZE, value.name)
            _state.update { it.copy(pdfPaperSize = value) }
        }
    }

    fun setPdfColorPreset(value: PdfColorPreset) {
        viewModelScope.launch {
            settingsRepository.put(AppConstants.SETTING_PDF_COLOR_PRESET, value.name)
            _state.update { it.copy(pdfColorPreset = value) }
        }
    }





    fun setPdfRowShading(value: PdfRowShading) {
        viewModelScope.launch {
            settingsRepository.put(AppConstants.SETTING_PDF_ROW_SHADING, value.name)
            _state.update { it.copy(pdfRowShading = value) }
        }
    }



    fun setUiPreferences(requested: com.hos.rushdpatients.ui.theme.UiPreferences) {
        viewModelScope.launch {
            try {
                uiPreferencesWrites.withLock {
                    displayPreferences.update { it.copy(uiPreferences = requested) }
                    _state.update { it.copy(uiPreferences = requested) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _state.update { it.copy(snackbar = uiText(R.string.ui_interface_save_failed)) }
            }
        }
    }

    private fun saveAppearanceSetting(
        change: (com.hos.rushdpatients.ui.theme.ThemePreferences) -> com.hos.rushdpatients.ui.theme.ThemePreferences,
        onSaved: (SettingsUiState) -> SettingsUiState
    ) {
        viewModelScope.launch {
            try {
                uiPreferencesWrites.withLock {
                    displayPreferences.update(change)
                    _state.update(onSaved)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(snackbar = uiText(R.string.ui_interface_save_failed)) }
            }
        }
    }

    fun setAppearance(value: AppAppearance) =
        saveAppearanceSetting({ it.copy(appearance = value) }) { it.copy(appearance = value) }

    fun setAppTheme(value: AppThemePreset) =
        saveAppearanceSetting({ it.copy(preset = value) }) { it.copy(appTheme = value) }

    fun setFontScale(value: AppFontScale) =
        saveAppearanceSetting({ it.copy(fontScale = value) }) { it.copy(fontScale = value) }

    fun setPatientDetailsExpanded(expanded: Boolean) {
        viewModelScope.launch {
            try {
                uiPreferencesWrites.withLock {
                    settingsRepository.putBoolean(AppConstants.SETTING_PATIENT_DETAILS_EXPANDED, expanded)
                    _state.update { it.copy(patientDetailsExpanded = expanded) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(snackbar = uiText(R.string.ui_interface_save_failed)) }
            }
        }
    }

    fun setReportWardName(value: String) {
        viewModelScope.launch {
            settingsRepository.put(AppConstants.SETTING_REPORT_WARD_NAME, value.trim())
            _state.update { it.copy(reportWardName = value.trim(), snackbar = uiText(R.string.ui_settings_preferences_001)) }
        }
    }



    fun setBiometric(value: Boolean) {
        viewModelScope.launch {
            settingsRepository.putBoolean(AppConstants.SETTING_BIOMETRIC_ENABLED, value)
            _state.update { it.copy(biometricEnabled = value) }
        }
    }

    fun setAutoLockMinutes(value: Int) {
        viewModelScope.launch {
            settingsRepository.setAutoLockMinutes(value)
            _state.update { it.copy(autoLockMinutes = value) }
        }
    }
}
