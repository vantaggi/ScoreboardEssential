package it.vantaggi.scoreboardessential

import android.content.Context
import androidx.core.content.edit

/**
 * Le sequenze dei tocchi dal vivo gia' presi in carico, per orologio.
 *
 * Il polso rimette in coda un tocco consegnato di cui non ha visto la conferma: puo' essersi perso, ma
 * puo' anche essere arrivato e aver tardato solo lo stato. L'arretrato porta la sequenza di ogni tocco, e
 * qui si riconoscono quelli gia' contati. Non basta l'ultima sequenza vista: il tocco 3 puo' essere
 * andato perso e il 4 arrivato.
 *
 * Su disco, perche' il processo del telefono puo' morire fra il tocco e l'arretrato. Si confronta per
 * uguaglianza e non per ordine: un orologio con l'ora rimessa indietro non si vede scartare niente.
 */
class SequenzeViste(
    context: Context,
) {
    private companion object {
        const val PREFS = "sequenze_dal_polso_viste"
        const val SEP = ","

        /** Un tocco resta in dubbio pochi secondi prima di andare in coda: le ultime bastano largamente. */
        const val MASSIMO = 200
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun segna(
        nodo: String,
        seq: Long,
    ) {
        val nuove = (leggi(nodo) + seq).takeLast(MASSIMO)
        prefs.edit { putString(nodo, nuove.joinToString(SEP)) }
    }

    fun di(nodo: String): Set<Long> = leggi(nodo).toSet()

    private fun leggi(nodo: String): List<Long> =
        prefs
            .getString(nodo, "")
            .orEmpty()
            .split(SEP)
            .mapNotNull { it.toLongOrNull() }
}
