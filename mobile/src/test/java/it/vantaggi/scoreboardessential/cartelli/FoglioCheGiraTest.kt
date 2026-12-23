package it.vantaggi.scoreboardessential.cartelli

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.shared.cartelli.FoglioCheGira
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * Il foglio che gira, fotogramma per fotogramma: ogni faccia e' un colore pieno, e quello che si vede si legge dai
 * pixel. Il Choreographer e' fermo e si avanza a mano, se no Robolectric porta ogni animazione in fondo in un colpo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w411dp-h923dp-mdpi")
class FoglioCheGiraTest {
    private lateinit var activity: Activity
    private lateinit var foglio: FoglioCheGira
    private lateinit var faccia: TextView
    private val fotogramma = Duration.ofMillis(10)

    @Before
    fun monta() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(fotogramma)
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.Theme_ScoreboardEssential)
        val radice = View.inflate(activity, R.layout.content_scoreboard_live, null)
        foglio = radice.findViewById(R.id.team1_foglio)
        (foglio.parent as android.view.ViewGroup).removeView(foglio)
        foglio.removeAllViews()
        faccia = TextView(activity)
        foglio.addView(faccia, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        activity.setContentView(FrameLayout(activity).apply { addView(foglio, FrameLayout.LayoutParams(LARGO, ALTO)) })
        passa(50)
        gira(ROSSO, FoglioCheGira.FERMO)
        passa(50)
    }

    @After
    fun smonta() {
        ShadowChoreographer.setPaused(false)
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    private fun passa(millisecondi: Int) =
        repeat(millisecondi / 10) {
            shadowOf(Looper.getMainLooper()).idleFor(fotogramma)
            foglio.draw(Canvas(Bitmap.createBitmap(LARGO, ALTO, Bitmap.Config.ARGB_8888)))
        }

    private fun gira(
        colore: Int,
        verso: Int,
    ) = foglio.cambia(colore, verso) { faccia.setBackgroundColor(colore) }

    /** Il colore che si vede a [altezza] (0 in alto, 1 in basso), al centro. L'ombra lo scurisce: si guarda la tinta. */
    private fun siVede(altezza: Double): Int {
        val b = Bitmap.createBitmap(LARGO, ALTO, Bitmap.Config.ARGB_8888)
        foglio.draw(Canvas(b))
        val p = b.getPixel(LARGO / 2, (altezza * (ALTO - 1)).toInt())
        val massimo = maxOf(Color.red(p), Color.green(p), Color.blue(p))
        return when (massimo) {
            Color.red(p) -> ROSSO
            Color.green(p) -> VERDE
            else -> BLU
        }
    }

    @Test
    fun `avanti il foglio vecchio si alza e scopre il nuovo dal basso`() {
        gira(VERDE, FoglioCheGira.AVANTI)
        assertTrue(foglio.gira)
        assertEquals("all'inizio si vede ancora il vecchio, fino in fondo", ROSSO, siVede(0.9))
        assertEquals(
            "ma sotto c'e' gia' la faccia nuova, per tocchi e TalkBack",
            VERDE,
            (faccia.background as android.graphics.drawable.ColorDrawable).color,
        )
        passa(200)
        assertEquals("a meta' in basso si vede il nuovo", VERDE, siVede(0.95))
        assertEquals("e in alto il vecchio, attaccato agli anelli", ROSSO, siVede(0.05))
        passa(300)
        assertFalse(foglio.gira)
        assertEquals(VERDE, siVede(0.05))
    }

    @Test
    fun `indietro il foglio nuovo scende dall'alto e copre il vecchio`() {
        gira(VERDE, FoglioCheGira.INDIETRO)
        assertEquals("all'inizio si vede il vecchio", ROSSO, siVede(0.9))
        passa(100)
        assertEquals("scende il nuovo dall'alto", VERDE, siVede(0.05))
        assertEquals("e in basso resta il vecchio", ROSSO, siVede(0.95))
        passa(400)
        assertFalse(foglio.gira)
        assertEquals(VERDE, siVede(0.95))
    }

    @Test
    fun `il giro dura duration_flip e l'angolo non torna mai indietro`() {
        assertEquals(400, activity.resources.getInteger(R.integer.duration_flip))
        gira(VERDE, FoglioCheGira.AVANTI)
        var prima = foglio.alzata
        var durata = 0
        while (foglio.gira) {
            passa(10)
            durata += 10
            if (foglio.gira) assertTrue("a ${durata}ms da $prima a ${foglio.alzata}", foglio.alzata >= prima)
            prima = foglio.alzata
            check(durata < 1000) { "il giro non finisce" }
        }
        assertTrue("dura $durata ms", durata in 390..430)
    }

    @Test
    fun `annullare a meta' giro riporta giu' lo stesso foglio dall'angolo in cui si trova`() {
        gira(VERDE, FoglioCheGira.AVANTI)
        passa(200)
        val angolo = foglio.alzata
        assertTrue("a meta' ($angolo)", angolo in 0.2f..0.9f)
        gira(ROSSO, FoglioCheGira.INDIETRO)
        assertEquals("nessun salto", angolo, foglio.alzata, 0.001f)
        assertEquals("in alto il foglio che scende e' quello di prima", ROSSO, siVede(0.05))
        assertEquals("in basso c'e' ancora quello scoperto", VERDE, siVede(0.95))
        passa(60)
        assertTrue("sta scendendo", foglio.alzata < angolo)
        passa(400)
        assertFalse(foglio.gira)
        assertEquals(ROSSO, siVede(0.95))
    }

    @Test
    fun `rifare il punto mentre il foglio scende lo rialza dallo stesso angolo`() {
        gira(VERDE, FoglioCheGira.INDIETRO)
        passa(200)
        val angolo = foglio.alzata
        gira(ROSSO, FoglioCheGira.AVANTI)
        assertEquals(angolo, foglio.alzata, 0.001f)
        passa(60)
        assertTrue("sale", foglio.alzata > angolo)
        passa(400)
        assertFalse(foglio.gira)
        assertEquals(ROSSO, siVede(0.95))
    }

    @Test
    fun `tre tocchi rapidi fanno tre giri e in fondo c'e' l'ultimo foglio`() {
        gira(VERDE, FoglioCheGira.AVANTI)
        passa(100)
        gira(BLU, FoglioCheGira.AVANTI)
        assertEquals("il giro nuovo parte dal foglio che c'era sotto", VERDE, siVede(0.9))
        passa(100)
        gira(ROSSO, FoglioCheGira.AVANTI)
        passa(500)
        assertEquals(3, foglio.giriPartiti)
        assertFalse(foglio.gira)
        assertEquals(ROSSO, siVede(0.5))
    }

    @Test
    fun `una coda di punti nello stesso fotogramma e' un giro solo, dal foglio che si vedeva`() {
        gira(VERDE, FoglioCheGira.AVANTI)
        gira(BLU, FoglioCheGira.AVANTI)
        assertEquals("si alza il rosso, non il verde che nessuno ha visto", ROSSO, siVede(0.9))
        passa(200)
        assertEquals(BLU, siVede(0.95))
        passa(300)
        assertFalse(foglio.gira)
        // Punto e annulla nello stesso fotogramma: non e' successo niente, e niente gira.
        gira(VERDE, FoglioCheGira.AVANTI)
        gira(BLU, FoglioCheGira.INDIETRO)
        assertFalse(foglio.gira)
        assertEquals(BLU, siVede(0.5))
    }

    @Test
    fun `la stessa faccia riemessa non tocca il giro in corso`() {
        gira(VERDE, FoglioCheGira.AVANTI)
        passa(150)
        val angolo = foglio.alzata
        gira(VERDE, FoglioCheGira.AVANTI)
        assertTrue(foglio.gira)
        assertEquals(angolo, foglio.alzata, 0f)
        assertEquals(1, foglio.giriPartiti)
    }

    @Test
    fun `fermo, animazioni spente e fuori schermo cambiano subito`() {
        gira(VERDE, FoglioCheGira.FERMO)
        assertFalse(foglio.gira)
        assertEquals(VERDE, siVede(0.5))
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        gira(BLU, FoglioCheGira.AVANTI)
        assertFalse(foglio.gira)
        assertEquals(BLU, siVede(0.5))
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        foglio.visibility = View.INVISIBLE
        gira(ROSSO, FoglioCheGira.AVANTI)
        assertFalse(foglio.gira)
        assertEquals(0, foglio.giriPartiti)
    }

    @Test
    fun `ferma chiude il giro e un cambio di misura pure`() {
        gira(VERDE, FoglioCheGira.AVANTI)
        passa(100)
        foglio.ferma()
        assertFalse(foglio.gira)
        assertEquals("resta la faccia nuova", VERDE, siVede(0.05))
        gira(BLU, FoglioCheGira.AVANTI)
        passa(100)
        foglio.layout(0, 0, LARGO - 20, ALTO)
        assertFalse(foglio.gira)
    }

    private companion object {
        const val LARGO = 200
        const val ALTO = 600
        const val ROSSO = Color.RED
        const val VERDE = Color.GREEN
        const val BLU = Color.BLUE
    }
}
