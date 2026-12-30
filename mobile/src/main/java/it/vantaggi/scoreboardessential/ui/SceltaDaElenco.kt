package it.vantaggi.scoreboardessential.ui

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ListAdapter
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import it.vantaggi.scoreboardessential.R

/**
 * Il foglio di una riga delle Impostazioni: le scelte una sotto l'altra, la spunta su quella in uso.
 * Toccarne una la sceglie e chiude; Annulla chiude senza scegliere.
 */
fun Context.scegliDaElenco(
    titolo: String,
    voci: List<CharSequence>,
    corrente: Int,
    allaScelta: (Int) -> Unit,
) {
    val dialogo =
        MaterialAlertDialogBuilder(this)
            .setTitle(titolo)
            .setSingleChoiceItems(voci.toTypedArray(), corrente) { dialogo, posizione ->
                dialogo.dismiss()
                allaScelta(posizione)
            }.setNegativeButton(getString(R.string.cancel), null)
            .create()
    // Solo da qui l'elenco ha le sue voci.
    dialogo.create()
    dialogo.listView.adapter = VociMisurateColPallino(dialogo.listView.adapter)
    if (corrente >= 0) {
        dialogo.listView.setItemChecked(corrente, true)
        dialogo.listView.setSelection(corrente)
    }
    dialogo.show()
}

/**
 * L'elenco misura le voci prima di appenderle, quando il pallino (drawableStart) non e' ancora risolto e non conta: una
 * voce che col pallino va a capo prendeva una riga in meno e l'elenco si apriva gia' scorso. La direzione detta qui lo
 * risolve subito.
 */
private class VociMisurateColPallino(
    private val voci: ListAdapter,
) : ListAdapter by voci {
    override fun getView(
        posizione: Int,
        riciclata: View?,
        elenco: ViewGroup,
    ): View = voci.getView(posizione, riciclata, elenco).apply { layoutDirection = View.LAYOUT_DIRECTION_LOCALE }
}
