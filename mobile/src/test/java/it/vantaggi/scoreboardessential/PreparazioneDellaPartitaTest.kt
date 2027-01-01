package it.vantaggi.scoreboardessential

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.textfield.TextInputLayout
import it.vantaggi.scoreboardessential.core.DeuceRule
import it.vantaggi.scoreboardessential.core.SetFormat
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.database.AppDatabase
import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.service.MatchTimerService
import it.vantaggi.scoreboardessential.ui.onboarding.OnboardingActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.Duration

/** Dal primo avvio al primo punto: sport, nomi e regole, sempre saltabili. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "it-w411dp-h923dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreparazioneDellaPartitaTest {
    private lateinit var db: AppDatabase
    private val app: ScoreboardEssentialApplication get() = ApplicationProvider.getApplicationContext()
    private val viewModel get() = app.motore()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        istanza(db)
        preferenze("app_prefs").edit().putBoolean("onboarding_completed", true).commit()
    }

    @After
    fun tearDown() {
        db.close()
        istanza(null)
    }

    private fun preferenze(nome: String) = app.getSharedPreferences(nome, Context.MODE_PRIVATE)

    private fun istanza(valore: AppDatabase?) {
        val campo = AppDatabase::class.java.getDeclaredField("instance")
        campo.isAccessible = true
        campo.set(null, valore)
    }

    private fun lasciaGirare() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))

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

    private fun partita(sport: String): MainActivity {
        preferenze("match_settings_prefs").edit().putString("active_sport", sport).commit()
        val servizio = Robolectric.buildService(MatchTimerService::class.java).create().get()
        shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(servizio, MatchTimerService::class.java),
            servizio.onBind(null),
        )
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        attendi("lo sport") { viewModel.activeSport.value == sport }
        lasciaGirare()
        return activity
    }

    private fun Activity.vede(id: Int) = findViewById<View>(id).visibility == View.VISIBLE

    private fun Activity.testo(id: Int) = findViewById<TextView>(id).text.toString()

    private fun MainActivity.regola(id: Int) = findViewById<View>(id).findViewById<TextView>(R.id.regola_valore).text.toString()

    private fun nomi(squadra: Int) =
        (if (squadra == 1) viewModel.team1Players else viewModel.team2Players).value.orEmpty().map { it.player.playerName }

    private fun campi(activity: Activity): List<EditText> {
        fun cerca(vista: View): List<EditText> =
            when (vista) {
                is EditText -> listOf(vista)
                is ViewGroup -> (0 until vista.childCount).flatMap { cerca(vista.getChildAt(it)) }
                else -> emptyList()
            }
        return cerca(activity.findViewById(R.id.names_fields))
    }

    private fun chiGioca(
        squadra: Int = 1,
        posto: Int = 1,
    ) = Robolectric.buildActivity(ChiGiocaActivity::class.java, ChiGiocaActivity.intent(app, squadra, posto)).setup()

    // --- Benvenuto ---

    /** Rosso se uno sport nasce gia' scelto, se Salta manca in un passo o se la pagina del portiere torna nel padel. */
    @Test
    fun `nel benvenuto un tocco sceglie lo sport e va avanti, e Salta c'e' in ogni passo`() {
        val activity = Robolectric.buildActivity(OnboardingActivity::class.java).setup().get()
        lasciaGirare()
        val pagine = activity.findViewById<ViewPager2>(R.id.viewPager)
        assertEquals("prima di scegliere c'e' solo la domanda", 1, pagine.adapter?.itemCount)
        assertNull(activity.sport)
        assertTrue(activity.vede(R.id.skipButton))
        assertFalse(activity.vede(R.id.nextButton))
        assertFalse(activity.vede(R.id.finishButton))

        activity.findViewById<View>(R.id.scelta_sport_elenco).findViewWithTag<View>(SportRegistry.PADEL).performClick()
        lasciaGirare()
        assertEquals(1, pagine.currentItem)
        attendi("lo sport non si e' salvato") {
            preferenze("match_settings_prefs").getString("active_sport", null) == SportRegistry.PADEL
        }
        assertEquals("sport, punteggio, orologio: nel padel non c'e' il portiere", 3, pagine.adapter?.itemCount)

        assertTrue(activity.vede(R.id.skipButton))
        activity.findViewById<View>(R.id.nextButton).performClick()
        lasciaGirare()
        assertTrue("Salta anche nell'ultimo passo", activity.vede(R.id.skipButton))
        assertTrue(activity.vede(R.id.finishButton))
        assertFalse(activity.vede(R.id.nextButton))
    }

    /** Rosso se Salta apre lo stesso il foglio, o se "Prepara la partita" non lo apre. */
    @Test
    fun `solo Prepara la partita chiede di aprire il foglio`() {
        val salta = Robolectric.buildActivity(OnboardingActivity::class.java).setup().get()
        salta.findViewById<View>(R.id.skipButton).performClick()
        assertEquals(Activity.RESULT_CANCELED, shadowOf(salta).resultCode)
        val prepara = Robolectric.buildActivity(OnboardingActivity::class.java).setup().get()
        prepara.findViewById<View>(R.id.finishButton).performClick()
        assertEquals(Activity.RESULT_OK, shadowOf(prepara).resultCode)
    }

    /** Rosso se dopo il benvenuto il foglio resta chiuso, se non dice Salta o se lo dice anche alla seconda apertura. */
    @Test
    fun `dopo il benvenuto il foglio si apre una volta con Salta, poi dice Chiudi`() {
        preferenze("app_prefs").edit().putBoolean("onboarding_completed", false).commit()
        val activity = partita(SportRegistry.PADEL)
        val foglio = BottomSheetBehavior.from(activity.findViewById<View>(R.id.match_sheet))
        val aperta = shadowOf(activity).nextStartedActivityForResult
        assertEquals(OnboardingActivity::class.java.name, aperta.intent.component?.className)
        assertFalse("lo 0-0 si vede prima del benvenuto", activity.vede(android.R.id.content))

        shadowOf(activity).receiveResult(aperta.intent, Activity.RESULT_OK, null)
        lasciaGirare()
        assertTrue("dopo il benvenuto il tabellone resta nascosto", activity.vede(android.R.id.content))
        assertEquals(BottomSheetBehavior.STATE_EXPANDED, foglio.state)
        assertEquals("Salta", activity.testo(R.id.match_sheet_close_button))

        activity.findViewById<View>(R.id.match_sheet_close_button).performClick()
        lasciaGirare()
        assertEquals(BottomSheetBehavior.STATE_HIDDEN, foglio.state)
        activity.findViewById<View>(R.id.match_sheet_button).performClick()
        lasciaGirare()
        assertEquals("Chiudi", activity.testo(R.id.match_sheet_close_button))
    }

    /** Rosso se chi esce dal benvenuto con Salta o con indietro resta davanti a uno schermo vuoto. */
    @Test
    fun `senza preparare il tabellone si vede lo stesso`() {
        preferenze("app_prefs").edit().putBoolean("onboarding_completed", false).commit()
        val activity = partita(SportRegistry.PADEL)
        val aperta = shadowOf(activity).nextStartedActivityForResult
        shadowOf(activity).receiveResult(aperta.intent, Activity.RESULT_CANCELED, null)
        lasciaGirare()
        assertTrue(activity.vede(android.R.id.content))
    }

    // --- Il foglio ---

    /** Rosso se le tre regole del 40-40 tornano nomi soli, o se due dicono la stessa cosa. */
    @Test
    fun `ogni regola del 40-40 dice sotto cosa succede`() {
        val activity = partita(SportRegistry.PADEL)
        val righe = DeuceRule.entries.map { deuceSpiegata(activity, it).lines() }
        assertEquals(DeuceRule.entries.map { deuceLabel(activity, it) }, righe.map { it.first() })
        assertEquals(
            3,
            righe
                .map { it[1] }
                .filter { it.isNotBlank() }
                .toSet()
                .size,
        )
    }

    /** Rosso se prima del primo punto restano Fine partita e il registro, o se dal primo punto non torna tutto com'era. */
    @Test
    fun `il foglio e' Nuova partita fino al primo punto`() {
        val activity = partita(SportRegistry.PADEL)
        val prima = listOf(R.id.match_rules_card, R.id.go_to_scoreboard_button)
        val dopo = listOf(R.id.match_log_header, R.id.share_match_button, R.id.reset_scores_button)

        assertEquals("Nuova partita", activity.testo(R.id.match_sheet_title))
        prima.forEach { assertTrue(activity.vede(it)) }
        dopo.forEach { assertFalse(activity.vede(it)) }
        assertEquals("Padel", activity.regola(R.id.rule_sport_row))
        assertEquals("Killer point", activity.regola(R.id.rule_deuce_row))
        assertFalse("il portiere e' del calcio", activity.vede(R.id.rule_keeper_switch))

        viewModel.addScore(1)
        lasciaGirare()
        assertEquals("Partita", activity.testo(R.id.match_sheet_title))
        prima.forEach { assertFalse(activity.vede(it)) }
        dopo.forEach { assertTrue(activity.vede(it)) }

        viewModel.undoLastGoal()
        lasciaGirare()
        assertEquals("annullato l'unico punto si puo' ancora preparare", "Nuova partita", activity.testo(R.id.match_sheet_title))
    }

    /** Rosso se scegliere chi serve blocca lo sport e il 40-40, o se cambiando il 40-40 la scelta di chi serve si perde. */
    @Test
    fun `dopo aver scelto chi serve si cambiano ancora 40-40 e sport`() {
        val activity = partita(SportRegistry.PADEL)
        viewModel.scegliChiServe(2, 1, 1)
        lasciaGirare()
        assertEquals("Nuova partita", activity.testo(R.id.match_sheet_title))
        assertEquals("Squadra 2", activity.regola(R.id.rule_serve_row))

        viewModel.scegliLaRegolaDel40(DeuceRule.ADVANTAGE)
        attendi("la regola") { activity.regola(R.id.rule_deuce_row) == "Vantaggi" }
        assertEquals("Squadra 2", activity.regola(R.id.rule_serve_row))

        assertTrue(viewModel.scegliLoSportDellaPartita(SportRegistry.FOOTBALL))
        lasciaGirare()
        assertEquals("Calcio", activity.regola(R.id.rule_sport_row))
        assertFalse(activity.vede(R.id.rule_deuce_row))
        assertFalse(activity.vede(R.id.rule_serve_row))
        assertTrue(activity.vede(R.id.rule_keeper_switch))
        val portiere = activity.findViewById<TextView>(R.id.rule_keeper_switch)
        assertEquals("il testo si deve leggere", activity.getColor(R.color.text_primary), portiere.currentTextColor)
        assertTrue("il registro e' vuoto", viewModel.inPreparazione())
    }

    /** Rosso se a cronometro partito il foglio propone ancora di cambiare le regole. */
    @Test
    fun `nel calcio il cronometro partito e' gia' partita`() {
        val activity = partita(SportRegistry.FOOTBALL)
        assertEquals("Nuova partita", activity.testo(R.id.match_sheet_title))
        viewModel.startStopMatchTimer()
        attendi("il cronometro non parte") { viewModel.isMatchTimerRunning.value == true }
        lasciaGirare()
        assertEquals("Partita", activity.testo(R.id.match_sheet_title))
        assertTrue(activity.vede(R.id.sheet_reset_timer_button))
    }

    /** Rosso se la striscia non invita a preparare, se il tocco non apre il foglio o se l'invito blocca il punto. */
    @Test
    fun `senza nomi la striscia porta al foglio, e si segna lo stesso`() {
        val activity = partita(SportRegistry.PADEL)
        val foglio = BottomSheetBehavior.from(activity.findViewById<View>(R.id.match_sheet))
        assertEquals("Nuova partita\nSport e nomi ›", activity.testo(R.id.last_action_text))
        activity.findViewById<View>(R.id.last_action_strip).performClick()
        lasciaGirare()
        assertEquals(BottomSheetBehavior.STATE_EXPANDED, foglio.state)

        activity.findViewById<View>(R.id.go_to_scoreboard_button).performClick()
        lasciaGirare()
        assertEquals(BottomSheetBehavior.STATE_HIDDEN, foglio.state)
        activity.findViewById<View>(R.id.team1_add_button_card).performClick()
        lasciaGirare()
        assertEquals("15", activity.testo(R.id.team1_score_textview))
        assertTrue(activity.testo(R.id.last_action_text).startsWith("Punto"))
    }

    /** Rosso se un posto libero torna a dire solo che non ci sono giocatori. */
    @Test
    fun `un posto libero apre la pagina dei nomi`() {
        val activity = partita(SportRegistry.PADEL)
        activity.findViewById<View>(R.id.team2_slot1).performClick()
        val aperta: Intent = shadowOf(activity).nextStartedActivity
        assertEquals(ChiGiocaActivity::class.java.name, aperta.component?.className)
    }

    /**
     * Rosso se una riga che va a capo si misura senza il pallino: l'elenco usciva piu' basso delle sue voci e si apriva
     * gia' scorso, con "Punto secco" a meta' sotto il titolo.
     */
    @Test
    @Config(qualifiers = "it-w411dp-h923dp-420dpi", fontScale = 1.1f)
    fun `le regole del 40-40 si vedono intere senza scorrere`() {
        val activity = partita(SportRegistry.PADEL)
        activity.findViewById<View>(R.id.rule_deuce_row).performClick()
        lasciaGirare()
        val elenco = (ShadowDialog.getLatestDialog() as AlertDialog).listView
        assertEquals(DeuceRule.entries.size, elenco.childCount)
        assertEquals("si apre scorso", 0, elenco.getChildAt(0).top)
        assertEquals("l'altezza non basta", elenco.height, elenco.getChildAt(elenco.childCount - 1).bottom)
        assertEquals("la spunta", DeuceRule.entries.indexOf(viewModel.regolaDel40()), elenco.checkedItemPosition)
    }

    /** Rosso se il padel non nasce a set unico, se i set non si scelgono dal foglio o se la riga c'e' anche nel calcio. */
    @Test
    fun `i set si scelgono dal foglio e di partenza il padel e' a set unico`() {
        val activity = partita(SportRegistry.PADEL)
        assertEquals("Set unico", activity.regola(R.id.rule_sets_row))
        activity.findViewById<View>(R.id.rule_sets_row).performClick()
        lasciaGirare()
        val elenco = (ShadowDialog.getLatestDialog() as AlertDialog).listView
        assertEquals(SetFormat.entries.size, elenco.adapter.count)
        assertEquals("la spunta", SetFormat.entries.indexOf(SetFormat.ONE), elenco.checkedItemPosition)

        val posto = SetFormat.entries.indexOf(SetFormat.BEST_OF_3_SUPER)
        elenco.performItemClick(elenco.getChildAt(posto), posto, posto.toLong())
        attendi("i set") { activity.regola(R.id.rule_sets_row) == "2 set e super tie-break" }
        assertEquals(SetFormat.BEST_OF_3_SUPER, viewModel.formatoDeiSet())

        assertTrue(viewModel.scegliLoSportDellaPartita(SportRegistry.FOOTBALL))
        lasciaGirare()
        assertFalse(activity.vede(R.id.rule_sets_row))
    }

    private fun trova(
        vista: View,
        testo: String,
    ): View? =
        when {
            vista is TextView && vista.text.toString() == testo -> vista
            vista is ViewGroup -> (0 until vista.childCount).firstNotNullOfOrNull { trova(vista.getChildAt(it), testo) }
            else -> null
        }

    /** Rosso se la finestra offre di continuare a set ancora aperto, se non lo offre a set finito o se il tocco non riapre la partita. */
    @Test
    fun `a set unico finito la finestra offre di continuare al meglio di tre`() {
        val activity = partita(SportRegistry.PADEL)
        val continua = "Continua al meglio di 3"

        fun finestra(): AlertDialog {
            activity.findViewById<View>(R.id.reset_scores_button).performClick()
            lasciaGirare()
            return ShadowDialog.getLatestDialog() as AlertDialog
        }
        repeat(23) { viewModel.addScore(1) }
        lasciaGirare()
        finestra().let {
            assertNull("il set non e' finito", trova(it.window!!.decorView, continua))
            it.dismiss()
        }
        viewModel.addScore(1)
        lasciaGirare()
        val finita = finestra()
        assertEquals("il primario resta Salva", "Salva", finita.getButton(AlertDialog.BUTTON_POSITIVE).text.toString())
        trova(finita.window!!.decorView, continua)!!.performClick()
        lasciaGirare()

        assertFalse(finita.isShowing)
        assertEquals(false, viewModel.scoreDisplay.value?.matchOver)
        activity.findViewById<View>(R.id.team2_add_button_card).performClick()
        lasciaGirare()
        assertEquals("15", activity.testo(R.id.team2_score_textview))
    }

    // --- Chi gioca ---

    /** Rosso se Avanti non passa al posto dopo, se l'ultimo non salva, se la tastiera resta su o se qualcuno finisce nel posto sbagliato. */
    @Test
    fun `quattro nomi di fila con la tastiera diventano le due coppie`() {
        partita(SportRegistry.PADEL)
        val pagina = chiGioca().get()
        val campi = campi(pagina)
        assertEquals(4, campi.size)
        val tastiera = pagina.getSystemService(InputMethodManager::class.java)
        listOf("Anna", "Bruno", "Carla", "Dario").forEachIndexed { indice, nome ->
            assertTrue("il fuoco non e' sul posto ${indice + 1}", campi[indice].hasFocus())
            tastiera.showSoftInput(campi[indice], 0)
            campi[indice].setText(nome)
            campi[indice].onEditorAction(if (indice == 3) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT)
        }
        attendi("la pagina non si chiude") { pagina.isFinishing }
        assertFalse("la tastiera resta su dopo la pagina", shadowOf(tastiera).isSoftInputVisible)
        assertEquals(listOf("Anna", "Bruno"), nomi(1))
        assertEquals(listOf("Carla", "Dario"), nomi(2))
        assertEquals("i nomi nuovi restano fra i giocatori", 4, runBlocking { db.playerDao().getAllPlayers().first() }.size)
        assertEquals("con quattro nomi c'e' chi serve", listOf(1, 1), listOf(viewModel.prossimoAServire(1), viewModel.prossimoAServire(2)))
    }

    /** Rosso se un nome ripetuto si salva in silenzio, o se l'errore non dice dove. */
    @Test
    fun `lo stesso nome due volte non si salva e l'errore sta sotto il campo`() {
        partita(SportRegistry.PADEL)
        val pagina = chiGioca().get()
        val campi = campi(pagina)
        campi[0].setText("Anna")
        campi[2].setText("anna")
        pagina.findViewById<View>(R.id.names_save_button).performClick()
        lasciaGirare()
        assertFalse(pagina.isFinishing)

        fun errore(campo: EditText): CharSequence? {
            var su = campo.parent
            while (su !is TextInputLayout) su = su.parent
            return su.error
        }
        assertNull(errore(campi[0]))
        assertEquals("Questo nome c'è già. Aggiungi l'iniziale del cognome.", errore(campi[2]).toString())
        assertTrue(campi[2].hasFocus())
        assertEquals(emptyList<String>(), nomi(1))
    }

    /** Rosso se nel calcio la rosa si ferma, se la rotazione perde un nome scritto o se uscire lo perde senza chiedere. */
    @Test
    fun `nel calcio il campo in fondo e' sempre vuoto e la rotazione tiene i nomi`() {
        partita(SportRegistry.FOOTBALL)
        val controllo = chiGioca()
        assertFalse("senza niente di scritto si esce e basta", controllo.get().onBackPressedDispatcher.hasEnabledCallbacks())
        campi(controllo.get())[0].setText("Anna")
        campi(controllo.get())[1].setText("Bruno")
        assertEquals("tre campi alla squadra 1 e uno alla 2", 4, campi(controllo.get()).size)
        assertTrue(controllo.get().onBackPressedDispatcher.hasEnabledCallbacks())

        controllo.recreate()
        assertEquals(listOf("Anna", "Bruno", "", ""), campi(controllo.get()).map { it.text.toString() })
        assertTrue(controllo.get().onBackPressedDispatcher.hasEnabledCallbacks())
    }

    /** Rosso se a partita cominciata si puo' cambiare chi e' in campo da qui, o se un nome nuovo non entra. */
    @Test
    fun `dal primo punto chi gioca resta e si aggiunge soltanto`() {
        runBlocking { db.playerDao().insert(Player(playerId = 1, playerName = "Anna", appearances = 0, goals = 0)) }
        partita(SportRegistry.FOOTBALL)
        attendi("i giocatori") { viewModel.allPlayers.value?.size == 1 }
        viewModel.addPlayerToTeam(viewModel.allPlayers.value!!.first(), 1)
        viewModel.addScore(1)
        lasciaGirare()

        val pagina = chiGioca(squadra = 1, posto = 2).get()
        val campi = campi(pagina)
        assertFalse(campi[0].isEnabled)
        assertTrue(campi[1].hasFocus())
        campi[1].setText("Bruno")
        pagina.findViewById<View>(R.id.names_save_button).performClick()
        attendi("Bruno non entra") { nomi(1) == listOf("Anna", "Bruno") }
    }
}
