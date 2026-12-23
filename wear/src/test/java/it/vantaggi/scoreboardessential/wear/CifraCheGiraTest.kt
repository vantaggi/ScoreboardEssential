package it.vantaggi.scoreboardessential.wear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import it.vantaggi.scoreboardessential.core.ScoringEvent
import it.vantaggi.scoreboardessential.shared.communication.ConnectionState
import it.vantaggi.scoreboardessential.shared.communication.OptimizedWearDataSync
import it.vantaggi.scoreboardessential.wear.databinding.ActivityMainBinding
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/**
 * Come girano le cifre del quadrante (MOVIMENTI, M2 e M3), sul quadrante vero e al pixel. Il motore e' quello del
 * telefono, con le sue prove (FoglioCheGiraTest): qui si prova l'uso che ne fa l'orologio. Il Choreographer e' fermo
 * e si avanza a mano, se no Robolectric porta ogni animazione in fondo in un colpo.
 *
 * Con TAVOLE=1 lascia i fotogrammi in `build/giro/<forma>/`, da guardare.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w192dp-h192dp-round-notnight-xhdpi")
class CifraCheGiraTest {
    private val fotogramma = Duration.ofMillis(PASSO_MS.toLong())
    private var ora = 10_000L
    private lateinit var controller: ActivityController<MainActivity>
    private lateinit var viewModel: WearViewModel
    private lateinit var binding: ActivityMainBinding

    private val p1 = ScoringEvent.Point(1)
    private val p2 = ScoringEvent.Point(2)

    @Before
    fun monta() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(fotogramma)
        val app = RuntimeEnvironment.getApplication()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val telefono = Mockito.mock(OptimizedWearDataSync::class.java)
        Mockito.`when`(telefono.connectionState).thenReturn(MutableStateFlow(ConnectionState.Connected(1)))
        viewModel = WearViewModel(app, telefono, orologio = { SystemClock.uptimeMillis() + 1_000_000L })
        controller = Robolectric.buildActivity(MainActivity::class.java)
        controller.get().orologio = { ora }
        controller.get().chiediPermessoNotifiche = false
        controller.get().cercaAppTelefono = { false }
        val fabbrica =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel as T
            }
        ViewModelProvider(controller.get(), fabbrica)[WearViewModel::class.java]
        controller
            .create()
            .start()
            .resume()
            .visible()
        passa(100)
        val contenuto = controller.get().findViewById<ViewGroup>(android.R.id.content)
        binding = ActivityMainBinding.bind(contenuto.getChildAt(0))
        ora += MainActivity.GUARDIA_RISVEGLIO_MS + 1
    }

    @After
    fun smonta() = ShadowChoreographer.setPaused(false)

    private fun passa(millisecondi: Int) =
        repeat(millisecondi / PASSO_MS) {
            shadowOf(Looper.getMainLooper()).idleFor(fotogramma)
        }

    private fun applica(
        eventi: List<ScoringEvent>,
        cambia: WearScoreState.() -> WearScoreState = { this },
    ) {
        viewModel.applyStateV2(statoPadel(eventi, set = 3).cambia())
        shadowOf(Looper.getMainLooper()).idle()
        impagina()
    }

    /** Con il Choreographer fermo il layout chiesto dal cambio di testo si fa qui, come al fotogramma vero. */
    private fun impagina() {
        val decor = controller.get().window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(decor.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(decor.height, View.MeasureSpec.EXACTLY),
        )
        decor.layout(0, 0, decor.width, decor.height)
    }

    private fun schermo(): Bitmap {
        val decor = controller.get().window.decorView
        impagina()
        return Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888).also {
            decor.draw(Canvas(it).apply { drawColor(Color.BLACK) })
        }
    }

    /** Il rettangolo del foglio del [lato] sullo schermo: sinistra, alto, destra, basso. */
    private fun foglio(lato: Int): IntArray {
        val vista = if (lato == 1) binding.team1Foglio else binding.team2Foglio
        val qui = IntArray(2).also(vista::getLocationInWindow)
        return intArrayOf(qui[0], qui[1], qui[0] + vista.width, qui[1] + vista.height)
    }

    /** Le righe con almeno un pixel diverso, e le colonne: quanto dello schermo tocca il giro. */
    private fun diversi(
        a: Bitmap,
        b: Bitmap,
    ): List<Pair<Int, Int>> =
        (0 until a.height).flatMap { y ->
            (0 until a.width).filter { x -> a.getPixel(x, y) != b.getPixel(x, y) }.map { it to y }
        }

    /** La riga del bordo del foglio in volo: la prima dal basso tutta del colore del ferro. */
    private fun rigaDelBordo(
        b: Bitmap,
        lato: Int,
    ): Int {
        val (sinistra, alto, destra, basso) = foglio(lato)
        val ferro = controller.get().getColor(R.color.ferro)
        return (basso downTo alto).firstOrNull { y -> (sinistra + 2 until destra - 2).all { b.getPixel(it, y) == ferro } } ?: -1
    }

    @Test
    fun `avanti il foglio di prima si alza e scopre la cifra nuova, e non tocca nient'altro`() {
        applica(listOf(p2))
        passa(400)
        val prima = schermo()
        applica(listOf(p2, p1))
        assertEquals("la cifra vera e' gia' quella nuova", "15", binding.team1Score.text.toString())
        assertTrue(binding.team1Foglio.gira)
        assertFalse("gira solo il lato che ha segnato", binding.team2Foglio.gira)
        schermo()
        passa(80)
        val inVolo = schermo()
        val bordo = rigaDelBordo(inVolo, 1)
        passa(400)
        val dopo = schermo()
        assertFalse(binding.team1Foglio.gira)

        val (sinistra, alto, destra, basso) = foglio(1)
        assertTrue("il bordo del foglio e' in mezzo: $bordo fra $alto e $basso", bordo in alto + 10 until basso - 10)
        assertTrue("prima e dopo sono diversi", diversi(prima, dopo).isNotEmpty())
        assertTrue(
            "sotto il bordo si vede gia' la cifra nuova",
            (bordo + 2 until basso).all { y -> (sinistra until destra).all { inVolo.getPixel(it, y) == dopo.getPixel(it, y) } },
        )
        val largo =
            3 *
                controller
                    .get()
                    .resources.displayMetrics.density
        assertTrue(
            "il giro resta nella sua scatola: ne' le sigle, ne' la barretta, ne' l'altra cifra",
            diversi(inVolo, dopo).all { (x, y) -> x >= sinistra - largo && x < destra + largo && y in alto until basso },
        )
    }

    @Test
    fun `annullando il foglio torna giu' sopra la cifra di prima`() {
        applica(listOf(p2, p1))
        passa(400)
        val prima = schermo()
        applica(listOf(p2))
        assertTrue(binding.team1Foglio.gira)
        schermo()
        passa(40)
        val inVolo = schermo()
        val bordo = rigaDelBordo(inVolo, 1)
        val (sinistra, alto, destra, basso) = foglio(1)
        assertTrue("il bordo scende: $bordo fra $alto e $basso", bordo in alto until basso)
        assertTrue(
            "sotto il bordo c'e' ancora la cifra di prima",
            (bordo + 2 until basso).all { y -> (sinistra until destra).all { inVolo.getPixel(it, y) == prima.getPixel(it, y) } },
        )
        passa(400)
        assertFalse(binding.team1Foglio.gira)
        assertEquals("0", binding.team1Score.text.toString())
    }

    @Test
    fun `il giro dura duration_flip e il foglio non torna mai indietro`() {
        assertEquals(270, controller.get().resources.getInteger(R.integer.duration_flip))
        applica(emptyList())
        schermo()
        applica(listOf(p1))
        var prima = 0f
        var durata = 0
        while (binding.team1Foglio.gira) {
            passa(PASSO_MS)
            durata += PASSO_MS
            if (binding.team1Foglio.gira) assertTrue("a $durata ms", binding.team1Foglio.alzata >= prima)
            prima = binding.team1Foglio.alzata
            check(durata < 1000) { "il giro non finisce" }
        }
        assertTrue("dura $durata ms", durata in 260..300)
    }

    @Test
    fun `a fine game girano avanti tutti e due i fogli, anche quello che resta a zero`() {
        applica(listOf(p1, p1, p1))
        schermo()
        applica(listOf(p1, p1, p1, p1))
        assertEquals("0", binding.team1Score.text.toString())
        assertTrue("da 40 a 0", binding.team1Foglio.gira)
        assertTrue("da 0 a 0, ma il game e' cambiato", binding.team2Foglio.gira)
        schermo()
        passa(80)
        val inVolo = schermo()
        assertTrue("il foglio e' in volo", rigaDelBordo(inVolo, 1) > 0)
        assertEquals("insieme, alla stessa altezza", rigaDelBordo(inVolo, 1), rigaDelBordo(inVolo, 2))
        passa(400)
        // Annullato, tornano giu' insieme.
        applica(listOf(p1, p1, p1))
        assertTrue(binding.team1Foglio.gira && binding.team2Foglio.gira)
        passa(400)
        assertEquals("40", binding.team1Score.text.toString())
    }

    @Test
    fun `annullare a meta' giro torna allo schermo di prima, uguale al pixel`() {
        applica(listOf(p2))
        passa(400)
        val prima = schermo()
        applica(listOf(p2, p1))
        schermo()
        passa(60)
        schermo()
        applica(listOf(p2))
        passa(400)
        assertFalse(binding.team1Foglio.gira)
        assertEquals(emptyList<Pair<Int, Int>>(), diversi(prima, schermo()))
    }

    @Test
    fun `trenta tocchi a raffica, la cifra e' sempre quella giusta e alla fine non resta niente in volo`() {
        viewModel.setScores(0, 0)
        passa(400)
        repeat(30) {
            binding.team1Container.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("subito, senza aspettare il giro", (it + 1).toString(), binding.team1Score.text.toString())
            if (it % 3 == 0) {
                schermo()
                passa(PASSO_MS)
            }
        }
        passa(400)
        assertFalse(binding.team1Foglio.gira)
        assertEquals("30", binding.team1Score.text.toString())
        assertEquals("nessun bordo rimasto", -1, rigaDelBordo(schermo(), 1))
    }

    @Test
    fun `abbassando il polso a meta' giro il foglio sparisce e resta il contorno della cifra`() {
        applica(listOf(p2))
        passa(400)
        val acceso = accesi(schermo())
        applica(listOf(p2, p1))
        schermo()
        passa(60)
        controller.get().applyAmbient(true)
        assertFalse(binding.team1Foglio.gira)
        val ambient = schermo()
        assertEquals(-1, rigaDelBordo(ambient, 1))
        assertTrue("a contorno si accende meno di meta' dei pixel", accesi(ambient) < acceso / 2)
        controller.get().applyAmbient(false)
        assertFalse("all'uscita niente giro", binding.team1Foglio.gira)
    }

    /** Quanti pixel accesi nelle due scatole delle cifre. */
    private fun accesi(b: Bitmap): Int =
        listOf(1, 2).sumOf { lato ->
            val (sinistra, alto, destra, basso) = foglio(lato)
            (alto until basso).sumOf { y -> (sinistra until destra).count { Color.red(b.getPixel(it, y)) > 64 } }
        }

    @Test
    fun `a schermo spento il giro si chiude`() {
        applica(emptyList())
        schermo()
        applica(listOf(p1))
        assertTrue(binding.team1Foglio.gira)
        controller.pause().stop()
        assertFalse(binding.team1Foglio.gira)
        assertEquals("15", binding.team1Score.text.toString())
    }

    @Test
    fun `cambiare sport non fa girare le cifre`() {
        applica(listOf(p1))
        passa(400)
        val prima = controller.get().giriAvviati
        applica(emptyList()) { copy(hasClock = true, sportId = "football", side1Primary = "3", servingSide = 0) }
        assertEquals("3", binding.team1Score.text.toString())
        assertEquals(prima, controller.get().giriAvviati)
    }

    @Test
    @Config(qualifiers = "it-w227dp-h227dp-round-notnight-xhdpi")
    fun `i fotogrammi del giro da guardare, tondo da 227`() = fotogrammi("227")

    @Test
    fun `i fotogrammi del giro da guardare, tondo da 192`() = fotogrammi("192")

    @Test
    @Config(qualifiers = "it-w180dp-h180dp-notround-notnight-xhdpi")
    fun `i fotogrammi del giro da guardare, quadrato da 180`() = fotogrammi("180")

    /** Avanti, indietro e fine game: ogni fotogramma sta nello schermo e l'ultimo e' fermo. Con TAVOLE=1 si salvano. */
    private fun fotogrammi(forma: String) {
        viewModel.applicaCoppie(CoppieDalTelefono(rosa1 = listOf("Rossi", "Bianchi"), rosa2 = listOf("Verdi", "Neri")))
        val scene =
            listOf(
                "avanti" to (listOf(p1, p2) to listOf(p1, p2, p1)),
                "indietro" to (listOf(p1, p2, p1) to listOf(p1, p2)),
                "game" to (listOf(p1, p1, p1) to listOf(p1, p1, p1, p1)),
            )
        scene.forEach { (nome, stati) ->
            applica(stati.first)
            passa(400)
            schermo()
            applica(stati.second)
            for (ms in 0..280 step PASSO_MS) {
                val b = schermo()
                if (System.getenv("TAVOLE") == "1") {
                    val file = File("build/giro/$forma/$nome-%03d.png".format(ms))
                    file.parentFile!!.mkdirs()
                    FileOutputStream(file).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                passa(PASSO_MS)
            }
            assertFalse(nome, binding.team1Foglio.gira || binding.team2Foglio.gira)
        }
    }

    private companion object {
        const val PASSO_MS = 10
    }
}
