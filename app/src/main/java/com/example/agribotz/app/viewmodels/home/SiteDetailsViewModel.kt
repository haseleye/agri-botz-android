package com.example.agribotz.app.viewmodels.home

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.*
import com.example.agribotz.R
import com.example.agribotz.app.domain.ApiResult
import com.example.agribotz.app.domain.ApiStatus
import com.example.agribotz.app.domain.Crop
import com.example.agribotz.app.domain.SetLocationNav
import com.example.agribotz.app.domain.VariableValue
import com.example.agribotz.app.domain.Variable
import com.example.agribotz.app.network.GadgetVariableEventsClient
import com.example.agribotz.app.network.VariableUpdateEvent
import com.example.agribotz.app.repository.Repository
import com.example.agribotz.app.ui.home.GadgetCardUi
import com.example.agribotz.app.util.PreferencesManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class SiteDetailsViewModel(
    private val repository: Repository,
    private val prefManager: PreferencesManager,
    private val siteId: String
) : ViewModel() {

    private val _siteName = MutableLiveData<String?>()
    val siteName: LiveData<String?> = _siteName

    private val _gadgets = MutableLiveData<List<GadgetCardUi>>(emptyList())
    val gadgets: LiveData<List<GadgetCardUi>> = _gadgets

    private val _showEmptyStateIcon = MutableLiveData<Boolean>(false)
    val showEmptyStateIcon: LiveData<Boolean> = _showEmptyStateIcon

    private val _navigateToGadget = MutableLiveData<String?>()
    val navigateToGadget: LiveData<String?> = _navigateToGadget

    private val _status = MutableLiveData<ApiStatus>()
    val status: LiveData<ApiStatus> = _status

    private val _eventTransError = MutableLiveData<Int?>()
    val eventTransError: LiveData<Int?> = _eventTransError

    private val _errorServerMessage = MutableLiveData<String?>()
    val errorServerMessage: LiveData<String?> = _errorServerMessage

    private val _errorServerMessageRes = MutableLiveData<Int?>()
    val errorServerMessageRes: LiveData<Int?> = _errorServerMessageRes

    private val _showStatusDetails = MutableLiveData<Pair<Int, String>?>()
    val showStatusDetails: LiveData<Pair<Int, String>?> = _showStatusDetails

    private val _navigateToMap = MutableLiveData<SetLocationNav?>()
    val navigateToMap: LiveData<SetLocationNav?> = _navigateToMap

    private val _navigateToSetLocation = MutableLiveData<SetLocationNav?>()
    val navigateToSetLocation: LiveData<SetLocationNav?> = _navigateToSetLocation

    private val _showAiRequirement = MutableLiveData<Int?>()
    val showAiRequirement: LiveData<Int?> = _showAiRequirement

    // Fires after the AI is toggled by a long press, which has no confirmation message
    private val _aiToggledSilently = MutableLiveData<Boolean?>()
    val aiToggledSilently: LiveData<Boolean?> = _aiToggledSilently

    private val _confirmAiToggle = MutableLiveData<GadgetCardUi?>()
    val confirmAiToggle: LiveData<GadgetCardUi?> = _confirmAiToggle

    private val _isFilterActive = MutableLiveData(false)
    val isFilterActive: LiveData<Boolean> = _isFilterActive

    private var _token: String? = null

    private val variableEventsClient = GadgetVariableEventsClient()
    private var shouldListenToVariableEvents = false
    private var connectedVariableIdsKey: String? = null

    // Gadget id of each listened variable (isOnline and batteryLevel of every gadget of the site)
    private var gadgetIdByVariableId: Map<String, String> = emptyMap()

    private enum class GadgetFilterType {
        NONE,
        NAME,
        SERIAL_NUMBER
    }

    private var allGadgets: List<GadgetCardUi> = emptyList()
    private var currentFilterType = GadgetFilterType.NONE
    private var currentFilterText = ""

    init {
        _token = prefManager.getAccessToken()
    }

    fun onLoad() {
        viewModelScope.launch {
            try {
                _status.value = ApiStatus.LOADING

                when (val result = repository.siteInfo(_token!!, siteId)) {
                    is ApiResult.Success -> {
                        val msg = result.data.message
                        _siteName.value = msg.siteInfo.name

                        val listenedVariables = mutableMapOf<String, String>()

                        allGadgets = msg.gadgets.map { gadget ->

                            val isOnlineVar = gadget.variables
                                .firstOrNull { it is Variable.BooleanVar && it.name == "isOnline" }
                                    as Variable.BooleanVar?

                            val isActiveVar = gadget.variables
                                .firstOrNull { it is Variable.BooleanVar && it.name == "isActive" }
                                    as Variable.BooleanVar?

                            val isTerminatedVar = gadget.variables
                                .firstOrNull { it is Variable.BooleanVar && it.name == "isTerminated" }
                                    as Variable.BooleanVar?

                            val batteryVar = gadget.variables
                                .firstOrNull { it is Variable.IntegerVar && it.name == "batteryLevel" }
                                    as Variable.IntegerVar?

                            val aiEnabledVar = gadget.variables
                                .firstOrNull { it is Variable.BooleanVar && it.name == "isAiEnabled" }
                                    as Variable.BooleanVar?

                            isOnlineVar?._id?.let { listenedVariables[it] = gadget.id }
                            batteryVar?._id?.let { listenedVariables[it] = gadget.id }

                            val isOnline = isOnlineVar?.value ?: false
                            val isActive = isActiveVar?.value ?: false
                            val isTerminated = isTerminatedVar?.value ?: false

                            GadgetCardUi(
                                id = gadget.id,
                                name = gadget.name,
                                serialNumber = gadget.serialNumber,

                                // GPS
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

                                // Hardware info
                                numberOfValves = gadget.numberOfValves ?: 0,
                                numberOfSensors = gadget.numberOfSensors ?: 0,

                                // Battery level
                                batteryLevel = batteryVar?.value,

                                // Crop
                                cropName = gadget.crop?.name?.takeIf { it.isNotBlank() },
                                growthStage = gadget.crop?.growthStage,

                                // AI enablement
                                isAiEnabled = aiEnabledVar?.value ?: false,
                                aiEnabledAt = aiEnabledVar?.updatedAt,
                                aiTimeAgo = aiEnabledVar?.timeAgo,
                                aiVariableId = aiEnabledVar?._id
                            )
                        }

                        gadgetIdByVariableId = listenedVariables

                        applyCurrentFilter()
                        connectVariableEventsIfPossible()
                        _status.value = ApiStatus.DONE
                    }

                    is ApiResult.Error -> {
                        Log.e("SiteDetailsViewModel", "Loading failed: ${result.devMessage}")

                        _status.value =
                            if (result.userMessageKey == R.string.Error_Internet_Connection) {
                                ApiStatus.ERROR
                            } else {
                                ApiStatus.DONE
                            }

                        if (!result.userMessageString.isNullOrBlank()) {
                            _errorServerMessage.value = result.userMessageString
                            _errorServerMessageRes.value = null
                        }
                        else {
                            _errorServerMessageRes.value = result.userMessageKey
                            _errorServerMessage.value = null
                        }
                    }
                }
            } catch (e: Exception) {
                _status.value = ApiStatus.DONE
                _eventTransError.value = R.string.Error_Transaction_Failed
                Log.e("SiteDetailsViewModel", "Loading failed with exception", e)
            }
        }
    }

    fun onFilterByName(query: String) {
        currentFilterType = GadgetFilterType.NAME
        currentFilterText = query.trim()
        applyCurrentFilter()
    }

    fun onFilterBySerialNumber(serialNumber: String) {
        currentFilterType = GadgetFilterType.SERIAL_NUMBER
        currentFilterText = serialNumber.trim()
        applyCurrentFilter()
    }

    fun onClearFilter() {
        currentFilterType = GadgetFilterType.NONE
        currentFilterText = ""
        applyCurrentFilter()
    }

    private fun applyCurrentFilter() {
        val query = currentFilterText.trim()

        _gadgets.value = when {
            currentFilterType == GadgetFilterType.NONE || query.isBlank() -> allGadgets

            currentFilterType == GadgetFilterType.NAME -> {
                allGadgets.filter {
                    it.name.contains(query, ignoreCase = true)
                }
            }

            currentFilterType == GadgetFilterType.SERIAL_NUMBER -> {
                allGadgets.filter {
                    it.serialNumber.equals(query, ignoreCase = true)
                }
            }

            else -> allGadgets
        }

        _showEmptyStateIcon.value = _gadgets.value.isNullOrEmpty()
        _isFilterActive.value =
            currentFilterType != GadgetFilterType.NONE && query.isNotBlank()
    }

    fun onGadgetClicked(gadgetId: String) {
        _navigateToGadget.value = gadgetId
    }

    fun onNavigatedToGadget() {
        _navigateToGadget.value = null
    }

    fun onTransErrorCompleted() {
        _eventTransError.value = null
    }

    fun onRenameGadget(gadgetId: String, newName: String) {
        viewModelScope.launch {
            try {
                when (val result = repository.renameGadget(_token!!, gadgetId, newName)) {
                    is ApiResult.Success -> { onLoad() }

                    is ApiResult.Error -> {
                        Log.e("SiteDetailsViewModel", "Renaming gadget failed: ${result.devMessage}")

                        if (result.userMessageKey == R.string.Error_Internet_Connection) {
                            _status.value = ApiStatus.ERROR
                        }
                        else {
                            _status.value = ApiStatus.DONE
                        }

                        if (!result.userMessageString.isNullOrBlank()) {
                            _errorServerMessage.value = result.userMessageString
                            _errorServerMessageRes.value = null
                        }
                        else {
                            _errorServerMessageRes.value = result.userMessageKey
                            _errorServerMessage.value = null
                        }
                    }
                }
            }
            catch (e: Exception) {
                _status.value = ApiStatus.DONE
                _eventTransError.value = R.string.Error_Transaction_Failed
                Log.e("SiteDetailsViewModel", "Renaming gadget failed with exception", e)
            }
        }
    }

    fun onUpdateGadgetCrop(gadgetId: String, cropName: String, growthStage: Int) {
        viewModelScope.launch {
            try {
                when (val result = repository.updateGadgetCrop(_token!!, gadgetId, Crop(cropName, growthStage))) {
                    is ApiResult.Success -> { onLoad() }

                    is ApiResult.Error -> {
                        Log.e("SiteDetailsViewModel", "Updating gadget crop failed: ${result.devMessage}")

                        if (result.userMessageKey == R.string.Error_Internet_Connection) {
                            _status.value = ApiStatus.ERROR
                        }
                        else {
                            _status.value = ApiStatus.DONE
                        }

                        if (!result.userMessageString.isNullOrBlank()) {
                            _errorServerMessage.value = result.userMessageString
                            _errorServerMessageRes.value = null
                        }
                        else {
                            _errorServerMessageRes.value = result.userMessageKey
                            _errorServerMessage.value = null
                        }
                    }
                }
            }
            catch (e: Exception) {
                _status.value = ApiStatus.DONE
                _eventTransError.value = R.string.Error_Transaction_Failed
                Log.e("SiteDetailsViewModel", "Updating gadget crop failed with exception", e)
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

            skipConfirmation -> onAiToggleConfirmed(gadget, silent = true)

            else -> _confirmAiToggle.value = gadget
        }
    }

    fun onAiRequirementShown() {
        _showAiRequirement.value = null
    }

    fun onAiConfirmationShown() {
        _confirmAiToggle.value = null
    }

    fun onAiToggleConfirmed(gadget: GadgetCardUi, silent: Boolean = false) {
        val token = _token ?: return
        val aiVariableId = gadget.aiVariableId ?: return
        val enable = !gadget.isAiEnabled

        viewModelScope.launch {
            try {
                _status.value = ApiStatus.LOADING

                // The manual mode must be off before the AI gets enabled
                if (enable) {
                    when (val infoResult = repository.gadgetInfo(token, gadget.id)) {
                        is ApiResult.Success -> {
                            val manualVar = infoResult.data.message.gadgetInfo.variables
                                .firstOrNull { it is Variable.BooleanVar && it.name == "solenoid1Manual" }
                                    as Variable.BooleanVar?

                            if (manualVar?.value == true) {
                                when (val manualResult = repository.updateVariable(
                                    token,
                                    manualVar._id,
                                    VariableValue.Bool(false)
                                )) {
                                    is ApiResult.Success -> Unit

                                    is ApiResult.Error -> {
                                        handleError(manualResult, "Switching manual mode off failed")
                                        return@launch
                                    }
                                }
                            }
                        }

                        is ApiResult.Error -> {
                            handleError(infoResult, "Loading gadget failed")
                            return@launch
                        }
                    }
                }

                when (val result = repository.updateVariable(token, aiVariableId, VariableValue.Bool(enable))) {
                    is ApiResult.Success -> {
                        val now = currentUtcTimestamp()

                        // The variable is changed by the app itself, so its badge changes instantly
                        allGadgets = allGadgets.map {
                            if (it.id == gadget.id) {
                                it.copy(isAiEnabled = enable, aiEnabledAt = now, aiTimeAgo = null)
                            } else {
                                it
                            }
                        }

                        applyCurrentFilter()
                        _status.value = ApiStatus.DONE

                        if (silent) {
                            _aiToggledSilently.value = true
                        }
                    }

                    is ApiResult.Error -> {
                        handleError(result, "Changing AI enablement failed")
                    }
                }
            }
            catch (e: Exception) {
                _status.value = ApiStatus.DONE
                _eventTransError.value = R.string.Error_Transaction_Failed
                Log.e("SiteDetailsViewModel", "Changing AI enablement failed with exception", e)
            }
        }
    }

    fun onAiToggledSilentlyHandled() {
        _aiToggledSilently.value = null
    }

    private fun handleError(result: ApiResult.Error, logMessage: String) {
        Log.e("SiteDetailsViewModel", "$logMessage: ${result.devMessage}")

        if (result.userMessageKey == R.string.Error_Internet_Connection) {
            _status.value = ApiStatus.ERROR
        }
        else {
            _status.value = ApiStatus.DONE
        }

        if (!result.userMessageString.isNullOrBlank()) {
            _errorServerMessage.value = result.userMessageString
            _errorServerMessageRes.value = null
        }
        else {
            _errorServerMessageRes.value = result.userMessageKey
            _errorServerMessage.value = null
        }
    }

    private fun currentUtcTimestamp(): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        formatter.timeZone = TimeZone.getTimeZone("UTC")
        return formatter.format(Date())
    }

    fun onStatusIconClicked(@StringRes resId: Int?, date: String?) {
        if (resId != null && !date.isNullOrBlank()) {
            _showStatusDetails.value = Pair(resId, date)
        }
    }

    fun onStatusDetailsShown() {
        _showStatusDetails.value = null
    }

    fun onGpsClicked(gadget: GadgetCardUi) {
        _status.value = ApiStatus.LOADING

        if (gadget.canOpenMap) {
            _navigateToMap.value = SetLocationNav(
                gadgetId = gadget.id,
                gadgetName = gadget.name,
                gps = gadget.gps
            )
        }
        else {
            _navigateToSetLocation.value =
                SetLocationNav(
                    gadgetId = gadget.id,
                    gadgetName = gadget.name,
                    gps = null
                )
        }
    }

    fun onGpsLongPressed(gadget: GadgetCardUi): Boolean {
        _status.value = ApiStatus.LOADING

        _navigateToSetLocation.value =
            SetLocationNav(
                gadgetId = gadget.id,
                gadgetName = gadget.name,
                gps = gadget.gps
            )
        return true
    }

    fun onMapNavigated() {
        _navigateToMap.value = null
    }

    fun onSetGpsNavigated() {
        _navigateToSetLocation.value = null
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

        val variableIds = gadgetIdByVariableId.keys.toList()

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
                Log.e("SiteDetailsViewModel", "Variable events connection failed", error)
            }
        )
    }

    private fun applyVariableUpdateEvent(event: VariableUpdateEvent) {
        val gadgetId = gadgetIdByVariableId[event.variableId] ?: return

        allGadgets = allGadgets.map { gadget ->
            if (gadget.id != gadgetId) return@map gadget

            when (event.variableName) {
                "isOnline" -> gadget.copy(
                    isOnline = event.booleanValue,
                    onlineAt = if (event.booleanValue) event.updatedAt else null,
                    offlineAt = if (!event.booleanValue) event.updatedAt else null,
                    onlineTimeAgo = if (event.booleanValue) "Online now" else null,
                    offlineTimeAgo = if (!event.booleanValue) "Offline now" else null
                )

                "batteryLevel" -> gadget.copy(
                    batteryLevel = event.intValue
                )

                else -> gadget
            }
        }

        applyCurrentFilter()
    }

    override fun onCleared() {
        variableEventsClient.disconnect()
        super.onCleared()
    }
}