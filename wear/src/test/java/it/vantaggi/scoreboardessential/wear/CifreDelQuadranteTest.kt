package it.vantaggi.scoreboardessential.wear

import android.graphics.Typeface
import android.os.Looper
import android.os.SystemClock
import android.text.TextPaint
import android.view.ViewGroup
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import it.vantaggi.scoreboardessential.shared.communication.ConnectionState
import it.vantaggi.scoreboardessential.shared.communication.OptimizedWearDataSync
import it.vantaggi.scoreboardessential.wear.databinding.ActivityMainBinding
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import it.vantaggi.scoreboardessential.shared.R as SharedR

/**
 * Le cifre del quadrante sono in Anton, come sui cartelli del telefono, a dimensione fissa: qui si misura che
 * ogni punteggio stia nella sua colonna, sul quadrante vero, con la grafica nativa e il file vero del carattere.
 * Fino al 23 dicembre 2026 erano nel condensato di sistema, perche' Inter non entrava (G-1b): Anton e' stretto
 * quanto quello, con la dimensione piena, e in piu' e' lo stesso segno su telefono e polso.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CifreDelQuadranteTest {
    private fun verifica(
        conCronometro: Boolean,
        dp: Float,
        testi: List<String>,
    ) {
        val app = RuntimeEnvironment.getApplication()
        val telefono = Mockito.mock(OptimizedWearDataSync::class.java)
        Mockito.`when`(telefono.connectionState).thenReturn(MutableStateFlow(ConnectionState.Disconnected))
        val viewModel = WearViewModel(app, telefono, orologio = { SystemClock.uptimeMillis() + 1_000_000L })
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        val fabbrica =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel as T
            }
        ViewModelProvider(controller.get(), fabbrica)[WearViewModel::class.java]
        controller.create().start().visible()
        shadowOf(Looper.getMainLooper()).idle()
        val stato = statoPadel(emptyList())
        viewModel.applyStateV2(if (conCronometro) stato.copy(hasClock = true, sportId = "football", servingSide = 0) else stato)
        shadowOf(Looper.getMainLooper()).idle()
        val contenuto = controller.get().findViewById<ViewGroup>(android.R.id.content)
        val binding = ActivityMainBinding.bind(contenuto.getChildAt(0))
        val cifra = binding.team1Score
        val densita = app.resources.displayMetrics.density

        assertEquals("il corpo delle cifre", dp, cifra.textSize / densita, 0.01f)
        // La vista le disegna davvero in Anton: la stessa larghezza del file, diversa dal carattere di sistema.
        val anton = TextPaint(cifra.paint).apply { typeface = ResourcesCompat.getFont(app, SharedR.font.anton_cifre) }
        val sistema = TextPaint(cifra.paint).apply { typeface = Typeface.DEFAULT_BOLD }
        assertEquals("le cifre non sono in Anton", anton.measureText("40"), cifra.paint.measureText("40"), 0.01f)
        assertTrue(cifra.paint.measureText("40") < sistema.measureText("40") * 0.9f)
        testi.forEach {
            val largo = cifra.paint.measureText(it)
            assertTrue("$it e' largo ${largo / densita}dp nella colonna da ${cifra.width / densita}dp", largo <= cifra.width)
        }
        // La cifra sta in piedi per intero nel suo foglio, che in volo deve contenerla tutta.
        val alta = cifra.paint.fontMetrics.let { it.descent - it.ascent }
        assertTrue("la cifra e' alta ${alta / densita}dp nel foglio da ${cifra.height / densita}dp", alta <= cifra.height)
    }

    private val racchetta = listOf("0", "15", "30", "40", "AV", "PV", "10", "88")
    private val calcio = listOf("0", "7", "10", "12", "20", "88")

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight-xhdpi")
    fun `tondo da 192dp, ogni punteggio sta nella colonna`() = verifica(false, 58f, racchetta)

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight-xhdpi")
    fun `tondo da 192dp nel calcio, ogni punteggio sta nella colonna`() = verifica(true, 66f, calcio)

    @Test
    @Config(qualifiers = "w227dp-h227dp-round-notnight-xhdpi")
    fun `tondo da 227dp, ogni punteggio sta nella colonna`() = verifica(false, 68f, racchetta)

    @Test
    @Config(qualifiers = "w227dp-h227dp-round-notnight-xhdpi")
    fun `tondo da 227dp nel calcio, ogni punteggio sta nella colonna`() = verifica(true, 78f, calcio)

    @Test
    @Config(qualifiers = "w180dp-h180dp-notround-notnight-xhdpi")
    fun `quadrato da 180dp, ogni punteggio sta nella colonna`() = verifica(false, 58f, racchetta)

    @Test
    @Config(qualifiers = "w180dp-h180dp-notround-notnight-xhdpi")
    fun `quadrato da 180dp nel calcio, ogni punteggio sta nella colonna`() = verifica(true, 66f, calcio)
}
