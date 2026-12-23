package it.vantaggi.scoreboardessential

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.google.android.material.R as MaterialR
import it.vantaggi.scoreboardessential.shared.R as SharedR

/**
 * I caratteri del telefono (DESIGN.md, Adattamento alla UI Constitution, G-1 e G-1b): Inter per il
 * testo e anche per i punteggi, questi con la feature tnum (cifre tabulari); tre pesi, 400, 500, 600.
 * JetBrains Mono e' uscito dall'app.
 *
 * Si guarda il carattere che la vista usa DAVVERO: la larghezza di una stringa col pennello della
 * vista contro quella del file in res/font. Serve la grafica nativa (con quella di default
 * measureText restituisce un pixel a carattere e non direbbe niente).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w411dp-h923dp-xxhdpi")
class CaratteriDelTelefonoTest {
    private val app: Context get() = ApplicationProvider.getApplicationContext()

    private fun contesto() = ContextThemeWrapper(app, R.style.Theme_ScoreboardEssential)

    private fun carattere(
        id: Int,
        peso: Int? = null,
    ): Typeface {
        val base = ResourcesCompat.getFont(app, id)
        assertNotNull("il carattere ${app.resources.getResourceEntryName(id)} non si carica", base)
        return if (peso == null) base!! else Typeface.create(base!!, peso, false)
    }

    private fun larghezza(
        carattere: Typeface,
        testo: String,
        spaziatura: Float = 0f,
    ): Float =
        Paint()
            .apply {
                typeface = carattere
                textSize = 100f
                letterSpacing = spaziatura
            }.measureText(testo)

    private fun larghezzaDellaVista(
        vista: TextView,
        testo: String,
    ): Float = Paint(vista.paint).apply { textSize = 100f }.measureText(testo)

    private fun gonfia(layout: Int): View {
        val radice = LayoutInflater.from(contesto()).inflate(layout, null)
        radice.layoutDirection = View.LAYOUT_DIRECTION_LTR
        return radice
    }

    @Test
    fun `i tre file di Inter si caricano, hanno pesi diversi e JetBrains Mono non c'e' piu'`() {
        listOf(SharedR.font.inter_regular, SharedR.font.inter_medium, SharedR.font.inter_semibold).forEach { carattere(it) }
        carattere(SharedR.font.inter)
        // Inter e' proporzionale: "iiii" e "MMMM" non misurano uguale (in un monospazio si').
        assertNotEquals(
            larghezza(carattere(SharedR.font.inter_regular), "iiii"),
            larghezza(carattere(SharedR.font.inter_regular), "MMMM"),
            1f,
        )
        // Il peso cambia il disegno: ogni peso e' piu' largo del precedente.
        val regolare = larghezza(carattere(SharedR.font.inter_regular), "Padel")
        val medio = larghezza(carattere(SharedR.font.inter_medium), "Padel")
        val semibold = larghezza(carattere(SharedR.font.inter_semibold), "Padel")
        assertTrue("400 $regolare, 500 $medio", medio > regolare)
        assertTrue("500 $medio, 600 $semibold", semibold > medio)
        // Falsificazione della decisione "JetBrains Mono esce dall'app": ne' i file ne' la famiglia esistono piu'.
        listOf("jetbrains_mono", "jetbrains_mono_bold", "jetbrains_mono_extrabold", "inter_bold", "inter_black").forEach { nome ->
            assertEquals("il carattere $nome non doveva restare in res/font", 0, app.resources.getIdentifier(nome, "font", app.packageName))
        }
    }

    @Test
    fun `chi chiede il grassetto cade sul 600 senza grassetto finto`() {
        // Con tre pesi, textStyle bold (700) sceglie il 600, il piu' vicino: stessa larghezza del file semibold.
        val semibold = larghezza(carattere(SharedR.font.inter_semibold), "Padel 12/09")
        assertEquals(semibold, larghezza(carattere(SharedR.font.inter, 700), "Padel 12/09"), 0.01f)
        assertEquals(semibold, larghezza(carattere(SharedR.font.inter, 600), "Padel 12/09"), 0.01f)
        // Sul 500 non cade: il 600 e' un disegno diverso dal medio.
        assertNotEquals(larghezza(carattere(SharedR.font.inter_medium), "Padel 12/09"), semibold, 0.01f)
    }

    @Test
    fun `senza tnum le cifre di Inter sono proporzionali, con tnum stanno in fila`() {
        val libero =
            Paint().apply {
                typeface = carattere(SharedR.font.inter, 600)
                textSize = 100f
            }
        val tabulare = Paint(libero).apply { fontFeatureSettings = "tnum" }
        // Falsificazione: senza la feature "11" e "88" misurano diverso, ed e' per questo che serve tnum.
        assertNotEquals(libero.measureText("11"), libero.measureText("88"), 1f)
        assertEquals(tabulare.measureText("11"), tabulare.measureText("88"), 0.01f)
        assertEquals(tabulare.measureText("00"), tabulare.measureText("77"), 0.01f)
    }

    @Test
    fun `la scala di Material 3 ha Anton nei titoli grandi e Inter in tutto il resto`() {
        val contesto = contesto()
        val ruoli: List<Int> =
            listOf(
                MaterialR.attr.textAppearanceDisplayLarge,
                MaterialR.attr.textAppearanceDisplayMedium,
                MaterialR.attr.textAppearanceDisplaySmall,
                MaterialR.attr.textAppearanceHeadlineLarge,
                MaterialR.attr.textAppearanceHeadlineMedium,
                MaterialR.attr.textAppearanceHeadlineSmall,
                MaterialR.attr.textAppearanceTitleLarge,
                MaterialR.attr.textAppearanceTitleMedium,
                MaterialR.attr.textAppearanceTitleSmall,
                MaterialR.attr.textAppearanceBodyLarge,
                MaterialR.attr.textAppearanceBodyMedium,
                MaterialR.attr.textAppearanceBodySmall,
                MaterialR.attr.textAppearanceLabelLarge,
                MaterialR.attr.textAppearanceLabelMedium,
                MaterialR.attr.textAppearanceLabelSmall,
            )
        // I primi sei, Display e Headline, sono i titoli dei cartelli.
        ruoli.forEachIndexed { i, attributo ->
            assertEquals(
                "ruolo ${nome(attributo)}",
                if (i <
                    6
                ) {
                    SharedR.font.anton
                } else {
                    SharedR.font.inter
                },
                fontDelRuolo(contesto, attributo),
            )
        }
    }

    private fun nome(
        @AttrRes attributo: Int,
    ) = app.resources.getResourceEntryName(attributo)

    private fun fontDelRuolo(
        contesto: Context,
        @AttrRes attributo: Int,
    ): Int {
        val valore = TypedValue()
        assertTrue("ruolo ${nome(attributo)} non risolto dal tema", contesto.theme.resolveAttribute(attributo, valore, true))
        val stile = contesto.obtainStyledAttributes(valore.resourceId, intArrayOf(android.R.attr.fontFamily))
        try {
            return stile.getResourceId(0, 0)
        } finally {
            stile.recycle()
        }
    }

    @Test
    fun `una TextView del contorno e' in Inter, non nel condensato di sistema`() {
        val riga = gonfia(R.layout.match_item)
        val data = riga.findViewById<TextView>(R.id.timestamp_textview)
        // Nel layout e' la didascalia (G-4): Inter regular, in minuscolo, senza spaziatura forzata.
        val inter400 = carattere(SharedR.font.inter, 400)
        assertEquals(400, data.paint.typeface.weight)
        assertEquals(larghezza(inter400, "Padel 12/09", data.letterSpacing), larghezzaDellaVista(data, "Padel 12/09"), 0.5f)
        val condensato = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        assertNotEquals(larghezza(condensato, "Padel 12/09", data.letterSpacing), larghezzaDellaVista(data, "Padel 12/09"), 1f)

        // Il testo dei giocatori: Inter 400.
        val giocatori = riga.findViewById<TextView>(R.id.players_textview)
        assertEquals(
            larghezza(carattere(SharedR.font.inter, 400), "Marco, Luca", giocatori.letterSpacing),
            larghezzaDellaVista(giocatori, "Marco, Luca"),
            0.5f,
        )
    }

    /** Le cifre dei cartelli sono larghe quanto quelle del file di Anton. */
    private fun assertInAnton(
        vista: TextView,
        file: Int = SharedR.font.anton,
    ) = assertEquals(
        larghezza(carattere(file), "0123456789", vista.letterSpacing),
        larghezzaDellaVista(vista, "0123456789"),
        0.5f,
    )

    @Test
    fun `un punteggio dello storico sta in un cartellino, in Anton`() {
        val riga = gonfia(R.layout.match_item)
        listOf(R.id.team1_score_textview, R.id.team2_score_textview, R.id.sets_textview).forEach { assertInAnton(riga.findViewById(it)) }
        // I due cartellini sono larghi uguale anche se le cifre non lo sono: la colonna dei risultati resta in fila.
        val uno = riga.findViewById<TextView>(R.id.team1_score_textview).apply { text = "1" }
        val otto = riga.findViewById<TextView>(R.id.team2_score_textview).apply { text = "8" }
        listOf(uno, otto).forEach { it.measure(0, 0) }
        assertEquals(uno.measuredWidth, otto.measuredWidth)
    }

    @Test
    fun `il minuto del registro e' Inter 500 tabulare, i gol delle statistiche in Anton`() {
        val minuto = gonfia(R.layout.match_event_item).findViewById<TextView>(R.id.event_timestamp)
        assertEquals("tnum", minuto.fontFeatureSettings)
        assertEquals(500, minuto.paint.typeface.weight)
        assertEquals(larghezzaDellaVista(minuto, "11'"), larghezzaDellaVista(minuto, "88'"), 0.01f)

        val statistica = gonfia(R.layout.item_player_stat)
        assertInAnton(statistica.findViewById(R.id.text_goals))
    }

    // --- le cifre giganti della schermata di gioco ---

    private fun misuraLaColonna(larghezzaDp: Int): View {
        val radice = gonfia(R.layout.content_scoreboard_live)
        val densita = radice.resources.displayMetrics.density
        radice.measure(
            View.MeasureSpec.makeMeasureSpec((larghezzaDp * densita).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((923 * densita).toInt(), View.MeasureSpec.EXACTLY),
        )
        radice.layout(0, 0, radice.measuredWidth, radice.measuredHeight)
        return radice
    }

    /** La stessa regola di MainActivity.dimensioneDelNumero, applicata al pennello vero della vista. */
    private fun dimensioneDelNumero(
        radice: View,
        token: String,
    ): Float {
        val risorse = radice.resources
        val punti = radice.findViewById<TextView>(R.id.team1_score_textview)
        val scatola = radice.findViewById<View>(R.id.team1_score_box)
        val prova = Paint(punti.paint).apply { textSize = 100f }
        val metriche = prova.fontMetrics
        val disponibile = scatola.width - 16 * risorse.displayMetrics.density
        val perLarghezza = 100f * disponibile / prova.measureText(token)
        val perAltezza = 100f * scatola.height / (metriche.descent - metriche.ascent)
        val massimo = risorse.getDimension(R.dimen.score_text_max)
        val minimo = risorse.getDimension(R.dimen.score_text_min)
        return minOf(massimo, perLarghezza, perAltezza).coerceAtLeast(minimo)
    }

    /**
     * Le cifre giganti sono in Anton: alte e strette, quindi "88" e "AV" stanno nel foglio a una misura che in Inter
     * non entrava (133dp a 411). Le misure minime qui sotto sono quelle viste: se il foglio perde spazio si vede.
     */
    @Test
    fun `le cifre giganti sono in Anton e 88, AV e 40 entrano nel foglio, a 411 e a 360dp`() {
        listOf(411 to 150f, 360 to 130f).forEach { (schermo, minimoDp) ->
            val radice = misuraLaColonna(schermo)
            val densita = radice.resources.displayMetrics.density
            val punti = radice.findViewById<TextView>(R.id.team1_score_textview)
            listOf(
                R.id.team1_score_textview,
                R.id.team2_score_textview,
            ).forEach { assertInAnton(radice.findViewById(it), SharedR.font.anton_cifre) }
            val foglio = radice.findViewById<View>(R.id.team1_foglio).width
            listOf("88", "AV", "40").forEach { token ->
                val dimensione = dimensioneDelNumero(radice, token)
                // La regola lascia 8dp per parte; gli arrotondamenti delle larghezze ne mangiano al massimo uno.
                val largo = Paint(punti.paint).apply { textSize = dimensione }.measureText(token)
                assertTrue("\"$token\" a $schermo e' largo ${largo}px su un foglio di $foglio", largo <= foglio - 14 * densita)
                assertTrue("\"$token\" a $schermo scende a ${dimensione / densita}dp", dimensione / densita >= minimoDp)
            }
        }
    }
}
