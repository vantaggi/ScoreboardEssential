package it.vantaggi.scoreboardessential

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import it.vantaggi.scoreboardessential.shared.communication.NodoLocale
import it.vantaggi.scoreboardessential.shared.communication.RitardoDelMessaggio
import it.vantaggi.scoreboardessential.shared.communication.WearConstants
import it.vantaggi.scoreboardessential.shared.utils.WearDataValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SimplifiedDataLayerListenerService : WearableListenerService() {
    companion object {
        private const val TAG = "SimplifiedDataService"
        const val ACTION_SCORE_UPDATE = "it.vantaggi.scoreboardessential.SCORE_UPDATE"
        const val ACTION_TIMER_UPDATE = "it.vantaggi.scoreboardessential.TIMER_UPDATE"
        const val ACTION_TEAM_NAMES_UPDATE = "it.vantaggi.scoreboardessential.TEAM_NAMES_UPDATE"
        const val ACTION_KEEPER_TIMER_UPDATE = "it.vantaggi.scoreboardessential.KEEPER_TIMER_UPDATE"
        const val ACTION_MATCH_STATE_UPDATE = "it.vantaggi.scoreboardessential.MATCH_STATE_UPDATE"
        const val ACTION_REQUEST_SYNC = "it.vantaggi.scoreboardessential.REQUEST_SYNC"
        const val ACTION_SCORER_SELECTED = "it.vantaggi.scoreboardessential.SCORER_SELECTED"
        const val ACTION_SCORE_INTENT = "it.vantaggi.scoreboardessential.SCORE_INTENT"
        const val ACTION_SPORT_INTENT = "it.vantaggi.scoreboardessential.SPORT_INTENT"
        const val ACTION_INTENT_BATCH = "it.vantaggi.scoreboardessential.INTENT_BATCH"
        const val ACTION_SERATA_INTENT = "it.vantaggi.scoreboardessential.SERATA_INTENT"
        const val ACTION_SETTING_INTENT = "it.vantaggi.scoreboardessential.SETTING_INTENT"

        /**
         * Ultima sequenza vista, PER NODO.
         *
         * Per nodo perche' due orologi accoppiati hanno contatori indipendenti: un contatore solo
         * farebbe scartare in blocco le intenzioni del secondo. Nel companion e non su un campo
         * d'istanza perche' il sistema distrugge e ricrea il service fra un messaggio e l'altro,
         * e a ogni ricreazione la memoria dell'ultima sequenza si azzererebbe.
         */
        private val lastSeqByNode = ConcurrentHashMap<String, Long>()

        /**
         * La sequenza, letta UNA volta e convertita secondo il tipo che c'e'.
         *
         * Il telefono e l'orologio sono due APK aggiornati in momenti diversi: la sequenza puo'
         * arrivare come Long o come Int. La lettura di prima, `getLong(k, getInt(k, 0).toLong())`,
         * valutava il default subito, quindi `getInt` girava su un Long a ogni messaggio e GMS
         * scriveva nel log una ClassCastException. Qui si guarda il valore e basta: Long com'e',
         * Int allargato, assente o altro 0 (che la guardia sulla sequenza scarta).
         */
        internal fun leggiSeq(dataMap: DataMap): Long = leggiLong(dataMap, WearConstants.KEY_SEQ)

        /** Come [leggiSeq] per ogni chiave numerica del filo (l'id del batch): Long, Int allargato, o 0. */
        internal fun leggiLong(
            dataMap: DataMap,
            chiave: String,
        ): Long =
            when (val valore = dataMap.get<Any>(chiave)) {
                is Long -> valore
                is Int -> valore.toLong()
                else -> 0L
            }

        /** L'arretrato senza le voci la cui sequenza (quarto campo) e' fra le [viste]. Una voce senza sequenza resta. */
        internal fun senzaGiaVisti(
            batch: String,
            viste: Set<Long>,
        ): String =
            batch
                .split(WearConstants.BATCH_SEPARATOR)
                .filter { voce ->
                    val seq = voce.split(WearConstants.BATCH_FIELD_SEPARATOR).getOrNull(3)?.toLongOrNull()
                    seq == null || seq !in viste
                }.joinToString(WearConstants.BATCH_SEPARATOR)

        /** Il nodo che ha mandato l'arretrato: il ViewModel ci tiene l'ultimo id applicato (L5). */
        const val EXTRA_NODE_ID = "node_id"

        /** Quanto si aspetta che il motore nasca sul thread principale prima di cadere sulla custodia. */
        private const val ATTESA_MOTORE_MS = 4_000L

        /**
         * Il motore della partita c'e' sempre, quando l'orologio chiede qualcosa: se il processo e' risorto per
         * questo messaggio (o la schermata e' chiusa e il motore e' stato lasciato andare), lo si fa nascere qui.
         * Senza, il tocco finiva nel vuoto: il polso non vedeva il punteggio nuovo finche' l'app non si riapriva.
         *
         * Iniettabile: sotto test non c'e' una partita vera da svegliare, e il punto dei test del servizio e'
         * cosa fa quando il motore non c'e'. In produzione e' [ScoreboardEssentialApplication.motore].
         */
        internal var assicuraIlMotore: (Context) -> Unit = { context ->
            (context.applicationContext as? ScoreboardEssentialApplication)?.let { svegliaIlMotore(it) }
        }

        private fun svegliaIlMotore(app: ScoreboardEssentialApplication) {
            val crea = {
                try {
                    app.motore()
                } catch (e: Exception) {
                    Log.e(TAG, "Il motore non e' nato: il tocco resta in custodia", e)
                }
            }
            // I messaggi del Data Layer arrivano su un thread di lavoro: il ViewModel scrive LiveData e nasce sul
            // principale, e il servizio aspetta che sia nato per sapere se qualcuno ascolta il broadcast.
            if (Looper.myLooper() == Looper.getMainLooper()) {
                crea()
                return
            }
            val nato = CountDownLatch(1)
            Handler(Looper.getMainLooper()).post {
                try {
                    crea()
                } finally {
                    nato.countDown()
                }
            }
            if (!nato.await(ATTESA_MOTORE_MS, TimeUnit.MILLISECONDS)) {
                Log.w(TAG, "Il motore non e' nato entro ${ATTESA_MOTORE_MS}ms")
            }
        }

        /**
         * Come si risponde a un nodo. Iniettabile: sotto test non c'e' Play Services, e il punto e'
         * COSA si risponde, non il trasporto. In produzione e' un MessageClient verso quel nodo.
         */
        internal var rispondi: (Context, String, String, ByteArray) -> Unit = { context, nodo, path, dati ->
            try {
                Wearable.getMessageClient(context).sendMessage(nodo, path, dati)
            } catch (e: Exception) {
                Log.w(TAG, "Risposta a $nodo non inviata: $path", e)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        // L'id del nodo locale serve a handleDataEvent, che non puo' aspettarlo: lo si chiede subito.
        NodoLocale.richiedi(this)
    }

    /**
     * Passa una richiesta dell'orologio al motore. Se nessuno ascolta (nessuna schermata, motore lasciato andare o
     * processo appena risorto) il motore nasce adesso e il broadcast si rimanda: `false` solo se non e' nato davvero,
     * ed e' l'unico caso in cui valgono ancora la custodia e il NACK.
     */
    private fun inoltra(intent: Intent): Boolean {
        val manager = LocalBroadcastManager.getInstance(this)
        if (manager.sendBroadcast(intent)) return true
        assicuraIlMotore(this)
        return manager.sendBroadcast(intent)
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        super.onDataChanged(dataEvents)
        NodoLocale.richiedi(this)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Data received, count: ${dataEvents.count}")
        }

        dataEvents.forEach { event ->
            try {
                handleDataEvent(event)
            } catch (e: Exception) {
                Log.e(TAG, "Error handling data event", e)
            }
        }
    }

    /**
     * Il nodo che ha scritto il DataItem ha gia' mandato una sequenza (intenzione, arretrato o
     * cambio sport): parla v2. L'id del nodo e' l'host dell'URI del DataItem; un URI senza host
     * (un test, o un item locale) non appartiene a nessuno.
     */
    private fun haGiaParlatoV2(event: DataEvent): Boolean {
        val nodo = event.dataItem.uri.host ?: return false
        return lastSeqByNode.containsKey(nodo)
    }

    private fun handleDataEvent(event: DataEvent) {
        if (event.type != DataEvent.TYPE_CHANGED) return

        // Il telefono scrive gli stessi path che ascolta (punteggio, timer, stato): un DataItem
        // scritto da lui non e' una notizia dall'orologio, e rigiocarlo sporcherebbe il motore (L6).
        // Se l'id del nodo locale non e' ancora noto passa, come prima.
        if (NodoLocale.eLocale(event.dataItem.uri.host)) return

        val path = event.dataItem.uri.path
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Event path=$path")
        }
        val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap

        // Un orologio che ha gia' parlato v2 non ha piu' un punteggio v1 da ascoltare: il suo
        // punteggio e' nelle intenzioni, e uno 0-0 arrivato in ritardo (un DataItem puo' tardare
        // minuti) svuoterebbe il motore (L4). MATCH_STATE invece passa sempre: e' l'unico modo di
        // chiudere per un orologio v2 precedente a L4, che non conosce end_match, e filtrarlo
        // dipenderebbe dalla memoria del processo. Quelli con L4 non lo mandano piu' con un v2, e
        // una doppia chiusura la assorbe endMatch.
        if (path == WearConstants.PATH_SCORE && haGiaParlatoV2(event)) return

        when (path) {
            WearConstants.PATH_SCORE -> {
                val team1 = dataMap.getInt(WearConstants.KEY_TEAM1_SCORE, 0)
                val team2 = dataMap.getInt(WearConstants.KEY_TEAM2_SCORE, 0)

                if (!WearDataValidator.isValidScore(team1) || !WearDataValidator.isValidScore(team2)) {
                    Log.w(TAG, "Invalid score received. Ignoring.")
                    return
                }

                val intent =
                    Intent(ACTION_SCORE_UPDATE).apply {
                        putExtra(WearConstants.KEY_TEAM1_SCORE, team1)
                        putExtra(WearConstants.KEY_TEAM2_SCORE, team2)
                    }
                inoltra(intent)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Broadcasted score update")
                }
            }

            WearConstants.PATH_TIMER_STATE -> {
                val isRunning = dataMap.getBoolean(WearConstants.KEY_TIMER_RUNNING, false)
                // Avviato al polso col telefono lontano: il DataItem arriva al ricollegamento.
                val millis =
                    RitardoDelMessaggio.cronometro(
                        dataMap.getLong(WearConstants.KEY_TIMER_MILLIS, 0L),
                        isRunning,
                        dataMap.getLong(WearConstants.KEY_TIMESTAMP, 0L),
                        System.currentTimeMillis(),
                    )

                if (!WearDataValidator.isValidTimer(millis)) {
                    Log.w(TAG, "Invalid timer value received. Ignoring.")
                    return
                }

                val intent =
                    Intent(ACTION_TIMER_UPDATE).apply {
                        putExtra(WearConstants.KEY_TIMER_MILLIS, millis)
                        putExtra(WearConstants.KEY_TIMER_RUNNING, isRunning)
                    }
                inoltra(intent)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Broadcasted timer update")
                }
            }

            WearConstants.PATH_TEAM_NAMES -> {
                val intent = Intent(ACTION_TEAM_NAMES_UPDATE)
                inoltra(intent)
            }

            WearConstants.PATH_KEEPER_TIMER -> {
                val correva = dataMap.getBoolean(WearConstants.KEY_KEEPER_RUNNING, false)
                val millis =
                    RitardoDelMessaggio.portiere(
                        dataMap.getLong(WearConstants.KEY_KEEPER_MILLIS, 0L),
                        correva,
                        dataMap.getLong(WearConstants.KEY_TIMESTAMP, 0L),
                        System.currentTimeMillis(),
                    )
                // Finito durante il viaggio: non corre piu'.
                val isRunning = correva && millis > 0L

                if (!WearDataValidator.isValidTimer(millis)) {
                    Log.w(TAG, "Invalid keeper timer value received. Ignoring.")
                    return
                }

                // Zero se il mittente e' un orologio che non la conosce: il ViewModel ripiega allora
                // sul comportamento di prima.
                val durata =
                    dataMap
                        .getLong(WearConstants.KEY_KEEPER_DURATION, 0L)
                        .takeIf { WearDataValidator.isValidTimer(it) } ?: 0L

                val intent =
                    Intent(ACTION_KEEPER_TIMER_UPDATE).apply {
                        putExtra(WearConstants.KEY_KEEPER_MILLIS, millis)
                        putExtra(WearConstants.KEY_KEEPER_RUNNING, isRunning)
                        putExtra(WearConstants.KEY_KEEPER_DURATION, durata)
                    }
                inoltra(intent)
            }

            WearConstants.PATH_MATCH_STATE -> {
                val isActive = dataMap.getBoolean(WearConstants.KEY_MATCH_ACTIVE, true)
                val intent =
                    Intent(ACTION_MATCH_STATE_UPDATE).apply {
                        putExtra(WearConstants.KEY_MATCH_ACTIVE, isActive)
                    }
                inoltra(intent)
            }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        super.onMessageReceived(messageEvent)
        Log.d("PROVA20", "servizio ${messageEvent.path} da ${messageEvent.sourceNodeId}")
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Message received: ${messageEvent.path}")
        }
        try {
            when (messageEvent.path) {
                WearConstants.MSG_REQUEST_SYNC -> {
                    inoltra(Intent(ACTION_REQUEST_SYNC))
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Broadcasted sync request")
                    }
                }

                WearConstants.MSG_SCORER_SELECTED -> {
                    handleScorerSelected(messageEvent.data)
                }

                WearConstants.MSG_SCORE_INTENT -> {
                    handleScoreIntent(messageEvent.sourceNodeId, messageEvent.data)
                }

                WearConstants.MSG_SPORT_INTENT -> {
                    handleSportIntent(messageEvent.sourceNodeId, messageEvent.data)
                }

                WearConstants.MSG_INTENT_BATCH -> {
                    handleIntentBatch(messageEvent.sourceNodeId, messageEvent.data)
                }

                WearConstants.MSG_SERATA_INTENT -> {
                    handleSerataIntent(messageEvent.sourceNodeId, messageEvent.data)
                }

                WearConstants.MSG_SETTING_INTENT -> {
                    handleSettingIntent(messageEvent.sourceNodeId, messageEvent.data)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling message ${messageEvent.path}", e)
        }
    }

    /**
     * Un tocco sull'orologio: e' un'INTENZIONE ("un punto al lato 1"), non uno stato assoluto.
     *
     * Formato di filo: un [DataMap] serializzato, con [WearConstants.KEY_SIDE] (Int, 1 o 2) e
     * [WearConstants.KEY_SEQ] (Long, strettamente crescente per nodo, il primo valore lecito e' 1).
     *
     * MessageClient non coalesce, ma puo' comunque riconsegnare: la sequenza rende l'applicazione
     * idempotente. E' la ragione per cui il v2 non manda piu' la coppia assoluta -- due punti a un
     * secondo di distanza sullo stesso path coalescente diventavano uno solo.
     */
    private fun handleScoreIntent(
        sourceNodeId: String,
        data: ByteArray?,
    ) {
        if (data == null || data.isEmpty()) {
            Log.w(TAG, "Empty score-intent payload. Ignoring.")
            return
        }
        val dataMap = DataMap.fromByteArray(data)
        val side = dataMap.getInt(WearConstants.KEY_SIDE, 0)
        // Il telefono e l'orologio sono due APK aggiornati in momenti diversi: si accetta anche un
        // seq scritto come Int, perche' una sequenza letta come 0 verrebbe scartata in silenzio e
        // il difetto si vedrebbe solo su un dispositivo reale.
        val seq = leggiSeq(dataMap)

        // Assente su un orologio che parlasse una bozza precedente del v2: si assume il punto,
        // che e' di gran lunga il gesto piu' frequente.
        val kind = dataMap.getString(WearConstants.KEY_INTENT_KIND, WearConstants.INTENT_POINT)

        // La chiusura della partita e la scelta di chi serve non portano il lato dei punti: senza lato
        // valido gli altri gesti si scartano, loro no. Un telefono non aggiornato le scarterebbe per
        // lato mancante. La scelta ha il suo lato, in KEY_SERVE_SIDE, e lo controlla il ViewModel.
        val senzaLato = kind == WearConstants.INTENT_END_MATCH || kind == WearConstants.INTENT_SERVE
        val riguardaUnLato = !senzaLato
        if ((riguardaUnLato && !WearDataValidator.isValidTeamNumber(side)) || seq <= 0L) {
            Log.w(TAG, "Invalid score-intent fields (side=$side, seq=$seq). Ignoring.")
            return
        }

        val ultima = lastSeqByNode[sourceNodeId] ?: 0L
        if (seq <= ultima) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Score intent already seen (seq=$seq <= $ultima). Ignoring.")
            }
            return
        }
        lastSeqByNode[sourceNodeId] = seq

        // Zero da un orologio che non lo manda: il ViewModel usera' l'ora di arrivo.
        val quando = dataMap.getLong(WearConstants.KEY_AT_MILLIS, 0L)
        val intent =
            Intent(ACTION_SCORE_INTENT).apply {
                putExtra(WearConstants.KEY_SIDE, side)
                putExtra(WearConstants.KEY_INTENT_KIND, kind)
                putExtra(WearConstants.KEY_AT_MILLIS, quando)
                if (kind == WearConstants.INTENT_SERVE) {
                    putExtra(WearConstants.KEY_SERVE_SIDE, dataMap.getInt(WearConstants.KEY_SERVE_SIDE, 0))
                    putExtra(WearConstants.KEY_SERVE_SLOT1, dataMap.getInt(WearConstants.KEY_SERVE_SLOT1, 0))
                    putExtra(WearConstants.KEY_SERVE_SLOT2, dataMap.getInt(WearConstants.KEY_SERVE_SLOT2, 0))
                }
            }
        val preso = inoltra(intent)
        // Preso: se il polso non vede la conferma in tempo lo rimanda nell'arretrato, e la' si riconosce.
        if (preso && !senzaLato) SequenzeViste(this).segna(sourceNodeId, seq)
        // Nessun ricevitore: il ViewModel non c'e' (app chiusa con indietro, uno swipe, processo ucciso)
        // e il broadcast e' andato nel vuoto. L'orologio non ha vibrato la conferma (aspetta lo stato) ma
        // non rimanda il tocco, quindi il punto si metteva da parte qui e lo applica il ViewModel alla
        // creazione (L5). Solo i gesti di punteggio: una chiusura o un cambio sport arrivati ore dopo
        // agirebbero su un'altra partita, e al polso hanno gia' detto NON CONFERMATA.
        if (!preso && !senzaLato) {
            val tenuto = IntentiInAttesa(this).aggiungi(kind, side, quando.takeIf { it > 0L } ?: System.currentTimeMillis())
            // Il polso non vede crescere il registro e direbbe NON CONFERMATO: l'utente ripeterebbe il
            // tocco, e alla riapertura i due si applicherebbero. Si dice "preso in custodia" SOLO se la
            // voce e' davvero da parte: oltre il tetto no, e NON CONFERMATO e' la verita'.
            if (tenuto) {
                SequenzeViste(this).segna(sourceNodeId, seq)
                rispondi(
                    this,
                    sourceNodeId,
                    WearConstants.MSG_INTENT_CUSTODIA,
                    DataMap().apply { putLong(WearConstants.KEY_SEQ, seq) }.toByteArray(),
                )
            }
        }
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Broadcasted score intent $kind for side $side (seq=$seq, preso=$preso)")
        }
    }

    /**
     * L'arretrato di una partita segnata col telefono lontano.
     *
     * Arriva come una stringa sola invece che come tanti messaggi, e viene passata di peso al
     * ViewModel: questo servizio non conosce le regole di nessuno sport e non deve cominciare ora.
     * La sequenza vale per il BLOCCO, quindi una riconsegna del messaggio non riapplica niente.
     */
    private fun handleIntentBatch(
        sourceNodeId: String,
        data: ByteArray?,
    ) {
        if (data == null || data.isEmpty()) {
            Log.w(TAG, "Empty intent-batch payload. Ignoring.")
            return
        }
        val dataMap = DataMap.fromByteArray(data)
        val spedito = dataMap.getString(WearConstants.KEY_INTENT_BATCH, "")
        val seq = leggiSeq(dataMap)
        val batchId = leggiLong(dataMap, WearConstants.KEY_BATCH_ID)
        if (spedito.isBlank() || seq <= 0L) {
            Log.w(TAG, "Invalid intent-batch fields (seq=$seq). Ignoring.")
            return
        }

        val ultima = lastSeqByNode[sourceNodeId] ?: 0L
        if (seq <= ultima) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Intent batch already seen (seq=$seq <= $ultima). Ignoring.")
            }
            return
        }
        lastSeqByNode[sourceNodeId] = seq

        // I tocchi che il polso ha rimesso in coda senza aver visto la conferma, e che invece erano
        // arrivati: contarli di nuovo sarebbe un punto inventato. Se c'erano tutti non resta niente da
        // applicare, e al polso si dice che ci sono: su una partita che nel frattempo e' andata avanti la
        // base potrebbe non coincidere piu', e un rifiuto direbbe persi dei punti gia' contati.
        val batch = senzaGiaVisti(spedito, SequenzeViste(this).di(sourceNodeId))
        if (batch.isEmpty()) {
            rispondi(
                this,
                sourceNodeId,
                WearConstants.MSG_BATCH_ACK,
                DataMap()
                    .apply {
                        putLong(WearConstants.KEY_SEQ, seq)
                        putLong(WearConstants.KEY_BATCH_ID, batchId)
                    }.toByteArray(),
            )
            return
        }

        val preso =
            inoltra(
                Intent(ACTION_INTENT_BATCH).apply {
                    putExtra(WearConstants.KEY_INTENT_BATCH, batch)
                    putExtra(WearConstants.KEY_SEQ, seq)
                    putExtra(WearConstants.KEY_BATCH_ID, batchId)
                    // Assente da un orologio non aggiornato: il ViewModel applica come prima.
                    if (dataMap.containsKey(WearConstants.KEY_BATCH_BASE)) {
                        putExtra(WearConstants.KEY_BATCH_BASE, dataMap.getString(WearConstants.KEY_BATCH_BASE, ""))
                    }
                    // Assente da un orologio non aggiornato: il ViewModel non controlla lo sport.
                    if (dataMap.containsKey(WearConstants.KEY_SPORT_ID)) {
                        putExtra(WearConstants.KEY_SPORT_ID, dataMap.getString(WearConstants.KEY_SPORT_ID, ""))
                    }
                    if (dataMap.containsKey(WearConstants.KEY_MATCH_UUID)) {
                        putExtra(WearConstants.KEY_MATCH_UUID, dataMap.getString(WearConstants.KEY_MATCH_UUID, ""))
                    }
                    putExtra(EXTRA_NODE_ID, sourceNodeId)
                },
            )
        if (!preso) {
            // Nessun ViewModel l'ha applicato: la sequenza NON si consuma, o il rinvio dello stesso
            // arretrato verrebbe scartato come "gia' visto" proprio quando l'app e' tornata, e
            // l'orologio non avrebbe nessuna risposta. Si dice all'orologio di riprovare (L5).
            if (ultima > 0L) lastSeqByNode[sourceNodeId] = ultima else lastSeqByNode.remove(sourceNodeId)
            rispondi(
                this,
                sourceNodeId,
                WearConstants.MSG_BATCH_NACK,
                DataMap()
                    .apply {
                        putLong(WearConstants.KEY_SEQ, seq)
                        putLong(WearConstants.KEY_BATCH_ID, batchId)
                        putString(WearConstants.KEY_BATCH_NACK_REASON, WearConstants.NACK_RETRY)
                    }.toByteArray(),
            )
        }
    }

    /**
     * L'orologio CHIEDE di cambiare sport. La decisione resta al telefono.
     *
     * Qui non si valida nessun id contro un elenco: :core e' l'unico posto che sa quali sport
     * esistono, e duplicarne l'elenco in questo servizio significherebbe doverlo aggiornare ogni
     * volta che se ne aggiunge uno -- esattamente cio' che il v2 e' fatto per evitare. Un id
     * sconosciuto viene assorbito piu' avanti da SportRegistry.byId, che ripiega sul calcio.
     *
     * La sequenza e' la STESSA di [handleScoreIntent], perche' e' una sola per nodo: un tocco e
     * una richiesta di cambio sport partono dallo stesso contatore sull'orologio.
     */
    private fun handleSportIntent(
        sourceNodeId: String,
        data: ByteArray?,
    ) {
        if (data == null || data.isEmpty()) {
            Log.w(TAG, "Empty sport-intent payload. Ignoring.")
            return
        }
        val dataMap = DataMap.fromByteArray(data)
        val sportId = dataMap.getString(WearConstants.KEY_SPORT_ID, "")
        val seq = leggiSeq(dataMap)
        if (sportId.isBlank() || seq <= 0L) {
            Log.w(TAG, "Invalid sport-intent fields (sportId=$sportId, seq=$seq). Ignoring.")
            return
        }

        val ultima = lastSeqByNode[sourceNodeId] ?: 0L
        if (seq <= ultima) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Sport intent already seen (seq=$seq <= $ultima). Ignoring.")
            }
            return
        }
        lastSeqByNode[sourceNodeId] = seq

        inoltra(
            Intent(ACTION_SPORT_INTENT).apply { putExtra(WearConstants.KEY_SPORT_ID, sportId) },
        )
    }

    /**
     * L'orologio chiede di cambiare la prossima partita della serata. Come il cambio sport: la sequenza
     * e' la stessa dei punti, e la decisione resta al ViewModel, che ha la serata e il motore. Senza
     * ViewModel (app chiusa) la richiesta si perde e il polso, che non vede tornare le coppie, lo dice:
     * una rotazione applicata ore dopo cambierebbe una partita che nessuno sta guardando.
     */
    private fun handleSerataIntent(
        sourceNodeId: String,
        data: ByteArray?,
    ) {
        if (data == null || data.isEmpty()) {
            Log.w(TAG, "Empty serata-intent payload. Ignoring.")
            return
        }
        val dataMap = DataMap.fromByteArray(data)
        val azione = dataMap.getString(WearConstants.KEY_SERATA_ACTION, "")
        val base = dataMap.getString(WearConstants.KEY_NEXT_BASE, "")
        val seq = leggiSeq(dataMap)
        if (azione.isBlank() || base.isBlank() || seq <= 0L) {
            Log.w(TAG, "Invalid serata-intent fields (azione=$azione, seq=$seq). Ignoring.")
            return
        }

        val ultima = lastSeqByNode[sourceNodeId] ?: 0L
        if (seq <= ultima) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Serata intent already seen (seq=$seq <= $ultima). Ignoring.")
            }
            return
        }
        lastSeqByNode[sourceNodeId] = seq

        inoltra(
            Intent(ACTION_SERATA_INTENT).apply {
                putExtra(WearConstants.KEY_SERATA_ACTION, azione)
                putExtra(WearConstants.KEY_NEXT_BASE, base)
                putExtra(WearConstants.KEY_SWAP_FROM, dataMap.getInt(WearConstants.KEY_SWAP_FROM, -1))
                putExtra(WearConstants.KEY_SWAP_TO, dataMap.getInt(WearConstants.KEY_SWAP_TO, -1))
            },
        )
    }

    /**
     * L'orologio chiede di cambiare un'impostazione (la regola del 40-40, il portiere). Qui solo la
     * forma e la sequenza: se si puo' cambiare lo decide il ViewModel, con le guardie delle impostazioni.
     */
    private fun handleSettingIntent(
        sourceNodeId: String,
        data: ByteArray?,
    ) {
        if (data == null || data.isEmpty()) {
            Log.w(TAG, "Empty setting-intent payload. Ignoring.")
            return
        }
        val dataMap = DataMap.fromByteArray(data)
        val impostazione = dataMap.getString(WearConstants.KEY_SETTING, "")
        val valore = dataMap.getString(WearConstants.KEY_SETTING_VALUE, "")
        val seq = leggiSeq(dataMap)
        if (impostazione.isBlank() || valore.isBlank() || seq <= 0L) {
            Log.w(TAG, "Invalid setting-intent fields (setting=$impostazione, seq=$seq). Ignoring.")
            return
        }

        val ultima = lastSeqByNode[sourceNodeId] ?: 0L
        if (seq <= ultima) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Setting intent already seen (seq=$seq <= $ultima). Ignoring.")
            }
            return
        }
        lastSeqByNode[sourceNodeId] = seq

        val preso =
            inoltra(
                Intent(ACTION_SETTING_INTENT).apply {
                    putExtra(WearConstants.KEY_SETTING, impostazione)
                    putExtra(WearConstants.KEY_SETTING_VALUE, valore)
                },
            )
        // Senza ViewModel (app non in memoria) il broadcast non ha chi lo prende e la scelta del polso
        // spariva in silenzio. La durata del portiere non dipende dalla partita: si scrive nelle
        // impostazioni e vale alla prossima apertura. Il 40-40 no, perche' vale solo a partita ferma e
        // il motore e' nel ViewModel.
        if (!preso && impostazione == WearConstants.SETTING_KEEPER) {
            val secondi = valore.toLongOrNull()
            if (secondi != null && DurataPortiere.chiestaDalPolsoValida(secondi)) {
                val impostazioni = (application as? ScoreboardEssentialApplication)?.matchSettingsRepository
                impostazioni?.let { CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { it.setKeeperTimerDuration(secondi) } }
            }
        }
    }

    /**
     * Parses a scorer-selection message sent from the Wear device.
     * Wire format (UTF-8): "playerName|role1,role2|teamNumber".
     * Broadcasts [ACTION_SCORER_SELECTED] so the mobile UI can attribute the goal.
     */
    private fun handleScorerSelected(data: ByteArray?) {
        if (data == null || data.isEmpty()) {
            Log.w(TAG, "Empty scorer-selection payload. Ignoring.")
            return
        }
        val parts = String(data, Charsets.UTF_8).split("|")
        if (parts.size < 3) {
            Log.w(TAG, "Malformed scorer-selection payload. Ignoring.")
            return
        }
        val playerName = parts[0]
        val roles = parts[1]
        val teamNumber = parts[2].toIntOrNull()
        if (playerName.isBlank() || teamNumber == null || !WearDataValidator.isValidTeamNumber(teamNumber)) {
            Log.w(TAG, "Invalid scorer-selection fields. Ignoring.")
            return
        }
        // Quarto campo opzionale: presente solo dagli orologi aggiornati.
        val playerId = parts.getOrNull(3)?.toIntOrNull()
        val intent =
            Intent(ACTION_SCORER_SELECTED).apply {
                putExtra(WearConstants.KEY_PLAYER_NAME, playerName)
                putExtra(WearConstants.KEY_PLAYER_ROLES, roles)
                putExtra(WearConstants.EXTRA_TEAM_NUMBER, teamNumber)
                if (playerId != null) putExtra(WearConstants.KEY_PLAYER_ID, playerId)
            }
        inoltra(intent)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Broadcasted scorer selection for team $teamNumber")
        }
    }
}
