package it.vantaggi.scoreboardessential

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import it.vantaggi.scoreboardessential.core.SetFormat
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.database.AppDatabase
import it.vantaggi.scoreboardessential.service.MatchTimerService
import org.junit.After
import org.junit.Assume.assumeTrue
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
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/**
 * L'immagine "Nuova partita" del negozio, non un controllo: il foglio vero di MainActivity, col padel e quattro
 * nomi finti scritti in "Chi gioca?". Gira solo con `VETRINA=1` e `VETRINA_LINGUA` (`scripts/scheda-play.sh`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w411dp-h923dp-xhdpi")
class VetrinaDellaPreparazioneTest {
    private val lingua: String? = System.getenv("VETRINA_LINGUA")
    private val app: ScoreboardEssentialApplication get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        assumeTrue("solo con VETRINA=1 e una lingua", System.getenv("VETRINA") == "1" && lingua != null)
        RuntimeEnvironment.setQualifiers("+$lingua-xxhdpi")
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        istanza(db)
        preferenze("app_prefs").edit().putBoolean("onboarding_completed", true).commit()
        preferenze("match_settings_prefs").edit().putString("active_sport", SportRegistry.PADEL).commit()
    }

    @After
    fun tearDown() {
        if (::db.isInitialized) db.close()
        istanza(null)
    }

    private fun preferenze(nome: String) = app.getSharedPreferences(nome, Context.MODE_PRIVATE)

    private fun istanza(valore: AppDatabase?) {
        AppDatabase::class.java
            .getDeclaredField("instance")
            .apply { isAccessible = true }
            .set(null, valore)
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

    private fun lasciaGirare() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

    private fun campi(vista: View): List<EditText> =
        when (vista) {
            is EditText -> listOf(vista)
            is ViewGroup -> (0 until vista.childCount).flatMap { campi(vista.getChildAt(it)) }
            else -> emptyList()
        }

    @Test
    fun nuovaPartita() {
        val servizio = Robolectric.buildService(MatchTimerService::class.java).create().get()
        shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(servizio, MatchTimerService::class.java),
            servizio.onBind(null),
        )
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        attendi("lo sport") { app.motore().activeSport.value == SportRegistry.PADEL }
        val pagina = Robolectric.buildActivity(ChiGiocaActivity::class.java, ChiGiocaActivity.intent(app, 1, 1)).setup().get()
        val nomi = listOf("Rossi", "Bianchi", "Verdi", "Neri")
        campi(pagina.findViewById(R.id.names_fields)).zip(nomi).forEach { (campo, nome) -> campo.setText(nome) }
        pagina.findViewById<View>(R.id.names_save_button).performClick()
        attendi("i nomi") {
            app
                .motore()
                .team2Players.value
                ?.size == 2
        }
        activity.findViewById<View>(R.id.match_sheet_button).performClick()
        lasciaGirare()
        // L'orologio collegato, come nelle altre immagini.
        mostraLoStatoDellOrologio(activity.findViewById(R.id.watch_status), collegato = true)
        lasciaGirare()

        val radice = activity.window.decorView
        val immagine = Bitmap.createBitmap(radice.width, radice.height, Bitmap.Config.ARGB_8888)
        radice.draw(Canvas(immagine))
        val file = File("build/vetrina/$lingua/nuova-partita.png")
        file.parentFile!!.mkdirs()
        FileOutputStream(file).use { immagine.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Le schermate delle partite a piu' set, da guardare: scelta, fine del set unico, secondo set, super tie-break, storico. */
    @Test
    fun partiteAPiuSet() {
        val servizio = Robolectric.buildService(MatchTimerService::class.java).create().get()
        shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(servizio, MatchTimerService::class.java),
            servizio.onBind(null),
        )
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val viewModel = app.motore()
        attendi("lo sport") { viewModel.activeSport.value == SportRegistry.PADEL }

        fun gioca(vararg lati: Int) = lati.forEach { lato -> repeat(4) { viewModel.addScore(lato) } }

        fun finestra(
            bottone: Int,
            nome: String,
        ): AlertDialog {
            activity.findViewById<View>(bottone).performClick()
            lasciaGirare()
            return (ShadowDialog.getLatestDialog() as AlertDialog).also {
                fotografa(
                    "set/$nome",
                    activity.window.decorView,
                    it.window!!.decorView,
                )
            }
        }

        fun tabellone(nome: String) {
            lasciaGirare()
            mostraLoStatoDellOrologio(activity.findViewById(R.id.watch_status), collegato = true)
            lasciaGirare()
            fotografa("set/$nome", activity.window.decorView)
        }
        activity.findViewById<View>(R.id.match_sheet_button).performClick()
        tabellone("1-nuova-partita")
        finestra(R.id.rule_sets_row, "2-scelta").dismiss()
        activity.findViewById<View>(R.id.go_to_scoreboard_button).performClick()
        gioca(1, 1, 2, 1, 2, 1, 2, 1, 1)
        lasciaGirare()
        finestra(R.id.reset_scores_button, "3-fine-del-set").dismiss()
        viewModel.continuaAlMeglioDiTre()
        gioca(1, 2, 2)
        viewModel.addScore(1)
        tabellone("4-secondo-set")
        viewModel.discardMatch()
        attendi("lo scarto") { viewModel.inPreparazione() }
        viewModel.scegliISet(SetFormat.BEST_OF_3_SUPER)
        attendi("i set") { viewModel.formatoDeiSet() == SetFormat.BEST_OF_3_SUPER }
        gioca(1, 1, 2, 1, 2, 1, 2, 1, 1)
        gioca(2, 2, 1, 2, 1, 2, 2, 1, 1, 2)
        repeat(7) { viewModel.addScore(1) }
        repeat(5) { viewModel.addScore(2) }
        tabellone("5-super-tie-break")
        activity.findViewById<View>(R.id.match_sheet_button).performClick()
        tabellone("6-registro")
        repeat(3) { viewModel.addScore(1) }
        lasciaGirare()
        finestra(R.id.reset_scores_button, "7-fine-super").getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        attendi("il salvataggio") { viewModel.inPreparazione() }
        val storico = Robolectric.buildActivity(MatchHistoryActivity::class.java).setup().get()
        lasciaGirare()
        Thread.sleep(300)
        lasciaGirare()
        storico.findViewById<View>(R.id.match_card).performClick()
        lasciaGirare()
        fotografa("set/8-storico", storico.window.decorView)
    }

    /** La schermata, e sopra (al centro, sul velo) la finestra se c'e'. */
    private fun fotografa(
        nome: String,
        sotto: View,
        sopra: View? = null,
    ) {
        val immagine = Bitmap.createBitmap(sotto.width, sotto.height, Bitmap.Config.ARGB_8888)
        val tela = Canvas(immagine)
        sotto.draw(tela)
        sopra?.let {
            tela.drawColor(0x99000000.toInt())
            tela.translate((sotto.width - it.width) / 2f, (sotto.height - it.height) / 2f)
            it.draw(tela)
        }
        val file = File("build/vetrina/$lingua/$nome.png")
        file.parentFile!!.mkdirs()
        FileOutputStream(file).use { immagine.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
