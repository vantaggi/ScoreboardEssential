package it.vantaggi.scoreboardessential

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.room.Room
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.database.AppDatabase
import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.padelelite.PadelEliteConfig
import it.vantaggi.scoreboardessential.service.MatchTimerService
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.Duration

/** La schermata della partita aperta davvero, com'e' nella versione pubblica: senza Padel Elite. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "it-w411dp-h923dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PartitaASchermoTest {
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        istanza(db)
        preferenze("app_prefs").edit().putBoolean("onboarding_completed", true).commit()
        runBlocking {
            db.playerDao().insert(Player(playerId = 1, playerName = "Anna", appearances = 0, goals = 0))
            db.playerDao().insert(Player(playerId = 2, playerName = "Bruno", appearances = 0, goals = 0))
        }
    }

    @After
    fun tearDown() {
        db.close()
        istanza(null)
    }

    private fun preferenze(nome: String) = RuntimeEnvironment.getApplication().getSharedPreferences(nome, Context.MODE_PRIVATE)

    private fun istanza(valore: AppDatabase?) {
        val campo = AppDatabase::class.java.getDeclaredField("instance")
        campo.isAccessible = true
        campo.set(null, valore)
    }

    private fun attendi(
        cosa: String,
        condizione: () -> Boolean,
    ) {
        val fine = System.currentTimeMillis() + 5_000
        while (!condizione()) {
            check(System.currentTimeMillis() < fine) { "troppo tardi: $cosa" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    private fun partitaDiCalcio(): Pair<MainActivity, MainViewModel> {
        preferenze("match_settings_prefs").edit().putString("active_sport", SportRegistry.FOOTBALL).commit()
        val servizio = Robolectric.buildService(MatchTimerService::class.java).create().get()
        shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(
            ComponentName(servizio, MatchTimerService::class.java),
            servizio.onBind(null),
        )
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val viewModel = (RuntimeEnvironment.getApplication() as ScoreboardEssentialApplication).motore()
        attendi("i giocatori non sono arrivati") { viewModel.allPlayers.value?.size == 2 }
        return activity to viewModel
    }

    /**
     * Rosso se l'elenco esclude solo chi e' gia' nella stessa squadra: lo stesso giocatore finiva da tutte e due le parti,
     * e la partita salvata, che tiene un lato per giocatore, ne perdeva uno.
     */
    @Test
    fun `chi e' gia' nella squadra 1 non si offre per la squadra 2`() {
        val (activity, viewModel) = partitaDiCalcio()
        viewModel.addPlayerToTeam(PlayerWithRoles(Player(1, "Anna", 0, 0), emptyList()), 1)
        attendi("Anna non e' entrata") { viewModel.team1Players.value?.size == 1 }

        activity.findViewById<View>(R.id.add_team2_player_button).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val elenco = (ShadowDialog.getLatestDialog() as AlertDialog).listView.adapter
        assertEquals(listOf("Bruno"), (0 until elenco.count).map { elenco.getItem(it).toString() })
    }

    /** Rosso se il portiere fermo dice «00:00»: prima del primo conto mostrava lo zero del servizio e non la durata. */
    @Test
    fun `il portiere fermo mostra la durata da cui partira'`() {
        val (activity, _) = partitaDiCalcio()

        assertEquals("05:00", activity.findViewById<TextView>(R.id.keeper_timer_textview).text.toString())
    }

    /** Rosso se un comando della partita si tocca su meno di 48dp: i due −1 erano alti 40. */
    @Test
    fun `ogni comando della partita si tocca su almeno 48dp`() {
        val (activity, _) = partitaDiCalcio()
        // La barra prende le sue larghezze dopo la prima misura: si guarda a schermata ferma.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        val densita = activity.resources.displayMetrics.density

        fun piccoli(vista: View): List<String> {
            if (!vista.isShown) return emptyList()
            val dentro = (vista as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { piccoli(g.getChildAt(it)) } }.orEmpty()
            val piccola = vista.isClickable && minOf(vista.width, vista.height) < 47.5f * densita
            return if (piccola) dentro + "${vista.id.let(vista.resources::getResourceEntryName)} ${vista.width}x${vista.height}" else dentro
        }
        assertEquals(emptyList<String>(), piccoli(activity.findViewById(R.id.main_root)))
    }

    /** Rosso se il titolo della formazione tiene il nome di prima: si aggiornava solo cambiando un giocatore. */
    @Test
    fun `cambiato il nome della squadra cambia anche sopra la sua formazione`() {
        val (activity, viewModel) = partitaDiCalcio()
        viewModel.setTeam1Name("Rondine")
        shadowOf(Looper.getMainLooper()).idle()

        val titolo = activity.findViewById<TextView>(R.id.team1_formation_label).text.toString()
        assertTrue(titolo, titolo.contains("Rondine"))
    }

    /** Rosso se la versione senza Padel Elite mostra nelle impostazioni del telefono le notifiche di una funzione che non ha. */
    @Test
    fun `il canale della diretta c'e' solo dove c'e' Padel Elite`() {
        val canali =
            (RuntimeEnvironment.getApplication().getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .notificationChannels
                .map { it.id }
        assertTrue("i canali dell'app ci sono", canali.size >= 4)
        assertEquals(PadelEliteConfig.fromBuildConfig().isConfigured, ScoreboardEssentialApplication.CHANNEL_ID_DIRETTA in canali)
    }
}
