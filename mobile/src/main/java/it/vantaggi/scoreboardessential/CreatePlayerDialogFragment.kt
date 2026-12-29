package it.vantaggi.scoreboardessential

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import it.vantaggi.scoreboardessential.ui.restaSopraLaTastiera
import it.vantaggi.scoreboardessential.utils.RoleUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class CreatePlayerDialogFragment : DialogFragment() {
    private val viewModel: PlayersManagementViewModel by activityViewModels()
    private var selectedRoleIds: List<Int> = emptyList()
    private lateinit var selectedRolesTextView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // La rotazione ricrea il dialogo: la scelta dei ruoli gia' fatta resta.
        savedInstanceState?.getIntArray(STATO_RUOLI)?.let { selectedRoleIds = it.toList() }
        // Un risultato e non un ascoltatore: il dialogo dei ruoli ricreato dalla rotazione lo perdeva.
        parentFragmentManager.setFragmentResultListener(RoleSelectionDialogFragment.RISULTATO, this) { _, risultato ->
            selectedRoleIds = risultato.getIntArray(RoleSelectionDialogFragment.RUOLI)?.toList().orEmpty()
            updateSelectedRolesText()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putIntArray(STATO_RUOLI, selectedRoleIds.toIntArray())
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val inflater = requireActivity().layoutInflater
        val view = inflater.inflate(R.layout.dialog_create_player, null)

        val selectRolesButton = view.findViewById<Button>(R.id.select_roles_button)
        selectedRolesTextView = view.findViewById(R.id.selected_roles_textview)
        updateSelectedRolesText()

        selectRolesButton.setOnClickListener {
            RoleSelectionDialogFragment.newInstance(selectedRoleIds).show(parentFragmentManager, "RoleSelectionDialog")
        }

        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.create_player_title)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
    }

    override fun onStart() {
        super.onStart()
        val dialogo = dialog as? AlertDialog ?: return
        dialogo.restaSopraLaTastiera(requireActivity())
        val nome = dialogo.findViewById<TextInputEditText>(R.id.player_name_input) ?: return
        val campo = dialogo.findViewById<TextInputLayout>(R.id.player_name_layout) ?: return
        nome.doAfterTextChanged { campo.error = null }
        // Un nome che non va non chiude il dialogo: lo dice sotto il campo e tiene quello che c'e', come Modifica
        // giocatore e l'ospite della serata. Prima il dialogo si chiudeva con un avviso e nome e ruoli si perdevano.
        dialogo.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val playerName = NomeGiocatore.pulito(nome.text?.toString().orEmpty())
            val errore = NomeGiocatore.errore(requireContext(), playerName)
            if (errore != null) {
                campo.error = errore
            } else {
                viewModel.createPlayer(playerName, selectedRoleIds)
                Toast.makeText(context, getString(R.string.player_created, playerName), Toast.LENGTH_SHORT).show()
                dismiss()
            }
        }
    }

    private fun updateSelectedRolesText() {
        if (selectedRoleIds.isEmpty()) {
            selectedRolesTextView.setText(R.string.no_roles_selected)
            return
        }
        lifecycleScope.launch {
            // allRoles parte vuoto e arriva dopo: appena ricreato il dialogo il primo valore non ha i ruoli.
            val scelti = viewModel.allRoles.first { it.isNotEmpty() }.filter { it.roleId in selectedRoleIds }
            selectedRolesTextView.text = scelti.joinToString(", ") { RoleUtils.nome(selectedRolesTextView.context, it.name) }
        }
    }

    private companion object {
        const val STATO_RUOLI = "ruoli_scelti"
    }
}
