package it.vantaggi.scoreboardessential

import android.view.View
import android.widget.ImageView
import android.widget.TextView

/** Ogni quanto il telefono ricontrolla l'orologio a schermo davanti: lo stesso passo dell'orologio. */
internal const val INTERVALLO_VERIFICA_OROLOGIO_MS = 15_000L

/** Oltre, i servizi Google non rispondono: la richiesta si chiude, come sull'orologio. */
internal const val TIMEOUT_VERIFICA_OROLOGIO_MS = 2_500L

/**
 * L'icona dell'orologio in partita. La spunta dice "collegato" e non solo "non scollegato"; con dei punti
 * rifiutati c'e' il badge rosso, e la spunta accanto direbbe che va tutto bene.
 */
internal fun iconaDellOrologio(
    collegato: Boolean,
    rifiutato: Boolean,
): Int =
    when {
        !collegato -> R.drawable.ic_watch_off
        rifiutato -> R.drawable.ic_watch
        else -> R.drawable.ic_watch_check
    }

/**
 * Lo stato dell'orologio nella testata del foglio Partita ([riga], fra il titolo e Chiudi). TalkBack legge la
 * frase intera, anche quando la parola non entra e resta solo l'icona.
 */
internal fun mostraLoStatoDellOrologio(
    riga: View,
    collegato: Boolean,
) {
    val icona = riga.findViewById<ImageView>(R.id.watch_status_icon)
    val parola = riga.findViewById<TextView>(R.id.watch_status_text)
    icona.setImageResource(iconaDellOrologio(collegato, rifiutato = false))
    parola.setText(if (collegato) R.string.watch_status_connected else R.string.watch_status_disconnected)
    riga.contentDescription =
        riga.context.getString(if (collegato) R.string.wear_connected_tooltip else R.string.wear_disconnected_tooltip)
}
