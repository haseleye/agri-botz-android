package com.example.agribotz.app.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.example.agribotz.R
import com.example.agribotz.app.util.acknowledgeAction
import com.example.agribotz.app.domain.ApiStatus
import com.example.agribotz.app.util.PreferencesManager
import com.example.agribotz.app.viewmodels.home.GadgetManagerViewModel
import com.example.agribotz.app.viewmodels.home.GadgetManagerViewModelFactory
import com.example.agribotz.databinding.FragmentGadgetManagerBinding
import com.google.android.material.snackbar.Snackbar
import androidx.navigation.fragment.findNavController

class GadgetManagerFragment : Fragment() {

    private companion object {
        const val EDIT_SCHEDULE_RESULT_KEY = "edit_schedule_result"
    }

    private var _binding: FragmentGadgetManagerBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: GadgetManagerViewModel

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentGadgetManagerBinding.inflate(inflater, container, false)
        binding.lifecycleOwner = viewLifecycleOwner

        val app = requireActivity().application
        val prefManager = PreferencesManager(app)
        val gadgetId = GadgetManagerFragmentArgs.fromBundle(requireArguments()).gadgetId

        val factory = GadgetManagerViewModelFactory(
            prefManager = prefManager,
            gadgetId = gadgetId
        )

        viewModel = ViewModelProvider(this, factory)[GadgetManagerViewModel::class.java]
        binding.viewModel = viewModel

        setupToolbar()
        setupSwipeRefresh()
        setupObservers()
        setupDefaultTab()

        return binding.root
    }

    private fun setupToolbar() {
        binding.gadgetManagerToolbar.setNavigationOnClickListener {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun setupSwipeRefresh() {
        binding.swipeRefresh.setOnRefreshListener {
            viewModel.onLoad()
        }

        viewModel.apiStatus.observe(viewLifecycleOwner) { status ->
            binding.swipeRefresh.isRefreshing = status == ApiStatus.LOADING
        }
    }

    private fun setupObservers() {
        observeApiStatus()
        observeServerErrors()
        observeStatusDetails()
        observeTransactionError()
        observeRenameDialog()
        observeEditGadgetResult()
        observeNavigateToMap()
        observeNavigateToSetLocation()
        observeEditSchedule()
        observeEditScheduleResult()
        observeEditSensorSchedule()
        observeEditGmt()
        observeEditGmtResult()
        observeDeleteScheduleConfirmation()
        observeDeleteSensorScheduleConfirmation()
        observeAiToggle()
    }

    private fun observeApiStatus() {
        viewModel.apiStatus.observe(viewLifecycleOwner) { status ->
            // Keep SwipeRefresh spinner fully synchronized with loading state
            binding.swipeRefresh.isRefreshing = status == ApiStatus.LOADING

            if (status == ApiStatus.ERROR) {
                Snackbar.make(
                    binding.root,
                    getString(R.string.Error_Internet_Connection),
                    Snackbar.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun observeServerErrors() {
        viewModel.errorServerMessage.observe(viewLifecycleOwner) { msg ->
            if (!msg.isNullOrBlank()) {
                Snackbar.make(binding.root, msg, Snackbar.LENGTH_LONG).show()
            }
        }

        viewModel.errorServerMessageRes.observe(viewLifecycleOwner) { resId ->
            if (resId != null && resId != 0) {
                Snackbar.make(binding.root, getString(resId), Snackbar.LENGTH_LONG).show()
            }
        }
    }

    private fun observeStatusDetails() {
        viewModel.showStatusDetails.observe(viewLifecycleOwner) { payload ->
            payload?.let { (statusResId, statusDate) ->
                val message = try {
                    getString(statusResId, statusDate)
                } catch (_: Exception) {
                    statusDate
                }

                AlertDialog.Builder(requireContext())
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()

                viewModel.onStatusDetailsShown()
            }
        }
    }

    private fun observeTransactionError() {
        viewModel.eventTransError.observe(viewLifecycleOwner) { resId ->
            if (resId != null && resId != 0) {
                Snackbar.make(binding.root, getString(resId), Snackbar.LENGTH_LONG).show()
                viewModel.onTransErrorCompleted()
            }
        }
    }

    private fun observeRenameDialog() {
        viewModel.openRenameDialog.observe(viewLifecycleOwner) { gadget ->
            gadget?.let {
                showEditGadgetDialog(it)
                viewModel.onRenameDialogConsumed()
            }
        }
    }

    private fun observeEditSchedule() {
        viewModel.openEditScheduleDialog.observe(viewLifecycleOwner) { index ->
            if (index == null) return@observe

            val schedule = viewModel.schedules.value?.getOrNull(index)
            val variableId = viewModel.scheduleVars.getOrNull(index)?._id
            if (schedule != null) {
                openEditScheduleDialog(index, schedule, variableId)
            }

            viewModel.onEditScheduleDialogConsumed()
        }
    }

    private fun observeEditSensorSchedule() {
        viewModel.openEditSensorScheduleDialog.observe(viewLifecycleOwner) { index ->
            if (index == null) return@observe

            val schedule = viewModel.sensorSchedules.value?.getOrNull(index)
            val variableId = viewModel.sensorScheduleVars.getOrNull(index)?._id
            if (schedule != null) {
                openEditScheduleDialog(index, schedule, variableId, isSensorSchedule = true)
            }

            viewModel.onEditSensorScheduleDialogConsumed()
        }
    }

    private fun openEditScheduleDialog(
        scheduleIndex: Int,
        schedule: ScheduleUi,
        variableId: String?,
        isSensorSchedule: Boolean = false
    ) {
        val dialog = EditScheduleDialogFragment().apply {
            arguments = Bundle().apply {
                putInt("scheduleIndex", scheduleIndex)
                putParcelable("schedule", schedule)
                putString("variableId", variableId)
                putString("currentGmt", viewModel.gmtText.value)
                putBoolean("isSensorSchedule", isSensorSchedule)
            }
        }
        dialog.show(childFragmentManager, "edit_schedule_dialog")
    }

    private fun setupDefaultTab() {
        binding.gadgetTabs.getTabAt(2)?.select()   // Settings
    }

    private fun showEditGadgetDialog(gadget: GadgetCardUi) {
        EditGadgetDialogFragment.newInstance(gadget)
            .show(childFragmentManager, "edit_gadget_dialog")
    }

    private fun observeEditGadgetResult() {
        childFragmentManager.setFragmentResultListener(
            EditGadgetDialogFragment.RESULT_KEY,
            viewLifecycleOwner
        ) { _, result ->
            when (result.getString(EditGadgetDialogFragment.RESULT_ACTION)) {
                EditGadgetDialogFragment.ACTION_RENAME -> {
                    val newName = result.getString(EditGadgetDialogFragment.RESULT_NAME).orEmpty()
                    viewModel.renameGadget(newName)
                }

                EditGadgetDialogFragment.ACTION_UPDATE_CROP -> {
                    val cropName = result.getString(EditGadgetDialogFragment.RESULT_CROP_NAME).orEmpty()
                    val growthStage = result.getInt(EditGadgetDialogFragment.RESULT_GROWTH_STAGE)
                    viewModel.updateGadgetCrop(cropName, growthStage)
                }
            }
        }
    }

    private fun observeNavigateToMap() {
        viewModel.navigateToMap.observe(viewLifecycleOwner) { locationNav ->
            locationNav?.let {
                val lat = it.gps?.lat
                val lng = it.gps?.long

                if (lat != null && lng != null) {
                    val bundle = Bundle().apply {
                        putFloat("lat", lat.toFloat())
                        putFloat("lng", lng.toFloat())
                        putString("gadgetName", it.gadgetName)
                    }

                    findNavController().navigate(
                        R.id.action_gadgetManagerFragment_to_gadgetLocationFragment,
                        bundle
                    )

                    viewModel.onMapNavigated()
                } else {
                    // Safety fallback (should rarely happen because click checks canOpenMap)
                    val fallback = Bundle().apply {
                        putString("gadgetId", it.gadgetId)
                        putString("gadgetName", it.gadgetName)
                    }
                    findNavController().navigate(
                        R.id.action_gadgetManagerFragment_to_setGadgetLocationFragment,
                        fallback
                    )
                    viewModel.onMapNavigated()
                }
            }
        }
    }

    private fun observeNavigateToSetLocation() {
        viewModel.navigateToSetLocation.observe(viewLifecycleOwner) { nav ->
            nav?.let {
                val bundle = Bundle().apply {
                    putString("gadgetId", it.gadgetId)
                    putString("gadgetName", it.gadgetName)

                    it.gps?.let { gps ->
                        gps.lat?.let { lat -> putFloat("gadgetLat", lat.toFloat()) }
                        gps.long?.let { lng -> putFloat("gadgetLng", lng.toFloat()) }
                    }
                }

                findNavController().navigate(
                    R.id.action_gadgetManagerFragment_to_setGadgetLocationFragment,
                    bundle
                )

                viewModel.onSetGpsNavigated()
            }
        }
    }

    private fun observeEditScheduleResult() {
        childFragmentManager.setFragmentResultListener(
            EDIT_SCHEDULE_RESULT_KEY,
            viewLifecycleOwner
        ) { _, _ ->
            viewModel.onLoad()
        }
    }

    private fun observeEditGmt() {
        viewModel.openEditGmtDialog.observe(viewLifecycleOwner) { payload ->
            payload?.let { (variableId, currentGmt) ->
                openEditGmtDialog(variableId, currentGmt)
                viewModel.onEditGmtDialogConsumed()
            }
        }
    }

    private fun openEditGmtDialog(variableId: String, currentGmt: String) {
        val dialog = EditGmtDialogFragment().apply {
            arguments = Bundle().apply {
                putString("variableId", variableId)
                putString("currentGmt", currentGmt)
            }
        }
        dialog.show(childFragmentManager, "edit_gmt_dialog")
    }

    private fun observeEditGmtResult() {
        childFragmentManager.setFragmentResultListener(
            "edit_gmt_result",
            viewLifecycleOwner
        ) { _, _ ->
            viewModel.onLoad()
        }
    }

    private fun observeAiToggle() {
        viewModel.aiToggledSilently.observe(viewLifecycleOwner) { toggled ->
            if (toggled == true) {
                requireContext().acknowledgeAction()
                viewModel.onAiToggledSilentlyHandled()
            }
        }
        viewModel.showAiRequirement.observe(viewLifecycleOwner) { resId ->
            resId?.let {
                AlertDialog.Builder(requireContext())
                    .setMessage(getString(it))
                    .setPositiveButton(android.R.string.ok, null)
                    .show()

                viewModel.onAiRequirementShown()
            }
        }

        viewModel.confirmAiToggle.observe(viewLifecycleOwner) { gadget ->
            gadget?.let {
                AlertDialog.Builder(requireContext())
                    .setMessage(getString(if (it.isAiEnabled) R.string.Disable_AI else R.string.Enable_AI))
                    .setPositiveButton(R.string.Yes) { _, _ ->
                        viewModel.onAiToggleConfirmed()
                    }
                    .setNegativeButton(R.string.No, null)
                    .show()

                viewModel.onAiConfirmationShown()
            }
        }
    }

    private fun observeDeleteScheduleConfirmation() {
        viewModel.confirmDeleteScheduleDialog.observe(viewLifecycleOwner) { index ->
            if (index == null) return@observe

            AlertDialog.Builder(requireContext())
                .setMessage(getString(R.string.Delete_Schedule_Confirmation))
                .setPositiveButton(R.string.Yes) { _, _ ->
                    viewModel.deleteSchedule(index)
                }
                .setNegativeButton(R.string.No, null)
                .show()

            viewModel.onDeleteScheduleDialogConsumed()
        }
    }

    private fun observeDeleteSensorScheduleConfirmation() {
        viewModel.confirmDeleteSensorScheduleDialog.observe(viewLifecycleOwner) { index ->
            if (index == null) return@observe

            AlertDialog.Builder(requireContext())
                .setMessage(getString(R.string.Delete_Schedule_Confirmation))
                .setPositiveButton(R.string.Yes) { _, _ ->
                    viewModel.deleteSensorSchedule(index)
                }
                .setNegativeButton(R.string.No, null)
                .show()

            viewModel.onDeleteSensorScheduleDialogConsumed()
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.startVariableEvents()
        viewModel.startTimeTicker()
    }

    override fun onStop() {
        viewModel.stopVariableEvents()
        viewModel.stopTimeTicker()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        viewModel.onLoad()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
