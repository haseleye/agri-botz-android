package com.example.agribotz.app.viewmodels.home

import android.util.Log
import android.widget.CompoundButton
import androidx.annotation.StringRes
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.map
import androidx.lifecycle.viewModelScope
import com.example.agribotz.R
import com.example.agribotz.app.domain.ApiResult
import com.example.agribotz.app.domain.ApiStatus
import com.example.agribotz.app.domain.Crop
import com.example.agribotz.app.domain.Gadget
import com.example.agribotz.app.domain.SetLocationNav
import com.example.agribotz.app.domain.Variable
import com.example.agribotz.app.domain.VariableValue
import com.example.agribotz.app.network.GadgetVariableEventsClient
import com.example.agribotz.app.network.VariableUpdateEvent
import com.example.agribotz.app.repository.Repository
import com.example.agribotz.app.ui.home.GadgetCardUi
import com.example.agribotz.app.ui.home.ScheduleUi
import com.example.agribotz.app.ui.home.mapScheduleToUi
import com.example.agribotz.app.util.PreferencesManager
import com.example.agribotz.app.util.asSensorScheduleSlot
import com.example.agribotz.app.util.asValveKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class GadgetManagerViewModel(
    private val repository: Repository,
    private val prefManager: PreferencesManager,
    private val gadgetId: String
) : ViewModel() {

    private companion object {
        const val TIME_TICK_INTERVAL_MS = 30_000L
    }

    /* ===============================
     * COMMON STATE
     * =============================== */

    private val _apiStatus = MutableLiveData<ApiStatus>()
    val apiStatus: LiveData<ApiStatus> = _apiStatus

    private val _errorServerMessageRes = MutableLiveData<Int?>()
    val errorServerMessageRes: LiveData<Int?> = _errorServerMessageRes

    private val _errorServerMessage = MutableLiveData<String?>()
    val errorServerMessage: LiveData<String?> = _errorServerMessage

    private val _eventTransError = MutableLiveData<Int?>()
    val eventTransError: LiveData<Int?> = _eventTransError

    /* ===============================
     * GADGET HEADER
     * =============================== */

    private val _gadgetHeader = MutableLiveData<GadgetCardUi>()
    val gadgetHeader: LiveData<GadgetCardUi> = _gadgetHeader

    val isOnline: LiveData<Boolean> = _gadgetHeader.map { it?.isOnline == true }

    // When the AI is enabled, the valve, manual mode and all schedules can only be viewed
    val isAiEnabled: LiveData<Boolean> = _gadgetHeader.map { it?.isAiEnabled == true }

    private val _timeTick = MutableLiveData(System.currentTimeMillis())
    val timeTick: LiveData<Long> = _timeTick

    private var timeTickJob: Job? = null

    private val _showStatusDetails = MutableLiveData<Pair<Int, String>?>()
    val showStatusDetails: LiveData<Pair<Int, String>?> = _showStatusDetails

    /* ===============================
     * VALVE STATE
     * =============================== */

    private var valveStateVar: Variable.BooleanVar? = null
    private var manualModeVar: Variable.BooleanVar? = null
    val scheduleVars = arrayOfNulls<Variable.ScheduleVar>(5)
    private var restartVar: Variable.BooleanVar? = null
    private var onlineStateVar: Variable.BooleanVar? = null
    private var batteryLevelVar: Variable.IntegerVar? = null
    private var aiEnabledVar: Variable.BooleanVar? = null

    private val variableEventsClient = GadgetVariableEventsClient()
    private var shouldListenToVariableEvents = false
    private var connectedVariableIdsKey: String? = null

    private val _isValveOpen = MutableLiveData(false)
    val isValveOpen: LiveData<Boolean> = _isValveOpen

    private val _isManualMode = MutableLiveData(false)
    val isManualMode: LiveData<Boolean> = _isManualMode

    private val _isManualModeEnabled = MutableLiveData(false)
    val isManualModeEnabled: LiveData<Boolean> = _isManualModeEnabled

    private val _confirmDeleteScheduleDialog = MutableLiveData<Int?>()
    val confirmDeleteScheduleDialog: LiveData<Int?> = _confirmDeleteScheduleDialog

    private val _valveUpdatedAt = MutableLiveData<String?>()
    val valveUpdatedAt: LiveData<String?> = _valveUpdatedAt

    private val _manualModeUpdatedAt = MutableLiveData<String?>()
    val manualModeUpdatedAt: LiveData<String?> = _manualModeUpdatedAt

    val canToggleValve: LiveData<Boolean> = _isManualMode.map { it == true }

    val valveStateText: LiveData<String> = _isValveOpen.map {
        if (it == true) "Open" else "Closed"
    }

    val manualModeText: LiveData<String> = _isManualMode.map {
        if (it == true) "On" else "Off"
    }

    /* ===============================
     * SCHEDULES
     * =============================== */

    private val _schedules = MutableLiveData<List<ScheduleUi>>(emptyList())
    val schedules: LiveData<List<ScheduleUi>> = _schedules

    /* ===============================
     * SENSORS SCHEDULES
     * =============================== */

    val sensorScheduleVars = arrayOfNulls<Variable.ScheduleVar>(5)

    private val _sensorSchedules = MutableLiveData<List<ScheduleUi>>(emptyList())
    val sensorSchedules: LiveData<List<ScheduleUi>> = _sensorSchedules

    private val _confirmDeleteSensorScheduleDialog = MutableLiveData<Int?>()
    val confirmDeleteSensorScheduleDialog: LiveData<Int?> = _confirmDeleteSensorScheduleDialog

    private val _openEditSensorScheduleDialog = MutableLiveData<Int?>()
    val openEditSensorScheduleDialog: LiveData<Int?> = _openEditSensorScheduleDialog

    /* ===============================
     * SETTINGS
     * =============================== */

    var gmtVar: Variable.StringVar? = null
    private var deepSleepVar: Variable.BooleanVar? = null

    private val _deepSleepUpdatedAt = MutableLiveData<String?>()
    val deepSleepUpdatedAt: LiveData<String?> = _deepSleepUpdatedAt

    private val _gmtUpdatedAt = MutableLiveData<String?>()
    val gmtUpdatedAt: LiveData<String?> = _gmtUpdatedAt

    private val _isDeepSleepOn = MutableLiveData(false)
    val isDeepSleepOn: LiveData<Boolean> = _isDeepSleepOn

    val sleepModeText: LiveData<String> = _isDeepSleepOn.map {
        if (it == true) "On" else "Off"
    }

    private val _gmtText = MutableLiveData("GMT+00:00")
    val gmtText: LiveData<String> = _gmtText

    private val _showAiRequirement = MutableLiveData<Int?>()
    val showAiRequirement: LiveData<Int?> = _showAiRequirement

    // Fires after the AI is toggled by a long press, which has no confirmation message
    private val _aiToggledSilently = MutableLiveData<Boolean?>()
    val aiToggledSilently: LiveData<Boolean?> = _aiToggledSilently

    private val _confirmAiToggle = MutableLiveData<GadgetCardUi?>()
    val confirmAiToggle: LiveData<GadgetCardUi?> = _confirmAiToggle

    private val _openRenameDialog = MutableLiveData<GadgetCardUi?>()
    val openRenameDialog: LiveData<GadgetCardUi?> = _openRenameDialog

    private val _navigateToMap = MutableLiveData<SetLocationNav?>()
    val navigateToMap: LiveData<SetLocationNav?> = _navigateToMap

    private val _navigateToSetLocation = MutableLiveData<SetLocationNav?>()
    val navigateToSetLocation: LiveData<SetLocationNav?> = _navigateToSetLocation

    private val _openEditScheduleDialog = MutableLiveData<Int?>()
    val openEditScheduleDialog: LiveData<Int?> = _openEditScheduleDialog

    private val _openEditGmtDialog = MutableLiveData<Pair<String, String>?>()
    val openEditGmtDialog: LiveData<Pair<String, String>?> = _openEditGmtDialog

    /* ===============================
     * INIT
     * =============================== */

    private var _token: String? = null

    init {
        _token = prefManager.getAccessToken()
    }

    fun onLoad() {
        loadGadget()
    }

    private fun loadGadget() {
        val token = _token ?: return
        viewModelScope.launch {
            try {
                _apiStatus.value = ApiStatus.LOADING

                when (val result = repository.gadgetInfo(token, gadgetId)) {
                    is ApiResult.Success -> {
                        parseGadget(result.data.message.gadgetInfo)
                        _apiStatus.value = ApiStatus.DONE
                    }

                    is ApiResult.Error -> {
                        handleError(result, "Loading failed")
                    }
                }
            } catch (e: Exception) {
                _apiStatus.value = ApiStatus.DONE
                _eventTransError.value = R.string.Error_Transaction_Failed
                Log.e("GadgetManagerViewModel", "Loading failed with exception", e)
            }
        }
    }

    /* ===============================
     * TIME AGO TICKER
     * =============================== */

    fun startTimeTicker() {
        timeTickJob?.cancel()
        timeTickJob = viewModelScope.launch {
            while (true) {
                _timeTick.value = System.currentTimeMillis()
                delay(TIME_TICK_INTERVAL_MS)
            }
        }
    }

    fun stopTimeTicker() {
        timeTickJob?.cancel()
        timeTickJob = null
    }

    /* ===============================
     * SSE VARIABLE EVENTS
     * =============================== */

    fun startVariableEvents() {
        shouldListenToVariableEvents = true
        connectVariableEventsIfPossible()
    }

    fun stopVariableEvents() {
        shouldListenToVariableEvents = false
        connectedVariableIdsKey = null
        variableEventsClient.disconnect()
    }

    private fun connectVariableEventsIfPossible() {
        if (!shouldListenToVariableEvents) return

        val token = _token ?: return

        val variableIds = listOfNotNull(
            onlineStateVar?._id,
            valveStateVar?._id,
            batteryLevelVar?._id
        )

        if (variableIds.isEmpty()) return

        val variableIdsKey = variableIds.sorted().joinToString(",")

        if (connectedVariableIdsKey == variableIdsKey) return

        variableEventsClient.disconnect()
        connectedVariableIdsKey = variableIdsKey

        variableEventsClient.connect(
            token = token,
            variableIds = variableIds,
            onVariableUpdate = { event ->
                viewModelScope.launch {
                    applyVariableUpdateEvent(event)
                }
            },
            onError = { error ->
                connectedVariableIdsKey = null
                Log.e("GadgetManagerViewModel", "Variable events connection failed", error)
            }
        )
    }

    private fun applyVariableUpdateEvent(event: VariableUpdateEvent) {
        when {
            event.variableId == valveStateVar?._id || event.variableName == "solenoid1State" -> {
                valveStateVar = valveStateVar?.copy(
                    value = event.booleanValue,
                    updatedAt = event.updatedAt,
                    timeAgo = null
                )

                _isValveOpen.value = event.booleanValue
                _valveUpdatedAt.value = event.updatedAt
            }

            event.variableId == onlineStateVar?._id || event.variableName == "isOnline" -> {
                onlineStateVar = onlineStateVar?.copy(
                    value = event.booleanValue,
                    updatedAt = event.updatedAt,
                    timeAgo = null
                )

                applyOnlineUpdate(
                    isOnline = event.booleanValue,
                    updatedAt = event.updatedAt
                )
            }

            event.variableId == batteryLevelVar?._id || event.variableName == "batteryLevel" -> {
                batteryLevelVar = batteryLevelVar?.copy(
                    value = event.intValue,
                    updatedAt = event.updatedAt
                )

                applyBatteryLevelUpdate(event.intValue)
            }
        }
    }

    private fun applyOnlineUpdate(isOnline: Boolean, updatedAt: String?) {
        val current = _gadgetHeader.value ?: return

        _gadgetHeader.value = current.copy(
            isOnline = isOnline,
            onlineAt = if (isOnline) updatedAt else null,
            offlineAt = if (!isOnline) updatedAt else null,
            onlineTimeAgo = if (isOnline) "Online now" else null,
            offlineTimeAgo = if (!isOnline) "Offline now" else null
        )
    }

    private fun applyBatteryLevelUpdate(batteryLevel: Int?) {
        val current = _gadgetHeader.value ?: return

        _gadgetHeader.value = current.copy(
            batteryLevel = batteryLevel
        )
    }

    /* ===============================
     * PARSING
     * =============================== */

    private fun parseGadget(gadget: Gadget) {
        parseHeader(gadget)
        parseVariables(gadget.variables)
        connectVariableEventsIfPossible()
    }

    private fun parseHeader(gadget: Gadget) {
        val isOnlineVar = gadget.variables
            .firstOrNull { it is Variable.BooleanVar && it.name == "isOnline" } as Variable.BooleanVar?

        onlineStateVar = isOnlineVar

        val isActiveVar = gadget.variables
            .firstOrNull { it is Variable.BooleanVar && it.name == "isActive" } as Variable.BooleanVar?

        val isTerminatedVar = gadget.variables
            .firstOrNull { it is Variable.BooleanVar && it.name == "isTerminated" } as Variable.BooleanVar?

        val batteryVar = gadget.variables
            .firstOrNull { it is Variable.IntegerVar && it.name == "batteryLevel" } as Variable.IntegerVar?

        batteryLevelVar = batteryVar

        val aiVar = gadget.variables
            .firstOrNull { it is Variable.BooleanVar && it.name == "isAiEnabled" } as Variable.BooleanVar?

        aiEnabledVar = aiVar

        val isOnline = isOnlineVar?.value ?: false
        val isActive = isActiveVar?.value ?: false
        val isTerminated = isTerminatedVar?.value ?: false

        _gadgetHeader.value = GadgetCardUi(
            id = gadget.id,
            name = gadget.name,
            serialNumber = gadget.serialNumber,
            hasGps = gadget.gps != null,
            gps = gadget.gps,

            // Online state
            isOnline = isOnline,
            onlineAt = if (isOnline) isOnlineVar.updatedAt else null,
            offlineAt = if (!isOnline) isOnlineVar?.updatedAt else null,
            onlineTimeAgo = if (isOnline) isOnlineVar.timeAgo else null,
            offlineTimeAgo = if (!isOnline) isOnlineVar?.timeAgo else null,

            // Activation state
            isActive = isActive,
            activatedAt = if (isActive) isActiveVar.updatedAt else null,
            deactivatedAt = if (!isActive) isActiveVar?.updatedAt else null,
            activeTimeAgo = if (isActive) isActiveVar.timeAgo else null,
            inactiveTimeAgo = if (!isActive) isActiveVar?.timeAgo else null,

            // Termination state
            isTerminated = isTerminated,
            terminatedAt = if (isTerminated) isTerminatedVar.updatedAt else null,
            terminatedTimeAgo = if (isTerminated) isTerminatedVar.timeAgo else null,

            numberOfValves = gadget.numberOfValves ?: 0,
            numberOfSensors = gadget.numberOfSensors ?: 0,

            // Battery level
            batteryLevel = batteryVar?.value,

            // Crop
            cropName = gadget.crop?.name?.takeIf { it.isNotBlank() },
            growthStage = gadget.crop?.growthStage,

            // AI enablement
            isAiEnabled = aiVar?.value ?: false,
            aiEnabledAt = aiVar?.updatedAt,
            aiTimeAgo = aiVar?.timeAgo,
            aiVariableId = aiVar?._id
        )
    }

    private fun parseVariables(vars: List<Variable>) {
        // reset parsed holders before re-parse
        valveStateVar = null
        manualModeVar = null
        restartVar = null
        gmtVar = null
        deepSleepVar = null
        for (i in scheduleVars.indices) scheduleVars[i] = null
        for (i in sensorScheduleVars.indices) sensorScheduleVars[i] = null

        vars.forEach { variable ->
            when (variable) {
                is Variable.BooleanVar -> handleBoolean(variable)
                is Variable.ScheduleVar -> handleSchedule(variable)
                is Variable.StringVar -> handleString(variable)
                else -> Unit
            }
        }

        _schedules.value = (0 until 5).map { index ->
            val scheduleVar = scheduleVars[index]

            if (scheduleVar?.value != null) {
                mapScheduleToUi(scheduleVar, index + 1).copy(updatedAt = scheduleVar.updatedAt)
            } else {
                ScheduleUi(
                    index = index + 1,
                    isSet = false,
                    startEpochSec = 0L,
                    startDateText = "Not Set",
                    startTimeText = "Not Set",
                    durationSec = 0,
                    durationText = "0m",
                    repeatLabel = "Does not repeat",
                    daysMask = 0,
                    selectedDaysShort = emptyList(),
                    selectedDayKeys = emptySet(),
                    dayOfMonth = null,
                    monthShort = null,
                    endEpochSec = 0L,
                    hasEndRecurrence = false,
                    endDateText = null,
                    endTimeText = null,
                    enabled = false,
                    summaryLine = "Not Set",
                    updatedAt = scheduleVar?.updatedAt
                )
            }
        }

        _isManualModeEnabled.value = scheduleVars.any { it?.value != null }

        _sensorSchedules.value = (0 until 5).map { index ->
            val sensorScheduleVar = sensorScheduleVars[index]

            if (sensorScheduleVar?.value != null) {
                mapScheduleToUi(sensorScheduleVar, index + 1).copy(updatedAt = sensorScheduleVar.updatedAt)
            } else {
                ScheduleUi(
                    index = index + 1,
                    isSet = false,
                    startEpochSec = 0L,
                    startDateText = "Not Set",
                    startTimeText = "Not Set",
                    durationSec = 0,
                    durationText = "0m",
                    repeatLabel = "Does not repeat",
                    daysMask = 0,
                    selectedDaysShort = emptyList(),
                    selectedDayKeys = emptySet(),
                    dayOfMonth = null,
                    monthShort = null,
                    endEpochSec = 0L,
                    hasEndRecurrence = false,
                    endDateText = null,
                    endTimeText = null,
                    enabled = false,
                    summaryLine = "Not Set",
                    updatedAt = sensorScheduleVar?.updatedAt
                )
            }
        }
    }

    private fun handleBoolean(v: Variable.BooleanVar) {
        when (v.name) {
            "solenoid1State" -> {
                valveStateVar = v
                _isValveOpen.value = v.value
                _valveUpdatedAt.value = v.updatedAt
            }
            "solenoid1Manual" -> {
                manualModeVar = v
                _isManualMode.value = v.value
                _manualModeUpdatedAt.value = v.updatedAt
            }
            "deepSleepMode" -> {
                deepSleepVar = v
                _isDeepSleepOn.value = v.value
                _deepSleepUpdatedAt.value = v.updatedAt
            }
            "espRestart" -> {
                restartVar = v
            }
        }
    }

    private fun handleSchedule(v: Variable.ScheduleVar) {
        val sensorSlot = v.name.asSensorScheduleSlot()
        if (sensorSlot != null) {
            if (sensorSlot in 1..5) {
                sensorScheduleVars[sensorSlot - 1] = v
            }
            return
        }

        val key = v.name.asValveKey() ?: return
        val slot = key.slot ?: return

        if (key.index == 1 && slot in 1..5) {
            scheduleVars[slot - 1] = v
        }
    }

    private fun handleString(v: Variable.StringVar) {
        if (v.name == "gmtZone") {
            gmtVar = v
            _gmtText.value = v.value
            _gmtUpdatedAt.value = v.updatedAt
        }
    }

    /* ===============================
     * ACTIONS
     * =============================== */

    fun onValveToggleChanged(buttonView: CompoundButton, isChecked: Boolean) {
        if (!buttonView.isPressed) {
            _isValveOpen.value = isChecked
            return
        }

        valveStateVar?.let {
            updateBoolean(
                buttonView = buttonView,
                v = it,
                value = isChecked,
                onSuccess = { _isValveOpen.value = isChecked }
            )
        }
    }

    fun onManualModeChangedListener(buttonView: CompoundButton, isChecked: Boolean) {
        if (!buttonView.isPressed) {
            _isManualMode.value = isChecked
            return
        }

        manualModeVar?.let { manualVar ->
            updateBoolean(
                buttonView = buttonView,
                v = manualVar,
                value = isChecked,
                onSuccess = {
                    handleManualModeChangedSuccess(isChecked)
                }
            )
        }
    }

    fun onEditSchedule(index: Int) {
        _openEditScheduleDialog.value = index
    }

    fun onEditScheduleDialogConsumed() {
        _openEditScheduleDialog.value = null
    }

    fun onDeleteSchedule(index: Int) {
        _confirmDeleteScheduleDialog.value = index
    }

    fun onDeleteScheduleDialogConsumed() {
        _confirmDeleteScheduleDialog.value = null
    }

    fun deleteSchedule(index: Int) {
        val token = _token
        if (token.isNullOrBlank()) {
            _apiStatus.value = ApiStatus.ERROR
            _errorServerMessage.value = "Missing access token"
            return
        }

        val scheduleVar = scheduleVars.getOrNull(index) ?: return
        val isDeletingLastSetSchedule =
            scheduleVar.value != null && scheduleVars.count { it?.value != null } == 1

        viewModelScope.launch {
            try {
                _apiStatus.value = ApiStatus.LOADING

                when (val result = repository.updateVariable(
                    token,
                    scheduleVar._id,
                    VariableValue.ScheduleVal(null)
                )) {
                    is ApiResult.Success -> {
                        if (isDeletingLastSetSchedule) {
                            val manualVar = manualModeVar

                            if (manualVar != null) {
                                when (val manualResult = repository.updateVariable(
                                    token,
                                    manualVar._id,
                                    VariableValue.Bool(true)
                                )) {
                                    is ApiResult.Success -> {
                                        handleManualModeChangedSuccess(true) {
                                            loadGadget()
                                        }
                                    }

                                    is ApiResult.Error -> {
                                        handleError(
                                            manualResult,
                                            "Enabling Manual Control after deleting last schedule failed"
                                        )
                                        loadGadget()
                                    }
                                }
                            } else {
                                handleManualModeChangedSuccess(true) {
                                    loadGadget()
                                }
                            }
                        } else {
                            loadGadget()
                        }
                    }

                    is ApiResult.Error -> {
                        handleError(result, "Deleting schedule failed")
                    }
                }
            } catch (e: Exception) {
                _apiStatus.value = ApiStatus.DONE
                _eventTransError.value = R.string.Error_Transaction_Failed
                Log.e("GadgetManagerViewModel", "deleteSchedule failed", e)
            }
        }
    }

    fun onEditSensorSchedule(index: Int) {
        _openEditSensorScheduleDialog.value = index
    }

    fun onEditSensorScheduleDialogConsumed() {
        _openEditSensorScheduleDialog.value = null
    }

    fun onDeleteSensorSchedule(index: Int) {
        _confirmDeleteSensorScheduleDialog.value = index
    }

    fun onDeleteSensorScheduleDialogConsumed() {
        _confirmDeleteSensorScheduleDialog.value = null
    }

    fun deleteSensorSchedule(index: Int) {
        val token = _token
        if (token.isNullOrBlank()) {
            _apiStatus.value = ApiStatus.ERROR
            _errorServerMessage.value = "Missing access token"
            return
        }

        val sensorScheduleVar = sensorScheduleVars.getOrNull(index) ?: return

        viewModelScope.launch {
            try {
                _apiStatus.value = ApiStatus.LOADING

                when (val result = repository.updateVariable(
                    token,
                    sensorScheduleVar._id,
                    VariableValue.ScheduleVal(null)
                )) {
                    is ApiResult.Success -> {
                        loadGadget()
                    }

                    is ApiResult.Error -> {
                        handleError(result, "Deleting sensor schedule failed")
                    }
                }
            } catch (e: Exception) {
                _apiStatus.value = ApiStatus.DONE
                _eventTransError.value = R.string.Error_Transaction_Failed
                Log.e("GadgetManagerViewModel", "deleteSensorSchedule failed", e)
            }
        }
    }

    fun onDeepSleepChangedListener(buttonView: CompoundButton, isChecked: Boolean) {
        if (!buttonView.isPressed) {
            _isDeepSleepOn.value = isChecked
            return
        }

        deepSleepVar?.let {
            updateBoolean(
                buttonView = buttonView,
                v = it,
                value = isChecked,
                onSuccess = { _isDeepSleepOn.value = isChecked }
            )
        }
    }

    fun onEditGmt() {
        gmtVar?.let {
            _openEditGmtDialog.value = Pair(it._id, it.value)
        }
    }

    fun onEditGmtDialogConsumed() {
        _openEditGmtDialog.value = null
    }

    fun onRestartClicked() {
        restartVar?.let {
            updateBoolean(
                v = it,
                value = true,
                onSuccess = { loadGadget() }
            )
        }
    }

    fun onRenameGadget() {
        _gadgetHeader.value?.let { gadget ->
            _openRenameDialog.value = gadget
        }
    }

    fun onRenameDialogConsumed() {
        _openRenameDialog.value = null
    }

    fun renameGadget(newName: String) {
        val gadget = _gadgetHeader.value ?: return
        val token = _token
        if (token.isNullOrBlank()) {
            _apiStatus.value = ApiStatus.ERROR
            _errorServerMessage.value = "Missing access token"
            return
        }

        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == gadget.name) return

        viewModelScope.launch {
            try {
                when (val result = repository.renameGadget(token, gadget.id, trimmed)) {
                    is ApiResult.Success -> {
                        // Re-load to reflect new name and keep behavior consistent
                        loadGadget()
                    }

                    is ApiResult.Error -> {
                        handleError(result, "Renaming gadget failed")
                    }
                }
            } catch (e: Exception) {
                _apiStatus.value = ApiStatus.DONE
                _eventTransError.value = R.string.Error_Transaction_Failed
                Log.e("GadgetManagerViewModel", "Renaming gadget failed with exception", e)
            }
        }
    }

    fun updateGadgetCrop(cropName: String, growthStage: Int) {
        val gadget = _gadgetHeader.value ?: return
        val token = _token
        if (token.isNullOrBlank()) {
            _apiStatus.value = ApiStatus.ERROR
            _errorServerMessage.value = "Missing access token"
            return
        }

        viewModelScope.launch {
            try {
                when (val result = repository.updateGadgetCrop(token, gadget.id, Crop(cropName, growthStage))) {
                    is ApiResult.Success -> {
                        // Re-load to reflect the new crop data and keep behavior consistent
                        loadGadget()
                    }

                    is ApiResult.Error -> {
                        handleError(result, "Updating gadget crop failed")
                    }
                }
            } catch (e: Exception) {
                _apiStatus.value = ApiStatus.DONE
                _eventTransError.value = R.string.Error_Transaction_Failed
                Log.e("GadgetManagerViewModel", "Updating gadget crop failed with exception", e)
            }
        }
    }

    fun onAiBadgeClicked(gadget: GadgetCardUi) {
        checkAiToggle(gadget, skipConfirmation = false)
    }

    fun onAiBadgeLongPressed(gadget: GadgetCardUi): Boolean {
        checkAiToggle(gadget, skipConfirmation = true)
        return true
    }

    // The long press skips only the confirmation, never the GPS and the crop data checks
    private fun checkAiToggle(gadget: GadgetCardUi, skipConfirmation: Boolean) {
        when {
            !gadget.hasGpsData -> _showAiRequirement.value = R.string.GPS_Required

            !gadget.hasCropData -> _showAiRequirement.value = R.string.Crop_Data_Required

            skipConfirmation -> updateAiEnabled(silent = true)

            else -> _confirmAiToggle.value = gadget
        }
    }

    fun onAiRequirementShown() {
        _showAiRequirement.value = null
    }

    fun onAiConfirmationShown() {
        _confirmAiToggle.value = null
    }

    fun onAiToggleConfirmed() {
        updateAiEnabled()
    }

    fun onAiToggledSilentlyHandled() {
        _aiToggledSilently.value = null
    }

    private fun updateAiEnabled(silent: Boolean = false) {
        val aiVar = aiEnabledVar ?: return
        val enable = _gadgetHeader.value?.isAiEnabled != true

        fun applyAiEnabled() {
            updateBoolean(
                v = aiVar,
                value = enable,
                onSuccess = {
                    // The variable is changed by the app itself, so its badge changes instantly
                    val now = currentUtcTimestamp()

                    aiEnabledVar = aiVar.copy(value = enable, updatedAt = now)

                    _gadgetHeader.value = _gadgetHeader.value?.copy(
                        isAiEnabled = enable,
                        aiEnabledAt = now,
                        aiTimeAgo = null
                    )

                    if (silent) {
                        _aiToggledSilently.value = true
                    }
                }
            )
        }

        // The manual mode must be off before the AI gets enabled
        val manualVar = manualModeVar

        if (enable && _isManualMode.value == true && manualVar != null) {
            updateBoolean(
                v = manualVar,
                value = false,
                onSuccess = {
                    handleManualModeChangedSuccess(false) {
                        applyAiEnabled()
                    }
                }
            )
        } else {
            applyAiEnabled()
        }
    }

    private fun currentUtcTimestamp(): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        formatter.timeZone = TimeZone.getTimeZone("UTC")
        return formatter.format(Date())
    }

    fun onGpsClicked(gadget: GadgetCardUi) {
        _apiStatus.value = ApiStatus.LOADING

        if (gadget.canOpenMap) {
            _navigateToMap.value = SetLocationNav(
                gadgetId = gadget.id,
                gadgetName = gadget.name,
                gps = gadget.gps
            )
        } else {
            _navigateToSetLocation.value =
                SetLocationNav(
                    gadgetId = gadget.id,
                    gadgetName = gadget.name,
                    gps = null
                )
        }
    }

    fun onGpsLongPressed(gadget: GadgetCardUi): Boolean {
        _apiStatus.value = ApiStatus.LOADING

        _navigateToSetLocation.value =
            SetLocationNav(
                gadgetId = gadget.id,
                gadgetName = gadget.name,
                gps = gadget.gps
            )
        return true
    }

    fun onStatusIconClicked(@StringRes resId: Int?, date: String?) {
        if (resId != null && !date.isNullOrBlank()) {
            _showStatusDetails.value = Pair(resId, date)
        }
    }

    fun onStatusDetailsShown() {
        _showStatusDetails.value = null
    }

    fun onTransErrorCompleted() {
        _eventTransError.value = null
    }

    fun onMapNavigated() {
        _navigateToMap.value = null
    }

    fun onSetGpsNavigated() {
        _navigateToSetLocation.value = null
    }

    /* ===============================
     * UPDATE HELPERS
     * =============================== */

    private fun updateBoolean(
        buttonView: CompoundButton,
        v: Variable.BooleanVar,
        value: Boolean,
        onSuccess: (() -> Unit)? = null
    ) {
        val token = _token ?: return

        buttonView.isEnabled = false

        viewModelScope.launch {
            try {
                _apiStatus.value = ApiStatus.LOADING
                when (val result = repository.updateVariable(token, v._id, VariableValue.Bool(value))) {
                    is ApiResult.Success -> {
                        _apiStatus.value = ApiStatus.DONE
                        markUpdatedNow(v._id)
                        onSuccess?.invoke()
                    }

                    is ApiResult.Error -> {
                        handleError(result, "Changing Status failed")
                        buttonView.isChecked = !value
                    }
                }
            } catch (e: Exception) {
                _apiStatus.value = ApiStatus.DONE
                _eventTransError.value = R.string.Error_Transaction_Failed
                Log.e("GadgetManagerViewModel", "updateBoolean failed", e)

                buttonView.isChecked = !value
            } finally {
                buttonView.isEnabled = true
            }
        }
    }

    private fun updateBoolean(
        v: Variable.BooleanVar,
        value: Boolean,
        onSuccess: (() -> Unit)? = null
    ) {
        val token = _token ?: return

        viewModelScope.launch {
            try {
                _apiStatus.value = ApiStatus.LOADING
                when (val result = repository.updateVariable(token, v._id, VariableValue.Bool(value))) {
                    is ApiResult.Success -> {
                        _apiStatus.value = ApiStatus.DONE
                        markUpdatedNow(v._id)
                        onSuccess?.invoke()
                    }

                    is ApiResult.Error -> {
                        handleError(result, "Changing Status failed")
                    }
                }
            } catch (e: Exception) {
                _apiStatus.value = ApiStatus.DONE
                _eventTransError.value = R.string.Error_Transaction_Failed
                Log.e("GadgetManagerViewModel", "updateBoolean failed", e)
            }
        }
    }

    private fun markUpdatedNow(variableId: String) {
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        formatter.timeZone = TimeZone.getTimeZone("UTC")
        val now = formatter.format(Date())

        when (variableId) {
            valveStateVar?._id -> _valveUpdatedAt.value = now
            manualModeVar?._id -> _manualModeUpdatedAt.value = now
            deepSleepVar?._id -> _deepSleepUpdatedAt.value = now
        }
    }

    private fun handleManualModeChangedSuccess(
        isChecked: Boolean,
        onCompleted: (() -> Unit)? = null
    ) {
        _isManualMode.value = isChecked

        fun continueAfterValve() {
            if (isChecked && _isDeepSleepOn.value == true) {
                deepSleepVar?.let { deepSleep ->
                    updateBoolean(
                        v = deepSleep,
                        value = false,
                        onSuccess = {
                            _isDeepSleepOn.value = false
                            onCompleted?.invoke()
                        }
                    )
                } ?: onCompleted?.invoke()
            } else {
                onCompleted?.invoke()
            }
        }

        if (_isValveOpen.value == true) {
            valveStateVar?.let { valveVar ->
                updateBoolean(
                    v = valveVar,
                    value = false,
                    onSuccess = {
                        _isValveOpen.value = false
                        continueAfterValve()
                    }
                )
            } ?: continueAfterValve()
        } else {
            continueAfterValve()
        }
    }

    /* ===============================
     * ERROR HANDLING
     * =============================== */

    private fun handleError(error: ApiResult.Error, event: String) {
        Log.e("GadgetManagerViewModel", "$event: ${error.devMessage}")

        _apiStatus.value =
            if (error.userMessageKey == R.string.Error_Internet_Connection) {
                ApiStatus.ERROR
            } else {
                ApiStatus.DONE
            }

        if (!error.userMessageString.isNullOrBlank()) {
            _errorServerMessage.value = error.userMessageString
            _errorServerMessageRes.value = null
        } else {
            _errorServerMessageRes.value = error.userMessageKey
            _errorServerMessage.value = null
        }
    }

    override fun onCleared() {
        variableEventsClient.disconnect()
        super.onCleared()
    }
}