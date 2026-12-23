package it.vantaggi.scoreboardessential

import android.app.Dialog
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import it.vantaggi.scoreboardessential.core.EtichettaSquadra

class TeamNameDialogFragment : DialogFragment() {
    private val viewModel: MainViewModel by lazy { (requireActivity().application as ScoreboardEssentialApplication).motore() }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val teamNumber = requireArguments().getInt(ARG_TEAM_NUMBER)
        val currentName = requireArguments().getString(ARG_CURRENT_NAME) ?: ""

        val dialogView = requireActivity().layoutInflater.inflate(R.layout.dialog_team_name, null)
        val editText = dialogView.findViewById<TextInputEditText>(R.id.team_name_input)
        val suggestionsChipGroup = dialogView.findViewById<ChipGroup>(R.id.suggestions_chips)

        // Il predefinito nei dati e' "TEAM 1": a schermo e' il predefinito della lingua, come in partita.
        val predefinito = getString(if (teamNumber == 1) R.string.label_team_1 else R.string.label_team_2)
        editText.setText(EtichettaSquadra.mostrato(currentName, predefinito))
        editText.selectAll()

        for (i in 0 until suggestionsChipGroup.childCount) {
            val chip = suggestionsChipGroup.getChildAt(i) as? Chip
            chip?.setOnClickListener {
                editText.setText(chip.text.toString())
                editText.setSelection(editText.text?.length ?: 0)
            }
        }

        return MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_App_MaterialAlertDialog)
            .setTitle(getString(R.string.team_name_dialog_title, teamNumber))
            .setView(dialogView)
            .setPositiveButton(R.string.save) { _, _ ->
                val newName = editText.text.toString().trim()
                if (newName.isNotEmpty()) {
                    if (teamNumber == 1) {
                        viewModel.setTeam1Name(newName)
                    } else {
                        viewModel.setTeam2Name(newName)
                    }
                }
            }.setNegativeButton(R.string.cancel, null)
            .create()
    }

    companion object {
        const val TAG = "TeamNameDialogFragment"
        private const val ARG_TEAM_NUMBER = "team_number"
        private const val ARG_CURRENT_NAME = "current_name"

        fun newInstance(
            teamNumber: Int,
            currentName: String,
        ): TeamNameDialogFragment =
            TeamNameDialogFragment().apply {
                arguments =
                    bundleOf(
                        ARG_TEAM_NUMBER to teamNumber,
                        ARG_CURRENT_NAME to currentName,
                    )
            }
    }
}
