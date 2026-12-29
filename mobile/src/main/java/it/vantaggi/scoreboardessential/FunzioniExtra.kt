package it.vantaggi.scoreboardessential

import androidx.annotation.VisibleForTesting

/**
 * Le funzioni che la prima versione di Google Play non ha: Serata, Statistiche, report PDF e, nella Cronaca,
 * andamento, servizio e momenti chiave. Arriveranno a pagamento con un aggiornamento (Cioti, 23 dicembre 2026).
 * Il file della partita ("Esporta partita") invece c'e' in ogni versione, gratis (Cioti, 29 dicembre 2026).
 *
 * Un punto solo: chi mostra o esegue una di queste funzioni chiede qui, e lo sblocco cambiera' solo questa risposta.
 * Il pacchetto per Google Play (-Pplay) le ha spente, ogni altra build accese.
 */
object FunzioniExtra {
    var attive: Boolean = BuildConfig.FUNZIONI_EXTRA
        @VisibleForTesting internal set
}
