package it.vantaggi.scoreboardessential

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Passo 9, la parte che si vede: la card d'avviso in cima al foglio PARTITA e il badge sull'icona
 * dell'orologio. Lo stato che li accende (WatchNotice) si prova nel ViewModel; la Activity vera,
 * con l'icona collegata o no e la ricreazione, e' in MainActivityLayoutTest (strumentato).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w411dp-h923dp-xxhdpi")
class StatoOrologioTest {
    private val app: Context get() = ApplicationProvider.getApplicationContext()

    private fun gonfiaIlFoglio(): View {
        val contesto = ContextThemeWrapper(app, R.style.Theme_ScoreboardEssential)
        return LayoutInflater.from(contesto).inflate(R.layout.content_scoreboard_details, null)
    }

    /**
     * La card c'e' di norma nascosta: senza un arretrato rifiutato il foglio e' quello di prima. Sta
     * in cima, sopra le rose, col testo nuovo che descrive e non prescrive.
     */
    @Test
    fun laCardDellOrologio_e_nascosta_di_norma_e_sta_in_cima_al_foglio() {
        val foglio = gonfiaIlFoglio()
        val card = foglio.findViewById<View>(R.id.watch_notice_card)
        assertNotNull("manca la card dell'arretrato", card)
        assertEquals("di norma la card non si vede", View.GONE, card.visibility)

        // Il primo gruppo sotto la testata: sopra la serata, la diretta e le rose.
        val gruppi = card.parent as ViewGroup
        val dallAlto = (0 until gruppi.childCount).map { gruppi.getChildAt(it) }

        fun posto(id: Int) = dallAlto.indexOfFirst { it.findViewById<View?>(id) != null }
        listOf(R.id.serata_card, R.id.diretta_card, R.id.rosters_card).forEach { id ->
            assertTrue("${app.resources.getResourceEntryName(id)} sopra l'avviso", posto(id) > posto(R.id.watch_notice_card))
        }

        assertEquals(
            app.getString(R.string.watch_batch_rejected),
            foglio.findViewById<TextView>(R.id.watch_notice_text).text.toString(),
        )
    }

    /** Il testo dell'avviso non e' un invito: «Chiudila» faceva salvare la partita senza quei punti. */
    @Test
    @Config(qualifiers = "it")
    fun laCard_descrive_e_non_invita() {
        val testo = gonfiaIlFoglio().findViewById<TextView>(R.id.watch_notice_text).text.toString()
        assertEquals("L'orologio ha mandato punti che non sono entrati in questa partita.", testo)
    }

    /** Il riepilogo nella striscia dice N punti dall'orologio, col singolare. */
    @Test
    @Config(qualifiers = "it")
    fun ilRiepilogo_dice_N_punti_dall_orologio() {
        assertEquals("1 punto dall'orologio", app.resources.getQuantityString(R.plurals.strip_msg_from_watch, 1, 1))
        assertEquals("3 punti dall'orologio", app.resources.getQuantityString(R.plurals.strip_msg_from_watch, 3, 3))
    }

    /**
     * Il badge e' disegnato: status_error di 12dp in alto a destra, con un anello di 2dp del fondo, e
     * il resto dell'icona resta trasparente (il glifo si vede sotto). E' il foreground dell'icona,
     * quindi non prende il tint grigio o chiaro del glifo.
     */
    @Test
    fun ilBadge_e_rosso_con_l_anello_nero_in_alto_a_destra() {
        val badge = ContextCompat.getDrawable(app, R.drawable.bg_watch_notice_badge)
        assertNotNull(badge)
        val densita = app.resources.displayMetrics.density
        val lato = (48 * densita).toInt()
        val bitmap = Bitmap.createBitmap(lato, lato, Bitmap.Config.ARGB_8888)
        badge!!.setBounds(0, 0, lato, lato)
        badge.draw(Canvas(bitmap))

        fun pixel(
            xDp: Float,
            yDp: Float,
        ) = bitmap.getPixel((xDp * densita).toInt(), (yDp * densita).toInt())

        // Centro del badge: 4dp dal bordo destro e dall'alto, 16dp di diametro totale.
        assertEquals("il centro e' status_error", 0xFFF2736B.toInt(), pixel(36f, 12f))
        assertEquals("l'anello e' background_canvas", 0xFF0F0D0C.toInt(), pixel(36f + 7.5f, 12f))
        assertEquals("fuori dal badge e' trasparente", 0, Color.alpha(pixel(6f, 42f)))
        assertTrue("il badge sta in alto, non in basso", Color.alpha(pixel(36f, 12f)) == 255 && Color.alpha(pixel(36f, 40f)) == 0)
    }

    /** Rosso se l'icona collegata torna quella nuda, o se la spunta resta accanto al badge dei punti rifiutati. */
    @Test
    fun laSpunta_dice_collegato_e_non_sta_col_badge() {
        assertEquals(R.drawable.ic_watch_check, iconaDellOrologio(collegato = true, rifiutato = false))
        assertEquals(R.drawable.ic_watch, iconaDellOrologio(collegato = true, rifiutato = true))
        assertEquals(R.drawable.ic_watch_off, iconaDellOrologio(collegato = false, rifiutato = false))
        assertEquals(R.drawable.ic_watch_off, iconaDellOrologio(collegato = false, rifiutato = true))
    }

    /** La testata del foglio larga [larghezzaDp], coi caratteri a [scala]. */
    private fun testata(
        larghezzaDp: Int,
        scala: Float,
        collegato: Boolean,
        titolo: Int,
    ): View {
        RuntimeEnvironment.setFontScale(scala)
        val contesto = ContextThemeWrapper(app, R.style.Theme_ScoreboardEssential)
        val foglio = LayoutInflater.from(contesto).inflate(R.layout.content_scoreboard_details, null)
        val larghezza =
            View.MeasureSpec.makeMeasureSpec(
                (larghezzaDp * app.resources.displayMetrics.density).toInt(),
                View.MeasureSpec.EXACTLY,
            )
        val libera = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        foglio.findViewById<TextView>(R.id.match_sheet_title).setText(titolo)
        mostraLoStatoDellOrologio(foglio.findViewById(R.id.watch_status), collegato)
        foglio.measure(larghezza, libera)
        foglio.layout(0, 0, foglio.measuredWidth, foglio.measuredHeight)
        return foglio.findViewById<View>(R.id.watch_status).parent as View
    }

    /** Lo stato non allunga il foglio e non toglie posto al titolo e a Chiudi. Rosso se va in una riga sua. */
    @Test
    @Config(qualifiers = "it-w411dp-h923dp-xxhdpi")
    fun loStato_sta_nella_testata_fra_il_titolo_e_Chiudi() = controllaLaTestata()

    @Test
    @Config(qualifiers = "en-w411dp-h923dp-xxhdpi")
    fun loStato_sta_nella_testata_anche_in_inglese() = controllaLaTestata()

    private fun controllaLaTestata() {
        controllaLaTestata(R.string.label_match_sheet)
        controllaLaTestata(R.string.new_match)
    }

    /** Rosso anche se accanto a "Nuova partita" a caratteri grandi resta mezza icona: o entra intera o non c'e'. */
    private fun controllaLaTestata(titoloDelFoglio: Int) {
        for (larghezza in listOf(320, 360, 411)) {
            for (scala in listOf(1f, 1.3f, 2f)) {
                for (collegato in listOf(true, false)) {
                    val caso = "$larghezza dp, testo $scala, collegato $collegato"
                    val testata = testata(larghezza, scala, collegato, titoloDelFoglio)
                    val titolo = testata.findViewById<TextView>(R.id.match_sheet_title)
                    val chiudi = testata.findViewById<TextView>(R.id.match_sheet_close_button)
                    val parola = testata.findViewById<TextView>(R.id.watch_status_text)
                    val icona = testata.findViewById<View>(R.id.watch_status_icon)
                    val stato = icona.parent as View
                    assertEquals("$caso: titolo troncato", 0, titolo.layout.getEllipsisCount(titolo.lineCount - 1))
                    assertEquals("$caso: Chiudi su piu' righe", 1, chiudi.lineCount)
                    assertTrue("$caso: Chiudi fuori", chiudi.right <= testata.width)
                    val ultimo = if (parola.visibility == View.VISIBLE) parola else icona
                    if (icona.visibility == View.VISIBLE) {
                        assertTrue("$caso: l'icona esce dal suo posto", icona.left >= 0)
                        assertEquals("$caso: lo stato non sta accanto a Chiudi", stato.width, ultimo.right)
                    }
                    if (scala == 1f) assertEquals("$caso: manca l'icona", View.VISIBLE, icona.visibility)
                    if (parola.visibility == View.VISIBLE) {
                        assertTrue("$caso: parola tagliata", parola.right <= stato.width && parola.layout.getLineWidth(0) <= parola.width)
                    }
                    if (scala == 1f &&
                        larghezza >=
                        if (titoloDelFoglio ==
                            R.string.new_match
                        ) {
                            411
                        } else {
                            360
                        }
                    ) {
                        assertEquals("$caso: manca la parola", View.VISIBLE, parola.visibility)
                    }
                    assertEquals(
                        caso,
                        app.getString(if (collegato) R.string.wear_connected_tooltip else R.string.wear_disconnected_tooltip),
                        stato.contentDescription,
                    )
                }
            }
        }
    }
}
