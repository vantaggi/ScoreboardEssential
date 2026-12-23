package it.vantaggi.scoreboardessential.wear

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import it.vantaggi.scoreboardessential.shared.communication.ConnectionState
import it.vantaggi.scoreboardessential.shared.communication.OptimizedWearDataSync
import it.vantaggi.scoreboardessential.wear.databinding.ActivityMainBinding
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
 * Il rotolo del punteggio guardato a fotogrammi sul quadrante vero, un'immagine ogni [PASSO] ms
 * ("Evaluating motion" della UI Constitution): il primo fotogramma e' il quadrante di prima e l'ultimo
 * quello che si avrebbe senza animazione, pixel per pixel; due cifre non si vedono mai insieme; niente
 * di quello che sta intorno viene coperto; interrotto in qualunque punto finisce sempre giusto.
 * Con `TAVOLE=1` scrive i fotogrammi in `wear/build/rotolo/<forma>/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RotoloAFotogrammiTest {
    private var ora = 10_000L
    private lateinit var controller: ActivityController<MainActivity>
    private lateinit var viewModel: WearViewModel
    private lateinit var binding: ActivityMainBinding

    @After
    fun chiudi() {
        if (::controller.isInitialized && !controller.get().isDestroyed) controller.pause().stop().destroy()
    }

    private class Fotogramma(
        val ms: Long,
        val pixel: IntArray,
        val vecchia: Float,
        val nuova: Float,
    )

    private fun apri() {
        // Senza, sotto Robolectric il looper porta ogni animazione alla fine in un colpo solo.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(PASSO))
        val app = RuntimeEnvironment.getApplication()
        listOf("wear_pending_intents", "wear_last_known_match").forEach {
            app
                .getSharedPreferences(it, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
        scala(1f)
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
        idle()
        binding = ActivityMainBinding.bind(controller.get().findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
    }

    private fun scala(valore: Float) =
        Settings.Global.putFloat(
            RuntimeEnvironment.getApplication().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            valore,
        )

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun passa(ms: Long) {
        ora += ms
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    }

    private fun stato(
        a: String,
        b: String,
        calcio: Boolean,
    ) = WearScoreState(
        side1Primary = a,
        side1Secondary = if (calcio) "" else "6-4 · 4-3",
        side2Primary = b,
        side2Secondary = "",
        periodLabel = if (calcio) "" else "Set 2",
        hasClock = calcio,
        hasAuxTimer = calcio,
        attributesScorer = calcio,
        decrementIsUndo = !calcio,
        sportId = if (calcio) "football" else "padel",
        sportLabel = "",
        sportIds = emptyList(),
        sportLabels = emptyList(),
        matchInProgress = true,
        matchOver = false,
        eventLog = "",
        servingSide = if (calcio) 0 else 1,
        servingSlot = if (calcio) 0 else 2,
    )

    private fun applica(stato: WearScoreState) {
        viewModel.applyStateV2(stato)
        idle()
    }

    /** Lo stesso stato senza movimento, a schermo fermo: il quadrante di riferimento. */
    private fun fermo(stato: WearScoreState): IntArray {
        scala(0f)
        applica(stato)
        scala(1f)
        passa(1_000)
        return scatta()
    }

    private fun scatta(): IntArray {
        val decor = controller.get().window.decorView
        // Come fa il sistema a ogni fotogramma: prima si impagina quello che lo chiede, poi si disegna.
        if (decor.isLayoutRequested) {
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(decor.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(decor.height, View.MeasureSpec.EXACTLY),
            )
            decor.layout(decor.left, decor.top, decor.right, decor.bottom)
        }
        decor.viewTreeObserver.dispatchOnPreDraw()
        val foto = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        Canvas(foto).apply {
            drawColor(Color.BLACK)
            decor.draw(this)
        }
        return IntArray(foto.width * foto.height).also {
            foto.getPixels(it, 0, foto.width, 0, 0, foto.width, foto.height)
            foto.recycle()
        }
    }

    /** I testi con una cifra nella colonna del lato 1: la cifra vera e, durante il rotolo, il fantasma. */
    private fun fantasmi(cifra: TextView): List<TextView> {
        val colonna = cifra.parent as ViewGroup
        return (0 until colonna.childCount).map { colonna.getChildAt(it) }.filterIsInstance<TextView>().filter {
            it !== cifra && it.id == View.NO_ID
        }
    }

    private fun gira(durata: Long = 320L): List<Fotogramma> {
        val cifra = binding.team1Score
        return (0..durata / PASSO).map { n ->
            if (n > 0) passa(PASSO)
            val copie = fantasmi(cifra)
            assertTrue("mai piu' di un fantasma: ${copie.size}", copie.size <= 1)
            Fotogramma(n * PASSO, scatta(), copie.firstOrNull()?.alpha ?: 0f, cifra.alpha)
        }
    }

    private fun diversi(
        a: IntArray,
        b: IntArray,
    ) = a.indices.count { a[it] != b[it] }

    private fun scrivi(
        nome: String,
        fotogrammi: List<Fotogramma>,
    ) {
        if (System.getenv("TAVOLE") != "1") return
        val decor = controller.get().window.decorView
        val forma = RuntimeEnvironment.getQualifiers().substringBefore("-notlong")
        fotogrammi.forEach { f ->
            val file = File("build/rotolo/$forma/$nome-%03d.png".format(f.ms))
            file.parentFile!!.mkdirs()
            val foto = Bitmap.createBitmap(f.pixel, decor.width, decor.height, Bitmap.Config.ARGB_8888)
            FileOutputStream(file).use { foto.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun controlla(
        prima: String,
        dopo: String,
        calcio: Boolean = false,
        altro: String = if (calcio) "10" else "40",
    ) {
        val nome = "$prima-$dopo"
        val arrivo = fermo(stato(dopo, altro, calcio))
        val partenza = fermo(stato(prima, altro, calcio))
        binding.team1Score.visibility = View.INVISIBLE
        val intorno = scatta()
        binding.team1Score.visibility = View.VISIBLE
        idle()
        assertEquals("$nome: il riferimento si ripete uguale", 0, diversi(partenza, scatta()))

        applica(stato(dopo, altro, calcio))
        val film = gira()
        scrivi(nome, film)

        val largo =
            controller
                .get()
                .window.decorView.width
        assertEquals("$nome: il primo fotogramma e' il quadrante di prima", 0, diversi(partenza, film.first().pixel))
        assertEquals("$nome: l'ultimo e' il quadrante senza animazione", 0, diversi(arrivo, film.last().pixel))
        film.forEach { f ->
            assertTrue("$nome a ${f.ms}: due cifre insieme (${f.vecchia}, ${f.nuova})", f.vecchia == 0f || f.nuova == 0f)
            val coperti = intorno.indices.count { intorno[it] != Color.BLACK && f.pixel[it] != intorno[it] }
            val dove = intorno.indices.firstOrNull { intorno[it] != Color.BLACK && f.pixel[it] != intorno[it] }
            assertEquals("$nome a ${f.ms}: copre quello che sta intorno, da ${dove?.let { it % largo to it / largo }}", 0, coperti)
        }
        val fine = film.first { it.nuova == 1f && it.ms > 0 }.ms
        assertTrue("$nome: finisce a $fine ms, attesi 260 piu' un fotogramma", fine in 240L..290L)
        // Il movimento non torna mai indietro: la vecchia solo svanisce, la nuova solo compare.
        film.zipWithNext { a, b ->
            assertTrue("$nome a ${b.ms}: la vecchia ricompare", b.vecchia <= a.vecchia)
            if (a.ms > 0) assertTrue("$nome a ${b.ms}: la nuova sparisce", b.nuova >= a.nuova)
        }
    }

    private fun tutti() {
        apri()
        controlla("15", "30")
        controlla("30", "15")
        controlla("40", "AV")
        controlla("AV", "40")
        controlla("9", "10", calcio = true)
        controlla("10", "9", calcio = true)
        controlla("28", "29", calcio = true)
        // Con le sigle delle coppie al posto dei pallini, anche quelle da quattro lettere.
        viewModel.applicaCoppie(CoppieDalTelefono(rosa1 = listOf("Rossi", "Bianchi"), rosa2 = listOf("Verdi", "Neri")))
        idle()
        controlla("30", "40", altro = "15")
        controlla("40", "0", altro = "15")
    }

    @Test
    @Config(qualifiers = "it-w192dp-h192dp-small-round-hdpi")
    fun `tondo piccolo, ogni fotogramma del rotolo e' pulito`() = tutti()

    @Test
    @Config(qualifiers = "it-w227dp-h227dp-small-round-xhdpi")
    fun `tondo grande, ogni fotogramma del rotolo e' pulito`() = tutti()

    @Test
    @Config(qualifiers = "it-w180dp-h180dp-small-notround-hdpi")
    fun `quadrato, ogni fotogramma del rotolo e' pulito`() = tutti()

    @Test
    @Config(qualifiers = "it-w192dp-h192dp-small-round-hdpi", fontScale = 1.24f)
    fun `col carattere grande ogni fotogramma del rotolo e' pulito`() = tutti()

    @Test
    @Config(qualifiers = "it-w192dp-h192dp-small-round-hdpi")
    fun `interrotto in qualunque punto finisce sul punteggio giusto`() {
        apri()
        val trenta = fermo(stato("30", "40", false))
        val zero = fermo(stato("0", "40", false))
        for (quando in listOf(1L, 30L, 60L, 90L, 105L, 130L, 180L, 240L, 258L)) {
            fermo(stato("0", "40", false))
            applica(stato("15", "40", false))
            passa(quando)
            assertEquals("a $quando il rotolo deve essere in corso", 1, fantasmi(binding.team1Score).size)
            applica(stato("30", "40", false))
            gira().forEach { f ->
                assertTrue("dopo $quando, a ${f.ms}: due cifre insieme", f.vecchia == 0f || f.nuova == 0f)
            }
            assertEquals("avanti, interrotto a $quando", 0, diversi(trenta, scatta()))

            // Il ritorno a meta' corsa: un punto e subito l'annulla.
            fermo(stato("0", "40", false))
            applica(stato("15", "40", false))
            passa(quando)
            applica(stato("0", "40", false))
            gira()
            assertEquals("annullato a $quando", 0, diversi(zero, scatta()))
        }
    }

    @Test
    @Config(qualifiers = "it-w192dp-h192dp-small-round-hdpi")
    fun `cinque cambi di fila in mezzo secondo lasciano una cifra sola e nessun fantasma`() {
        apri()
        val arrivo = fermo(stato("5", "0", true))
        fermo(stato("0", "0", true))
        (1..5).forEach {
            applica(stato("$it", "0", true))
            passa(90)
            assertTrue(fantasmi(binding.team1Score).size <= 1)
        }
        passa(400)
        assertEquals(0, fantasmi(binding.team1Score).size)
        assertEquals(0, diversi(arrivo, scatta()))
    }

    @Test
    @Config(qualifiers = "it-w192dp-h192dp-small-round-hdpi")
    fun `polso abbassato a meta' rotolo, in ambient la cifra e' gia' ferma e intera`() {
        for (quando in listOf(20L, 60L, 100L, 150L, 250L)) {
            apri()
            fermo(stato("15", "40", false))
            applica(stato("30", "40", false))
            passa(quando)
            assertEquals("a $quando il rotolo deve essere in corso", 1, fantasmi(binding.team1Score).size)
            controller.get().applyAmbient(true)
            idle()
            val cifra = binding.team1Score
            assertEquals("a $quando", 0, fantasmi(cifra).size)
            assertEquals("a $quando", 1f, cifra.alpha, 0f)
            assertEquals("a $quando", 0f, cifra.translationY, 0f)
            assertEquals("30", cifra.text.toString())
            controller.pause().stop().destroy()
        }
    }

    private companion object {
        const val PASSO = 10L
    }
}
