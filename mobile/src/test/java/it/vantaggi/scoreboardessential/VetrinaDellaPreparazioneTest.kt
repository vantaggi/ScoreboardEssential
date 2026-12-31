package it.vantaggi.scoreboardessential

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
}
