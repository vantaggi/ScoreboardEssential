package it.vantaggi.scoreboardessential.wear

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import it.vantaggi.scoreboardessential.shared.communication.ConnectionState
import it.vantaggi.scoreboardessential.shared.communication.OptimizedWearDataSync
import it.vantaggi.scoreboardessential.wear.databinding.ActivityMainBinding
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import java.io.File
import java.time.Duration

/**
 * G-7, l'orologio sui token della UI Constitution: pallino pieno e a contorno in ambient, predefiniti
 * delle squadre, quando le cifre girano (mai in ambient, al risveglio e col movimento ridotto), menu senza forme tagliate e senza i colori vecchi.
 *
 * Le prove sulle risorse leggono i file del modulo (il test gira dalla cartella `wear/`); le altre
 * pilotano il quadrante vero con l'orologio iniettato, come AmbientTest.
 */
@RunWith(RobolectricTestRunner::class)
class OrologioG7Test {
    private var ora = 10_000L
    private lateinit var controller: ActivityController<MainActivity>
    private lateinit var viewModel: WearViewModel
    private lateinit var binding: ActivityMainBinding

    @Before
    fun setup() {
        val app = RuntimeEnvironment.getApplication()
        listOf("wear_pending_intents", "wear_last_known_match").forEach { nome ->
            app
                .getSharedPreferences(nome, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val telefono = Mockito.mock(OptimizedWearDataSync::class.java)
        Mockito.`when`(telefono.connectionState).thenReturn(MutableStateFlow(ConnectionState.Disconnected))
        viewModel = WearViewModel(app, telefono, orologio = { SystemClock.uptimeMillis() + 1_000_000L })
        controller = Robolectric.buildActivity(MainActivity::class.java)
        controller.get().orologio = { ora }
        val fabbrica =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel as T
            }
        ViewModelProvider(controller.get(), fabbrica)[WearViewModel::class.java]
        controller.create().start().visible()
        idle()
        val contenuto = controller.get().findViewById<ViewGroup>(android.R.id.content)
        binding = ActivityMainBinding.bind(contenuto.getChildAt(0))
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun attivita() = controller.get()

    private fun passa(millisecondi: Long) {
        ora += millisecondi
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millisecondi))
    }

    private fun stato(
        lato1: String,
        lato2: String = "0",
        servizio: Int = 0,
        slot: Int = 0,
    ) = WearScoreState(
        side1Primary = lato1,
        side1Secondary = "",
        side2Primary = lato2,
        side2Secondary = "",
        periodLabel = "Set 1",
        hasClock = false,
        hasAuxTimer = false,
        attributesScorer = false,
        decrementIsUndo = true,
        sportId = "tennis",
        sportLabel = "",
        sportIds = emptyList(),
        sportLabels = emptyList(),
        matchInProgress = true,
        matchOver = false,
        eventLog = "",
        servingSide = servizio,
        servingSlot = slot,
    )

    private fun applica(stato: WearScoreState) {
        viewModel.applyStateV2(stato)
        idle()
    }

    /** Lo schermo e' acceso e guardato da un po': la guardia del risveglio e' chiusa. */
    private fun schermoGuardato() {
        passa(MainActivity.GUARDIA_RISVEGLIO_MS + 1)
    }

    private fun colore(id: Int) = attivita().getColor(id)

    private fun risorsaDelDisegno(vista: View): Int = shadowOf(vista.background).createdFromResId

    // --- Pallino del servizio ---

    @Test
    fun `il pallino del servizio e' pieno fuori dall'ambient, uno solo o due`() {
        applica(stato("0", servizio = 1, slot = 1))
        assertEquals(View.VISIBLE, binding.team1ServeDot.visibility)
        assertEquals(View.GONE, binding.team1ServeDotSecond.visibility)
        assertEquals(R.drawable.bg_serving_dot, risorsaDelDisegno(binding.team1ServeDot))
        assertEquals(0xFFFFFFFF.toInt(), colore(R.color.accent_default))

        applica(stato("0", servizio = 2, slot = 2))
        assertEquals(View.VISIBLE, binding.team2ServeDot.visibility)
        assertEquals(View.VISIBLE, binding.team2ServeDotSecond.visibility)
        assertEquals(R.drawable.bg_serving_dot, risorsaDelDisegno(binding.team2ServeDot))
        assertEquals(R.drawable.bg_serving_dot, risorsaDelDisegno(binding.team2ServeDotSecond))
    }

    @Test
    fun `in ambient il pallino non ha colore ne' riempimento e all'uscita torna pieno`() {
        applica(stato("0", servizio = 2, slot = 2))

        attivita().applyAmbient(true)
        idle()

        listOf(binding.team2ServeDot, binding.team2ServeDotSecond).forEach {
            assertEquals("resta visibile: dice chi serve", View.VISIBLE, it.visibility)
            assertEquals(R.drawable.bg_serving_dot_ambient, risorsaDelDisegno(it))
        }

        attivita().applyAmbient(false)
        idle()
        listOf(binding.team2ServeDot, binding.team2ServeDotSecond).forEach {
            assertEquals(R.drawable.bg_serving_dot, risorsaDelDisegno(it))
        }
    }

    @Test
    fun `il disegno del pallino in ambient e' solo un contorno bianco e l'altro ha il riempimento`() {
        val senzaCommenti = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
        val ambient = File("src/main/res/drawable/bg_serving_dot_ambient.xml").readText().replace(senzaCommenti, "")
        val normale = File("src/main/res/drawable/bg_serving_dot.xml").readText().replace(senzaCommenti, "")

        assertFalse("in ambient nessun riempimento", ambient.contains("<solid"))
        assertTrue(ambient.contains("<stroke"))
        assertTrue(ambient.contains("@color/text_on_watch"))
        assertTrue(normale.contains("<solid android:color=\"@color/accent_default\""))
    }

    @Test
    fun `falsificazione, se il pallino restasse pieno in ambient il controllo lo vede`() {
        // Lo stesso controllo del test sopra, applicato a un disegno sbagliato di proposito.
        val sbagliato = "<shape><solid android:color=\"@color/accent_default\" /></shape>"
        assertTrue(sbagliato.contains("<solid"))
        assertNotEquals(R.drawable.bg_serving_dot, R.drawable.bg_serving_dot_ambient)
    }

    // --- Colori predefiniti delle squadre ---

    private fun barra(vista: View) = vista.background as BarraDiSquadra

    @Test
    fun `le strisce partono arancio e celeste, la seconda in due tratti, e il colore mandato dal telefono vince`() {
        assertEquals(0xFFFF8A1F.toInt(), barra(binding.team1Stripe).colore)
        assertEquals(0xFF86CDF2.toInt(), barra(binding.team2Stripe).colore)
        assertFalse("il lato 1 e' intero", barra(binding.team1Stripe).spezzata)
        assertTrue("il lato 2 e' spezzato", barra(binding.team2Stripe).spezzata)

        viewModel.setTeamColor(1, 0xFFFFD600.toInt())
        idle()
        assertEquals(0xFFFFD600.toInt(), barra(binding.team1Stripe).colore)
        viewModel.setTeamColor(2, 0xFFFFD600.toInt())
        idle()
        assertTrue("col colore nuovo resta spezzata", barra(binding.team2Stripe).spezzata)
    }

    // --- Quando le cifre girano (come girano: CifraCheGiraTest) ---

    @Test
    fun `le due colonne hanno la stessa misura con qualunque punteggio`() {
        applica(stato("0"))
        val prima = binding.team1Score.width
        assertTrue(prima > 0)
        applica(stato("AV", "40"))
        assertEquals(prima, binding.team1Score.width)
        assertEquals(prima, binding.team2Score.width)
    }

    @Test
    fun `sul quadrante il foglio gira quando lo schermo e' guardato`() {
        applica(stato("0"))
        schermoGuardato()
        val prima = attivita().giriAvviati

        applica(stato("15"))

        assertEquals("15", binding.team1Score.text.toString())
        assertEquals("un giro, sulla cifra che e' cambiata", prima + 1, attivita().giriAvviati)
    }

    @Test
    fun `in ambient il punteggio cambia ma niente si muove`() {
        applica(stato("0"))
        schermoGuardato()
        attivita().applyAmbient(true)
        idle()
        val prima = attivita().giriAvviati

        applica(stato("15"))

        assertEquals("15", binding.team1Score.text.toString())
        assertEquals("in ambient nessun giro", prima, attivita().giriAvviati)
        assertFalse(binding.team1Foglio.gira)
    }

    @Test
    fun `col movimento ridotto il quadrante cambia la cifra senza girare`() {
        Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        applica(stato("0"))
        schermoGuardato()
        val prima = attivita().giriAvviati

        applica(stato("15"))

        assertEquals("15", binding.team1Score.text.toString())
        assertEquals(prima, attivita().giriAvviati)
    }

    @Test
    fun `al risveglio il punteggio nuovo compare senza girare, dopo la guardia si`() {
        applica(stato("0"))
        schermoGuardato()
        attivita().applyAmbient(true)
        attivita().applyAmbient(false)
        val prima = attivita().giriAvviati

        // Dentro i 500ms dall'uscita dall'ambient: e' cio' che e' successo mentre non si guardava.
        applica(stato("15"))
        assertEquals("15", binding.team1Score.text.toString())
        assertEquals("niente animazione al risveglio", prima, attivita().giriAvviati)

        passa(MainActivity.GUARDIA_RISVEGLIO_MS)
        applica(stato("30"))
        assertEquals("passata la guardia il giro c'e'", prima + 1, attivita().giriAvviati)
    }

    @Test
    fun `all'apertura la cifra che arriva subito non gira`() {
        // Nessuna schermoGuardato(): siamo ancora nei 500ms dall'onStart.
        applica(stato("30", "15"))

        assertEquals("30", binding.team1Score.text.toString())
        assertEquals(0, attivita().giriAvviati)
    }

    @Test
    fun `le cifre restano regioni live polite e il lato dice nome e valore`() {
        listOf(binding.team1Score, binding.team2Score).forEach {
            assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, it.accessibilityLiveRegion)
        }
        viewModel.setTeamNames("Rossi", "Blu")
        applica(stato("30", "15"))

        val lato1 = binding.team1Container.contentDescription.toString()
        assertTrue(lato1, lato1.startsWith("Rossi, 30"))
        assertTrue(
            binding.team2Container.contentDescription
                .toString()
                .startsWith("Blu, 15"),
        )
    }
}
