package it.vantaggi.scoreboardessential.wear

import android.app.AlarmManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Sveglia l'orologio alla fine del conto del portiere.
 *
 * Il conto a schermo vive su un Handler, che si ferma quando il processore dorme: a polso abbassato la
 * vibrazione arrivava al risveglio dopo, anche minuti piu' tardi. Una sveglia di sistema sola, alla
 * fine, costa meno di un wake lock tenuto per tutto il conto.
 */
interface SvegliaDelPortiere {
    /** Una sola alla volta: puntarla di nuovo sostituisce la precedente. */
    fun punta(
        fraMillis: Long,
        suona: () -> Unit,
    )

    fun annulla()
}

/**
 * Con un [AlarmManager.OnAlarmListener] la sveglia esatta non chiede SCHEDULE_EXACT_ALARM. Vale finche'
 * il processo c'e', e durante la partita lo tiene vivo [PartitaInCorsoServizio].
 */
class SvegliaDiSistema(
    context: Context,
) : SvegliaDelPortiere {
    private val gestore by lazy { ContextCompat.getSystemService(context, AlarmManager::class.java) }
    private var ascolto: AlarmManager.OnAlarmListener? = null

    override fun punta(
        fraMillis: Long,
        suona: () -> Unit,
    ) {
        annulla()
        val nuovo =
            AlarmManager.OnAlarmListener {
                ascolto = null
                suona()
            }
        ascolto = nuovo
        val quando = SystemClock.elapsedRealtime() + fraMillis
        val filo = Handler(Looper.getMainLooper())
        try {
            gestore?.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, quando, ETICHETTA, nuovo, filo)
        } catch (e: SecurityException) {
            // La documentazione la esclude per un OnAlarmListener; se un produttore la lancia lo stesso,
            // meglio una sveglia che puo' tardare che la partita chiusa da un errore.
            Log.w(ETICHETTA, "Sveglia esatta rifiutata, uso quella non esatta", e)
            gestore?.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, quando, ETICHETTA, nuovo, filo)
        }
    }

    override fun annulla() {
        ascolto?.let { gestore?.cancel(it) }
        ascolto = null
    }

    private companion object {
        const val ETICHETTA = "ScoreboardEssential:portiere"
    }
}
