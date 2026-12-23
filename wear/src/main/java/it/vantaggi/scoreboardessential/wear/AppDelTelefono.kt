package it.vantaggi.scoreboardessential.wear

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.wear.remote.interactions.RemoteActivityHelper
import it.vantaggi.scoreboardessential.shared.communication.PresenzaAppTelefono

/**
 * Dove si installa l'app del telefono, quando manca ([PresenzaAppTelefono]).
 *
 * Dallo store l'orologio si installa anche da solo. Senza l'app sul telefono resta "Scollegato" per
 * sempre, e niente sul polso diceva perche'.
 */
object AppDelTelefono {
    private const val TAG = "AppDelTelefono"

    /** L'id della versione pubblicata: solo lei ha una pagina sul negozio. */
    internal const val ID_PUBBLICATO = "it.vantaggi.tabellone"

    /**
     * La versione personale ha un altro id: sullo store non c'e', e quella pubblica non parlerebbe con lei.
     * La' l'invito a installare non si mostra.
     */
    internal fun eSulNegozio(packageName: String): Boolean = packageName == ID_PUBBLICATO

    internal fun paginaDelNegozio(context: Context): Intent =
        Intent(Intent.ACTION_VIEW)
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setData(Uri.parse("market://details?id=${context.packageName}"))

    /** Apre la pagina di Google Play SUL TELEFONO; [esito] torna sul thread principale. */
    fun apriIlNegozio(
        context: Context,
        esito: (Boolean) -> Unit,
    ) {
        val richiesta = RemoteActivityHelper(context).startRemoteActivity(paginaDelNegozio(context))
        richiesta.addListener(
            {
                val riuscita =
                    try {
                        richiesta.get()
                        true
                    } catch (e: Exception) {
                        Log.w(TAG, "Pagina di Google Play non aperta sul telefono", e)
                        false
                    }
                esito(riuscita)
            },
            ContextCompat.getMainExecutor(context),
        )
    }
}
