package it.vantaggi.scoreboardessential

import android.app.Dialog
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class RoleSelectionDialogFragment : DialogFragment() {
    private val viewModel: PlayersManagementViewModel by activityViewModels()
    private lateinit var rolesRecyclerView: RecyclerView
    private lateinit var roleAdapter: RoleSelectionAdapter

    /** Le scelte di adesso: quelle con cui si e' aperto, o quelle a meta' prima di una rotazione. */
    private var initialSelectedRoleIds: List<Int> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initialSelectedRoleIds = (savedInstanceState ?: arguments)?.getIntArray(RUOLI)?.toList().orEmpty()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Coi ruoli non ancora arrivati la lista e' vuota: valgono le scelte di partenza.
        val scelti = if (roleAdapter.itemCount > 0) roleAdapter.getSelectedRoleIds() else initialSelectedRoleIds
        outState.putIntArray(RUOLI, scelti.toIntArray())
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val inflater = requireActivity().layoutInflater
        val view = inflater.inflate(R.layout.dialog_role_selection, null)

        rolesRecyclerView = view.findViewById(R.id.roles_recycler_view)
        setupRecyclerView()
        observeRoles()

        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.select_roles_title)
            .setView(view)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                parentFragmentManager.setFragmentResult(RISULTATO, bundleOf(RUOLI to roleAdapter.getSelectedRoleIds().toIntArray()))
            }.setNegativeButton(R.string.cancel, null)
            .create()
    }

    private fun setupRecyclerView() {
        // No immediate action needed on selection
        roleAdapter = RoleSelectionAdapter { _, _ -> }
        rolesRecyclerView.adapter = roleAdapter
        rolesRecyclerView.layoutManager = LinearLayoutManager(requireContext())
    }

    private fun observeRoles() {
        lifecycleScope.launch {
            // Aspetta che i ruoli siano caricati prima di mostrarli
            viewModel.allRoles.collect { roles ->
                if (roles.isNotEmpty()) {
                    roleAdapter.submitList(roles, initialSelectedRoleIds)
                }
            }
        }
    }

    companion object {
        /** La chiave del risultato, e dentro il risultato gli id dei ruoli scelti. */
        const val RISULTATO = "ruoli_del_giocatore"
        const val RUOLI = "ruoli"

        fun newInstance(selectedIds: List<Int> = emptyList()): RoleSelectionDialogFragment =
            RoleSelectionDialogFragment().apply {
                arguments = bundleOf(RUOLI to selectedIds.toIntArray())
            }
    }
}
