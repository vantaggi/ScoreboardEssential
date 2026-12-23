package it.vantaggi.scoreboardessential.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import it.vantaggi.scoreboardessential.MainActivity
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.ScoreboardEssentialApplication
import it.vantaggi.scoreboardessential.shared.HapticFeedbackManager
import it.vantaggi.scoreboardessential.shared.communication.OptimizedWearDataSync
import it.vantaggi.scoreboardessential.shared.communication.WearConstants
import it.vantaggi.scoreboardessential.utils.TimeUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MatchTimerService : Service() {
    private val binder = MatchTimerBinder()

    // Scope di lavoro e sorgente del tempo sostituibili dai test: con un dispatcher di test e un
    // orologio che legge il tempo virtuale i timer si governano con advanceTimeBy invece che con
    // Thread.sleep. In produzione restano Dispatchers.Default e l'orologio di sistema.
    internal var scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    internal var clock: () -> Long = { System.currentTimeMillis() }
    private lateinit var connectionManager: OptimizedWearDataSync
    private lateinit var vibrator: Vibrator
    private var wakeLock: PowerManager.WakeLock? = null

    // Match Timer
    private var matchTimerJob: Job? = null
    private val _matchTimerValue = MutableStateFlow(0L)
    val matchTimerValue = _matchTimerValue.asStateFlow()
    private val _isMatchTimerRunning = MutableStateFlow(false)
    val isMatchTimerRunning = _isMatchTimerRunning.asStateFlow()
    private var matchStartTime = 0L
    private var elapsedTimeOnPause = 0L
    private var lastSyncElapsedTime = 0L

    // Keeper Timer
    private var keeperTimerJob: Job? = null
    private val _keeperTimerValue = MutableStateFlow(0L)
    val keeperTimerValue = _keeperTimerValue.asStateFlow()
    private val _isKeeperTimerRunning = MutableStateFlow(false)
    val isKeeperTimerRunning = _isKeeperTimerRunning.asStateFlow()
    private var keeperTimerEndTime = 0L
    private var keeperRemainingOnPause = 0L

    // La durata con cui il conto e' partito da capo. Il residuo vive in keeperRemainingOnPause e
    // non la sostituisce mai: i messaggi all'orologio la portano a parte (KEY_KEEPER_DURATION).
    // Zero vuol dire sconosciuta (stato salvato da una versione precedente): allora non si manda.
    private var keeperDuration = 0L

    // La scadenza e' un evento a se'. Prima il ViewModel la deduceva dal passaggio da "in corso" a
    // "fermo", che e' lo stesso di una pausa o di un azzeramento: il registro scriveva "Keeper timer
    // expired!" anche li'. Senza replay: senza nessuno in ascolto non c'e' registro da scrivere.
    private val _keeperTimerExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val keeperTimerExpired: SharedFlow<Unit> = _keeperTimerExpired.asSharedFlow()

    companion object {
        private const val TAG = "MatchTimerService"
        private const val NOTIFICATION_ID = 1
        private const val KEEPER_TIMER_EXPIRED_NOTIFICATION_ID = 2
        const val ACTION_PAUSE = "it.vantaggi.scoreboardessential.service.PAUSE"
        const val ACTION_STOP = "it.vantaggi.scoreboardessential.service.STOP"
        const val ACTION_DISMISS_ALARM = "it.vantaggi.scoreboardessential.service.DISMISS_ALARM"

        private const val PREFS_NAME = "MatchTimerPrefs"
        private const val KEY_MATCH_START_TIME = "match_start_time"
        private const val KEY_MATCH_ELAPSED_PAUSE = "match_elapsed_pause"
        private const val KEY_MATCH_RUNNING = "match_running"
        private const val KEY_KEEPER_END_TIME = "keeper_end_time"
        private const val KEY_KEEPER_REMAINING_PAUSE = "keeper_remaining_pause"
        private const val KEY_KEEPER_RUNNING = "keeper_running"
        private const val KEY_KEEPER_DURATION = "keeper_duration"

        // Mutable test seam: overridden in MatchTimerServiceTest to shorten the sync interval.
        @Suppress("ktlint:standard:property-naming")
        var SYNC_INTERVAL = 60000L
    }

    // Sotto API 33 la lingua scelta non arriva da sola ai Service (vedi LocaleHelper).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(
            it.vantaggi.scoreboardessential.utils.LocaleHelper
                .wrapForService(newBase),
        )
    }

    override fun onCreate() {
        super.onCreate()
        connectionManager = OptimizedWearDataSync(applicationContext)
        vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ScoreboardEssential:MatchTimerLock")
        restoreState()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            ACTION_PAUSE -> {
                pauseTimer()
                pauseKeeperTimer()
            }

            ACTION_STOP -> {
                stopTimer()
                resetKeeperTimer()
            }

            ACTION_DISMISS_ALARM -> {
                vibrator.cancel() // Stop vibration immediately
                NotificationManagerCompat.from(this).cancel(KEEPER_TIMER_EXPIRED_NOTIFICATION_ID)
            }
        }
        return START_STICKY
    }

    inner class MatchTimerBinder : Binder() {
        fun getService(): MatchTimerService = this@MatchTimerService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    // --- Match Timer Control ---
    fun startTimer(fromRemote: Boolean = false) {
        if (_isMatchTimerRunning.value) return
        _isMatchTimerRunning.value = true
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire()
        }
        matchStartTime = clock() - elapsedTimeOnPause
        lastSyncElapsedTime = elapsedTimeOnPause
        matchTimerJob =
            scope.launch {
                if (!fromRemote) {
                    val data =
                        mapOf(
                            WearConstants.KEY_TIMER_MILLIS to elapsedTimeOnPause,
                            WearConstants.KEY_TIMER_RUNNING to true,
                        )
                    scope.launch {
                        connectionManager.sendData(
                            path = WearConstants.PATH_TIMER_STATE,
                            data = data,
                            urgent = true,
                        )
                    }
                }

                while (isActive) {
                    val now = clock()
                    val elapsed = now - matchStartTime
                    _matchTimerValue.value = elapsed
                    updateNotification(elapsed)

                    if (!fromRemote && elapsed - lastSyncElapsedTime >= SYNC_INTERVAL) {
                        lastSyncElapsedTime = elapsed
                        val data =
                            mapOf(
                                WearConstants.KEY_TIMER_MILLIS to elapsed,
                                WearConstants.KEY_TIMER_RUNNING to true,
                            )
                        // Non urgente: e' un ripasso ogni minuto, il polso conta da solo. I comandi invece
                        // lo sono: senza, il sistema puo' tenere un DataItem fermo anche mezz'ora.
                        scope.launch {
                            connectionManager.sendData(
                                path = WearConstants.PATH_TIMER_STATE,
                                data = data,
                            )
                        }
                    }

                    // QoL: Calculate delay to land exactly on the next second boundary
                    // This prevents drift and inconsistent UI updates
                    val delayMillis = 1000L - (elapsed % 1000L)
                    delay(if (delayMillis > 0) delayMillis else 1000L)
                }
            }
        startForegroundWithPermissionCheck()
        saveState()
    }

    fun pauseTimer(fromRemote: Boolean = false) {
        if (!_isMatchTimerRunning.value) return
        _isMatchTimerRunning.value = false
        matchTimerJob?.cancel()
        elapsedTimeOnPause = _matchTimerValue.value

        if (!fromRemote) {
            scope.launch {
                val data =
                    mapOf(
                        WearConstants.KEY_TIMER_MILLIS to _matchTimerValue.value,
                        WearConstants.KEY_TIMER_RUNNING to false,
                    )
                connectionManager.sendData(
                    path = WearConstants.PATH_TIMER_STATE,
                    data = data,
                    urgent = true,
                )
            }
        }
        updateNotification(_matchTimerValue.value)
        checkStopForegroundAndWakeLock()
        saveState()
    }

    fun stopTimer(fromRemote: Boolean = false) {
        _isMatchTimerRunning.value = false
        matchTimerJob?.cancel()
        _matchTimerValue.value = 0L
        elapsedTimeOnPause = 0L

        if (!fromRemote) {
            scope.launch {
                val data =
                    mapOf(
                        WearConstants.KEY_TIMER_MILLIS to 0L,
                        WearConstants.KEY_TIMER_RUNNING to false,
                    )
                connectionManager.sendData(
                    path = WearConstants.PATH_TIMER_STATE,
                    data = data,
                    urgent = true,
                )
            }
        }
        updateNotification(0)
        checkStopForegroundAndWakeLock()
        saveState()
    }

    fun resetTimer(fromRemote: Boolean = false) {
        stopTimer(fromRemote)
    }

    fun updateMatchTimer(
        timeMillis: Long,
        fromRemote: Boolean = false,
    ) {
        _matchTimerValue.value = timeMillis
        if (_isMatchTimerRunning.value) {
            matchStartTime = clock() - timeMillis
        } else {
            elapsedTimeOnPause = timeMillis
        }

        if (!fromRemote) {
            scope.launch {
                val data =
                    mapOf(
                        WearConstants.KEY_TIMER_MILLIS to timeMillis,
                        WearConstants.KEY_TIMER_RUNNING to _isMatchTimerRunning.value,
                    )
                connectionManager.sendData(
                    path = WearConstants.PATH_TIMER_STATE,
                    data = data,
                    urgent = true,
                )
            }
        }
        updateNotification(timeMillis)
        saveState()
    }

    // --- Keeper Timer Control ---
    fun startKeeperTimer(
        durationMillis: Long,
        fromRemote: Boolean = false,
    ) {
        if (_isKeeperTimerRunning.value) return
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire()
        }
        // Un conto che parte chiude l'avviso di scadenza di quello di prima (il tocco su CAMBIO).
        NotificationManagerCompat.from(this).cancel(KEEPER_TIMER_EXPIRED_NOTIFICATION_ID)
        // Una ripresa non cambia la durata configurata: il residuo e' solo il punto da cui ripartire.
        if (keeperRemainingOnPause <= 0) keeperDuration = durationMillis
        val duration = if (keeperRemainingOnPause > 0) keeperRemainingOnPause else durationMillis
        _isKeeperTimerRunning.value = true
        keeperTimerEndTime = clock() + duration
        keeperTimerJob =
            scope.launch {
                while (isActive) {
                    val remaining = keeperTimerEndTime - clock()
                    if (remaining > 0) {
                        _keeperTimerValue.value = remaining
                    } else {
                        _keeperTimerValue.value = 0L
                        _isKeeperTimerRunning.value = false
                        keeperRemainingOnPause = 0L
                        scope.launch {
                            connectionManager.sendData(
                                path = WearConstants.PATH_KEEPER_TIMER,
                                data = keeperMessage(0L, running = false),
                                urgent = true,
                            )
                        }
                        showKeeperTimerExpiredNotification()
                        triggerKeeperTimerExpiredVibration()
                        _keeperTimerExpired.tryEmit(Unit)
                        // Come pausa e azzeramento: senza, a cronometro fermo il PARTIAL_WAKE_LOCK
                        // (senza timeout) e la notifica restavano accesi finche' qualcuno non
                        // premeva pausa o stop, e un riavvio del processo ripartiva da "in corso".
                        checkStopForegroundAndWakeLock()
                        saveState()
                        this.cancel()
                    }
                    delay(1000)
                }
            }

        if (!fromRemote) {
            scope.launch {
                val data = keeperMessage(duration, running = true)
                connectionManager.sendData(
                    path = WearConstants.PATH_KEEPER_TIMER,
                    data = data,
                    urgent = true,
                )
            }
        }
        startForegroundWithPermissionCheck()
        saveState()
    }

    /** La durata scelta cambia a conto in corso: il conto resta, ma pausa e ripresa mandano quella nuova. */
    fun cambiaLaDurataDelPortiere(durationMillis: Long) {
        keeperDuration = durationMillis
        saveState()
    }

    fun pauseKeeperTimer(fromRemote: Boolean = false) {
        if (!_isKeeperTimerRunning.value) return
        _isKeeperTimerRunning.value = false
        keeperTimerJob?.cancel()
        keeperRemainingOnPause = _keeperTimerValue.value

        if (!fromRemote) {
            scope.launch {
                val data = keeperMessage(_keeperTimerValue.value, running = false)
                connectionManager.sendData(
                    path = WearConstants.PATH_KEEPER_TIMER,
                    data = data,
                    urgent = true,
                )
            }
        }
        checkStopForegroundAndWakeLock()
        saveState()
    }

    fun resetKeeperTimer(fromRemote: Boolean = false) {
        azzeraIlConto()
        // Come l'avvio: un azzeramento chiude l'avviso di scadenza ancora in vista.
        NotificationManagerCompat.from(this).cancel(KEEPER_TIMER_EXPIRED_NOTIFICATION_ID)

        if (!fromRemote) {
            scope.launch {
                val data = keeperMessage(0L, running = false)
                connectionManager.sendData(
                    path = WearConstants.PATH_KEEPER_TIMER,
                    data = data,
                    urgent = true,
                )
            }
        }
        checkStopForegroundAndWakeLock()
        saveState()
    }

    /**
     * Riparte da capo dalla durata piena, qualunque cosa ci sia nel conto: in corso, fermo a meta'
     * o scaduto. Un'operazione sola e un solo messaggio all'orologio. Con [resetKeeperTimer] e poi
     * [startKeeperTimer] i due invii partivano da due coroutine sullo stesso path, e l'ultimo a
     * scrivere vinceva senza un ordine garantito: l'orologio poteva restare con l'azzeramento.
     */
    fun restartKeeperTimer(durationMillis: Long) {
        azzeraIlConto()
        _keeperTimerValue.value = durationMillis
        startKeeperTimer(durationMillis)
    }

    /** Lo stato interno del conto a zero, senza dirlo a nessuno: il chiamante decide che cosa mandare. */
    private fun azzeraIlConto() {
        _isKeeperTimerRunning.value = false
        keeperTimerJob?.cancel()
        _keeperTimerValue.value = 0L
        keeperTimerEndTime = 0L
        keeperRemainingOnPause = 0L
    }

    /**
     * Il messaggio del portiere: [KEY_KEEPER_MILLIS] con gli stessi valori di sempre, per chi non
     * e' aggiornato, piu' la durata configurata a parte quando e' nota. A conto finito o azzerato la
     * durata non si manda: quella ricordata qui e' dell'ultimo conto partito, e se nel frattempo e'
     * cambiata il polso tornava alla vecchia ("K 2:00" col telefono a 5:00) fino allo stato dopo.
     */
    private fun keeperMessage(
        millis: Long,
        running: Boolean,
    ): Map<String, Any> =
        buildMap {
            put(WearConstants.KEY_KEEPER_MILLIS, millis)
            put(WearConstants.KEY_KEEPER_RUNNING, running)
            if (keeperDuration > 0 && millis > 0) put(WearConstants.KEY_KEEPER_DURATION, keeperDuration)
        }

    private fun triggerKeeperTimerExpiredVibration() {
        val effect = VibrationEffect.createWaveform(HapticFeedbackManager.PATTERN_ALERT, -1)
        vibrator.vibrate(effect)
    }

    private fun checkStopForegroundAndWakeLock() {
        if (!_isMatchTimerRunning.value && !_isKeeperTimerRunning.value) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            // Se startForeground era stato negato la notifica non e' del servizio, e la riga sopra non la toglie.
            NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
    }

    private fun startForegroundWithPermissionCheck() {
        // On Android 13+, even if POST_NOTIFICATIONS is denied, we MUST call startForeground
        // to comply with Foreground Service requirements. The notification will be suppressed by the system.
        try {
            startForeground(NOTIFICATION_ID, createNotification(_matchTimerValue.value))
        } catch (e: IllegalStateException) {
            // Il catch esiste perche' startTimer()/startKeeperTimer() possono essere innescati dall'orologio
            // (SimplifiedDataLayerListenerService -> LocalBroadcastManager -> MainViewModel -> service) oppure da
            // restoreState() in onCreate(). La consegna a un WearableListenerService non concede l'esenzione
            // all'avvio in background di un foreground service, e questo service e' solo bound: non essendoci
            // startForegroundService() non c'e' nemmeno la finestra di grazia. Con l'app in background
            // startForeground lancia ForegroundServiceStartNotAllowedException (sottoclasse di
            // IllegalStateException, catturata cosi' perche' la classe non esiste sotto API 31) e il processo
            // morirebbe. Degradiamo con grazia: i job del timer e il wakeLock restano attivi, si perde solo la
            // notifica persistente.
            Log.w(TAG, "startForeground negato: il timer prosegue senza notifica persistente", e)
        }
    }

    // --- Foreground Service & Notifications ---
    private val pendingIntent by lazy {
        val notificationIntent = Intent(this, MainActivity::class.java)
        PendingIntent.getActivity(this, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE)
    }

    private val pausePendingIntent by lazy {
        val pauseIntent = Intent(this, MatchTimerService::class.java).apply { action = ACTION_PAUSE }
        PendingIntent.getService(this, 0, pauseIntent, PendingIntent.FLAG_IMMUTABLE)
    }

    private val stopPendingIntent by lazy {
        val stopIntent = Intent(this, MatchTimerService::class.java).apply { action = ACTION_STOP }
        PendingIntent.getService(this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun createNotification(timeInMillis: Long): Notification {
        val formattedTime = TimeUtils.formatTime(timeInMillis)

        return NotificationCompat
            .Builder(this, ScoreboardEssentialApplication.CHANNEL_ID_TIMER)
            .setContentTitle(getString(R.string.match_timer))
            .setContentText(formattedTime)
            .setSmallIcon(R.drawable.notifica_partita)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_media_pause, getString(R.string.pause), pausePendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.stop), stopPendingIntent)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification(timeInMillis: Long) {
        // A tempi fermi il servizio non e' in primo piano e nessuno toglierebbe la notifica: l'azzeramento a fine
        // partita ne lasciava una su «00:00», anche nel padel che il cronometro non ce l'ha.
        if (!_isMatchTimerRunning.value && !_isKeeperTimerRunning.value) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val notification = createNotification(timeInMillis)
        with(NotificationManagerCompat.from(this)) {
            notify(NOTIFICATION_ID, notification)
        }
    }

    private fun showKeeperTimerExpiredNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE)

        val dismissalIntent = Intent(this, MatchTimerService::class.java).apply { action = ACTION_DISMISS_ALARM }
        val dismissalPendingIntent = PendingIntent.getService(this, 0, dismissalIntent, PendingIntent.FLAG_IMMUTABLE)

        val notification =
            NotificationCompat
                .Builder(this, ScoreboardEssentialApplication.CHANNEL_ID_ALARM)
                .setContentTitle(getString(R.string.keeper_timer_expired_title))
                .setContentText(getString(R.string.keeper_timer_expired_text))
                .setSmallIcon(R.drawable.notifica_partita)
                .setContentIntent(pendingIntent)
                .setDeleteIntent(dismissalPendingIntent) // Stop vibration on swipe away
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    getString(R.string.notification_dismiss),
                    dismissalPendingIntent,
                ) // Quick action
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .build()

        with(NotificationManagerCompat.from(this)) {
            notify(KEEPER_TIMER_EXPIRED_NOTIFICATION_ID, notification)
        }
    }

    // --- State Persistence ---
    private fun saveState() {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
            putBoolean(KEY_MATCH_RUNNING, _isMatchTimerRunning.value)
            if (_isMatchTimerRunning.value) {
                putLong(KEY_MATCH_START_TIME, matchStartTime)
            } else {
                putLong(KEY_MATCH_ELAPSED_PAUSE, elapsedTimeOnPause)
            }

            putBoolean(KEY_KEEPER_RUNNING, _isKeeperTimerRunning.value)
            putLong(KEY_KEEPER_DURATION, keeperDuration)
            if (_isKeeperTimerRunning.value) {
                putLong(KEY_KEEPER_END_TIME, keeperTimerEndTime)
            } else {
                putLong(KEY_KEEPER_REMAINING_PAUSE, keeperRemainingOnPause)
            }
            apply()
        }
    }

    private fun restoreState() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isMatchRunning = prefs.getBoolean(KEY_MATCH_RUNNING, false)
        if (isMatchRunning) {
            matchStartTime = prefs.getLong(KEY_MATCH_START_TIME, clock())
            val elapsed = clock() - matchStartTime
            _matchTimerValue.value = elapsed
            elapsedTimeOnPause = elapsed
            startTimer()
        } else {
            elapsedTimeOnPause = prefs.getLong(KEY_MATCH_ELAPSED_PAUSE, 0L)
            _matchTimerValue.value = elapsedTimeOnPause
        }

        // Prima del conto: la ripresa qui sotto non la tocca, e i messaggi all'orologio la portano.
        keeperDuration = prefs.getLong(KEY_KEEPER_DURATION, 0L)
        val isKeeperRunning = prefs.getBoolean(KEY_KEEPER_RUNNING, false)
        if (isKeeperRunning) {
            keeperTimerEndTime = prefs.getLong(KEY_KEEPER_END_TIME, 0L)
            val remaining = keeperTimerEndTime - clock()
            if (remaining > 0) {
                keeperRemainingOnPause = remaining
                startKeeperTimer(remaining)
            }
        } else {
            keeperRemainingOnPause = prefs.getLong(KEY_KEEPER_REMAINING_PAUSE, 0L)
            _keeperTimerValue.value = keeperRemainingOnPause
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
        saveState()
        matchTimerJob?.cancel()
        keeperTimerJob?.cancel()
        scope.cancel()
    }
}
