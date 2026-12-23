package it.vantaggi.scoreboardessential

import android.app.Dialog
import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import it.vantaggi.scoreboardessential.core.EtichettaSquadra
import it.vantaggi.scoreboardessential.ui.TavolozzaDiSquadra
import it.vantaggi.scoreboardessential.ui.apriLaRuota
import it.vantaggi.scoreboardessential.ui.mostraIlFoglio
import kotlinx.coroutines.launch

class TeamNameDialogFragment : DialogFragment() {
    private val viewModel: MainViewModel by lazy { (requireActivity().application as ScoreboardEssentialApplication).motore() }

    /** Il colore in mostra: si salva solo con «Salva». */
    private var coloreScelto = 0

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

        val app = requireActivity().application as ScoreboardEssentialApplication
        val colori = listOf(viewModel.team1Color.value, viewModel.team2Color.value)
        val partenza =
            colori[teamNumber - 1] ?: requireContext().getColor(if (teamNumber == 1) R.color.team_side_1 else R.color.team_side_2)
        coloreScelto = savedInstanceState?.getInt(STATO_COLORE) ?: partenza
        val tavolozza = dialogView.findViewById<TavolozzaDiSquadra>(R.id.tavolozza)

        fun nomeScritto() = EtichettaSquadra.mostrato(editText.text.toString().trim(), predefinito)

        fun mostra() {
            dialogView.mostraIlFoglio(nomeScritto(), coloreScelto, teamNumber)
            tavolozza.mostra(teamNumber, coloreScelto, altro = colori[2 - teamNumber])
        }
        tavolozza.quandoSiSceglie {
            coloreScelto = it
            mostra()
        }
        editText.doAfterTextChanged { dialogView.mostraIlFoglio(nomeScritto(), coloreScelto, teamNumber) }
        dialogView.findViewById<View>(R.id.team_color_other_button).setOnClickListener {
            requireContext().apriLaRuota(teamNumber, nomeScritto(), coloreScelto) {
                coloreScelto = it
                mostra()
            }
        }
        mostra()

        for (i in 0 until suggestionsChipGroup.childCount) {
            val chip = suggestionsChipGroup.getChildAt(i) as? Chip
            chip?.setOnClickListener {
                editText.setText(chip.text.toString())
                editText.setSelection(editText.text?.length ?: 0)
            }
        }

        return MaterialAlertDialogBuilder(requireContext())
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
                // Il colore si scrive nelle impostazioni, come da li': la partita e l'orologio lo prendono dalla stessa fonte.
                if (coloreScelto != partenza) {
                    requireActivity().lifecycleScope.launch {
                        val impostazioni = app.matchSettingsRepository
                        if (teamNumber == 1) impostazioni.setTeam1Color(coloreScelto) else impostazioni.setTeam2Color(coloreScelto)
                    }
                }
            }.setNegativeButton(R.string.cancel, null)
            .create()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATO_COLORE, coloreScelto)
    }

    companion object {
        private const val STATO_COLORE = "colore_scelto"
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
