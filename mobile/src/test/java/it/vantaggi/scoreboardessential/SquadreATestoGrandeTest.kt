package it.vantaggi.scoreboardessential

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Le intestazioni delle squadre nel foglio PARTITA a 360dp, nome e modulo. Dal giro di prove del 28 ottobre
 * 2026: col testo al 200% le due colonne affiancate erano piu' strette di una parola. Dal 150% in su le
 * squadre vanno una sotto l'altra (impilaLeSquadre). Rosso se un'intestazione va a capo dentro una
 * parola, o se a testo normale le squadre non sono piu' affiancate.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w360dp-h800dp-xxhdpi")
class SquadreATestoGrandeTest {
    private fun gonfia(scala: Float): View {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val configurazione = Configuration(app.resources.configuration).apply { fontScale = scala }
        val contesto = ContextThemeWrapper(app.createConfigurationContext(configurazione), R.style.Theme_ScoreboardEssential)
        val foglio = LayoutInflater.from(contesto).inflate(R.layout.content_scoreboard_details, null)
        foglio.layoutDirection = View.LAYOUT_DIRECTION_LTR
        impilaLeSquadre(foglio.findViewById(R.id.rosters_row), scala, 360)
        listOf(R.id.team1_roster_label to "Squadra 1", R.id.team2_roster_label to "Squadra 2").forEach { (id, squadra) ->
            foglio.findViewById<TextView>(id).text = squadra
        }
        listOf(R.id.team1_formation, R.id.team2_formation).forEach { id ->
            foglio.findViewById<TextView>(id).apply {
                text = "2-1-1"
                visibility = View.VISIBLE
            }
        }
        val densita = foglio.resources.displayMetrics.density
        foglio.measure(
            View.MeasureSpec.makeMeasureSpec((360 * densita).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        foglio.layout(0, 0, foglio.measuredWidth, foglio.measuredHeight)
        return foglio
    }

    @Test
    fun `le intestazioni delle squadre vanno a capo solo fra le parole`() {
        for (scala in listOf(1f, 1.3f, 2f)) {
            val foglio = gonfia(scala)
            listOf(R.id.team1_roster_label, R.id.team2_roster_label, R.id.team1_formation, R.id.team2_formation).forEach { id ->
                val etichetta = foglio.findViewById<TextView>(id)
                val testo = etichetta.text.toString()
                val layout = etichetta.layout
                for (riga in 0 until layout.lineCount - 1) {
                    assertTrue(
                        "a scala $scala '$testo' va a capo dentro una parola",
                        testo[layout.getLineEnd(riga) - 1].isWhitespace(),
                    )
                }
                assertEquals("a scala $scala '$testo' perde caratteri", testo.length, layout.getLineEnd(layout.lineCount - 1))
            }
        }
    }

    @Test
    fun `a testo normale le squadre restano affiancate, a testo grande una sotto l'altra`() {
        assertEquals(LinearLayout.HORIZONTAL, gonfia(1f).findViewById<LinearLayout>(R.id.rosters_row).orientation)
        assertEquals(LinearLayout.HORIZONTAL, gonfia(1.3f).findViewById<LinearLayout>(R.id.rosters_row).orientation)
        val grande = gonfia(2f)
        val riga = grande.findViewById<LinearLayout>(R.id.rosters_row)
        assertEquals(LinearLayout.VERTICAL, riga.orientation)
        val seconda = riga.getChildAt(1)
        assertEquals("la seconda squadra non e' a tutta larghezza", riga.width, seconda.width)
        assertTrue("la seconda squadra non sta sotto la prima", seconda.top >= riga.getChildAt(0).bottom)
    }

    /** Rosso se a 320dp col testo al 130% le squadre restano affiancate: «Massimiliano» si spezzava in «Massim-iliano». */
    @Test
    fun `su uno schermo stretto le squadre si impilano prima`() {
        fun verso(
            scala: Float,
            larghezza: Int,
        ) = LinearLayout(ApplicationProvider.getApplicationContext()).also { impilaLeSquadre(it, scala, larghezza) }.orientation

        assertEquals(LinearLayout.VERTICAL, verso(1.3f, 320))
        assertEquals(LinearLayout.HORIZONTAL, verso(1.3f, 360))
        assertEquals(LinearLayout.HORIZONTAL, verso(1f, 320))
        assertEquals(LinearLayout.VERTICAL, verso(1.5f, 411))
    }
}
