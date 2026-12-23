package it.vantaggi.scoreboardessential

import android.content.Context

/** Il nome di un giocatore, con le stesse regole dove si crea e dove si modifica. */
object NomeGiocatore {
    const val LUNGHEZZA_MASSIMA = 30

    /** Senza spazi ai lati e con uno solo fra le parole. */
    fun pulito(testo: String): String = testo.trim().replace("\\s+".toRegex(), " ")

    /** L'errore da mostrare sotto il campo, o null se il nome [pulito] va bene. */
    fun errore(
        context: Context,
        nome: String,
    ): String? =
        when {
            nome.isEmpty() -> context.getString(R.string.player_name_empty)
            nome.length > LUNGHEZZA_MASSIMA -> context.getString(R.string.player_name_too_long, LUNGHEZZA_MASSIMA)
            else -> null
        }
}
