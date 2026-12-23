package it.vantaggi.scoreboardessential.wear

import android.content.Intent
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.View.MeasureSpec
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import it.vantaggi.scoreboardessential.shared.PlayerData
import it.vantaggi.scoreboardessential.shared.communication.OptimizedWearDataSync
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Una parola non si spezza mai: i titoli del menu e della selezione dello sport sul tondo da 192dp.
 *
 * Sul tondo il BoxInsetLayout stringeva le card a circa 104dp, e "PARTITA" in maiuscolo a 20sp bold
 * non c'entrava: "FINE PA" / "RTITA". Dal 27 ottobre 2026 le righe vanno a tutta larghezza con
 * l'icona accanto al nome: il test resta, perche' la regola (mai una parola spezzata) resta. Si misura sul Layout vero del TextView, con la grafica
 * nativa (con quella di default measureText vale un pixel a carattere e il test non direbbe niente).
 * A fontScale 1.0, come dice la regola del design.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TitoliIntegriTest {
    @After
    fun rimetti() {
        PlayerSelectionActivity.creaSync = { OptimizedWearDataSync(it) }
    }

    private val base =
        InputMenu(
            inCoda = 0,
            collegato = true,
            partitaIniziata = true,
            haElencoSport = true,
            sport = "Padel",
            risultato = "6–4",
        )

    private fun sp(valore: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, valore, metriche())

    private fun metriche() = RuntimeEnvironment.getApplication().resources.displayMetrics

    private fun dp(px: Int): Float = px / metriche().density

    /** Impagina di nuovo la finestra: dopo un cambio di testo il Layout si rifa solo in una passata. */
    private fun impagina(radice: View) {
        radice.measure(
            MeasureSpec.makeMeasureSpec(radice.width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(radice.height, MeasureSpec.EXACTLY),
        )
        radice.layout(0, 0, radice.width, radice.height)
    }

    /**
     * Ogni a capo cade su uno spazio, nessuna riga e' piu' larga della vista e il carattere non
     * scende sotto i 14sp.
     */
    private fun verificaIntero(titolo: TextView) {
        val layout = titolo.layout
        assertTrue("\"${titolo.text}\" senza Layout: la vista non e' stata impaginata", layout != null && titolo.width > 0)
        val visibile = layout.text
        val utile = titolo.width - titolo.compoundPaddingLeft - titolo.compoundPaddingRight

        assertTrue("\"$visibile\" a ${titolo.textSize}px, sotto i 14sp", titolo.textSize >= sp(14f) - 0.01f)
        val righe = (0 until layout.lineCount).map { visibile.subSequence(layout.getLineStart(it), layout.getLineEnd(it)) }
        assertTrue("\"$visibile\" va su ${layout.lineCount} righe $righe a ${titolo.textSize}px su $utile", layout.lineCount <= 2)
        (0 until layout.lineCount).forEach { riga ->
            val larghezza = layout.getLineMax(riga)
            assertTrue("riga $riga di \"$visibile\" e' larga $larghezza px e la vista ne da $utile", larghezza <= utile + 0.5f)
        }
        (0 until layout.lineCount - 1).forEach { riga ->
            val fine = layout.getLineEnd(riga)
            val inizio = layout.getLineStart(riga)
            val riga1 = visibile.subSequence(inizio, fine)
            assertTrue(
                "\"$visibile\" va a capo a meta' parola: riga $riga \"$riga1\" a ${dp(titolo.width)}dp",
                visibile[fine - 1].isWhitespace() || (fine < visibile.length && visibile[fine].isWhitespace()),
            )
        }
    }

    private fun titoliDelMenu(menu: MenuActivity): List<TextView> {
        val voci = menu.findViewById<LinearLayout>(R.id.menu_voci)
        return (0 until voci.childCount).map { voci.getChildAt(it).findViewById(R.id.sport_name) }
    }

    private fun apriMenu(): MenuActivity {
        val intent = MenuActivity.intent(RuntimeEnvironment.getApplication(), base)
        return Robolectric.buildActivity(MenuActivity::class.java, intent).setup().get()
    }

    private fun verificaMenu(attesa: String) {
        val menu = apriMenu()
        val titoli = titoliDelMenu(menu)
        val fine = titoli.last()
        assertEquals(attesa, menu.getString(R.string.wear_menu_end))
        assertEquals(attesa, fine.text.toString())
        assertTrue("il nome e' largo ${dp(fine.width)}dp: il tondo non e' quello vero?", dp(fine.width) in 80f..160f)
        titoli.forEach(::verificaIntero)

        // Il primo tocco arma la conferma: il titolo cambia e deve restare intero anche cosi'.
        menu.findViewById<LinearLayout>(R.id.menu_voci).getChildAt(1).performClick()
        impagina(menu.window.decorView)
        titoliDelMenu(menu).forEach(::verificaIntero)
    }

    @Test
    @Config(qualifiers = "it-w192dp-h192dp-round-notnight-xhdpi")
    fun `tondo da 192dp in italiano, Fine partita va a capo solo sullo spazio`() {
        val configurazione = RuntimeEnvironment.getApplication().resources.configuration
        assertTrue("la configurazione non e' tonda", configurazione.isScreenRound)
        assertEquals(1f, configurazione.fontScale, 0f)
        verificaMenu("Fine partita")
    }

    @Test
    @Config(qualifiers = "en-w192dp-h192dp-round-notnight-xhdpi")
    fun `tondo da 192dp in inglese, End match va a capo solo sullo spazio`() {
        verificaMenu("End match")
    }

    /** Una domanda lunga si legge tutta: va a capo sugli spazi, nessuna riga tagliata, e sta dentro il cerchio. */
    private fun verificaDomanda(correzione: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        val rose = listOf(listOf("Rossi", "Bianchi"), listOf("Verdi", "Neri"))
        val input = InputDelServizio(listOf("ROS/BIA", "VER/NER"), rose, 1, listOf(1, 1), 1, correzione)
        val attivita =
            Robolectric
                .buildActivity(
                    SceltaDelServizioActivity::class.java,
                    SceltaDelServizioActivity.intent(app, input),
                ).setup()
                .get()
        if (!correzione) attivita.findViewById<LinearLayout>(R.id.sport_voci).getChildAt(0).performClick()
        impagina(attivita.window.decorView)
        val titolo = attivita.findViewById<TextView>(R.id.sport_title)
        val layout = titolo.layout
        val testo = titolo.text
        assertTrue("\"$testo\" non e' la domanda lunga", testo.length > 15)
        assertEquals("\"$testo\" perde la fine", testo.length, layout.getLineEnd(minOf(layout.lineCount, titolo.maxLines) - 1))
        val righe = (0 until layout.lineCount).map { testo.substring(layout.getLineStart(it), layout.getLineEnd(it)) }
        righe.dropLast(1).forEach { assertTrue("\"$testo\" si spezza in $righe", it.last().isWhitespace()) }
        val posto = IntArray(2).also { titolo.getLocationInWindow(it) }
        val raggio = attivita.window.decorView.width / 2f
        (0 until layout.lineCount).forEach { riga ->
            val base = posto[1] + titolo.totalPaddingTop + layout.getLineBaseline(riga)
            // L'alto delle maiuscole: 0,73 del corpo in Inter.
            val alto = base - titolo.textSize * 0.73f
            val corda = 2 * kotlin.math.sqrt(raggio * raggio - (raggio - alto) * (raggio - alto))
            assertTrue("\"${righe[riga]}\" esce dal cerchio: ${layout.getLineMax(riga)} su $corda", layout.getLineMax(riga) <= corda)
        }
    }

    @Test
    @Config(qualifiers = "it-w192dp-h192dp-round-notnight-xhdpi")
    fun `le domande di chi serve si leggono intere sul tondo piccolo in italiano`() {
        verificaDomanda(correzione = true)
        verificaDomanda(correzione = false)
    }

    @Test
    @Config(qualifiers = "en-w227dp-h227dp-round-notnight-xhdpi")
    fun `le domande di chi serve si leggono intere sul tondo grande in inglese`() {
        verificaDomanda(correzione = true)
        verificaDomanda(correzione = false)
    }

    /** Un cognome lungo si stringe invece di spezzarsi, anche col carattere di sistema piu' grande. */
    @Test
    @Config(qualifiers = "it-w180dp-h180dp-notround-notnight-xhdpi")
    fun `un cognome lungo non si spezza nella scelta del marcatore`() {
        for (scala in listOf(1f, 1.24f)) {
            RuntimeEnvironment.setFontScale(scala)
            PlayerSelectionActivity.creaSync = { Mockito.mock(OptimizedWearDataSync::class.java) }
            val app = RuntimeEnvironment.getApplication()
            val rosa = listOf(PlayerData(1, "Wojciechowski", emptyList()), PlayerData(2, "Mastrogiovanni Pierfrancesco", emptyList()))
            val attivita =
                Robolectric
                    .buildActivity(PlayerSelectionActivity::class.java, PlayerSelectionActivity.intent(app, 1, rosa, -1, "3–2"))
                    .setup()
                    .get()
            val lista = attivita.findViewById<RecyclerView>(R.id.player_list)
            lista.scrollBy(0, lista.height)
            shadowOf(Looper.getMainLooper()).idle()
            val nomi = (0 until lista.childCount).mapNotNull { lista.getChildAt(it).findViewById<TextView>(R.id.player_name) }
            assertTrue("nessun cognome lungo a schermo", nomi.any { it.text.length > 12 })
            nomi.forEach { nome ->
                val l = nome.layout
                (0 until l.lineCount - 1).forEach { riga ->
                    assertTrue("a scala $scala \"${nome.text}\" si spezza", nome.text[l.getLineEnd(riga) - 1].isWhitespace())
                }
            }
        }
    }

    private fun verificaSelezione() {
        val intent =
            Intent(RuntimeEnvironment.getApplication(), SportSelectionActivity::class.java).apply {
                putStringArrayListExtra(SportSelectionActivity.EXTRA_IDS, arrayListOf("football", "football", "padel", "tennis"))
                putStringArrayListExtra(SportSelectionActivity.EXTRA_LABELS, arrayListOf("Football", "Calcio", "Padel", "Tennis"))
                putExtra(SportSelectionActivity.EXTRA_CURRENT, "Padel")
            }
        val attivita = Robolectric.buildActivity(SportSelectionActivity::class.java, intent).setup().get()
        val lista = attivita.findViewById<LinearLayout>(R.id.sport_voci)
        assertTrue("la lista non e' stata impaginata", lista.width > 0)
        assertEquals(4, lista.childCount)

        (0 until 4).forEach { posizione -> verificaIntero(lista.getChildAt(posizione).findViewById(R.id.sport_name)) }
    }

    @Test
    @Config(qualifiers = "it-w192dp-h192dp-round-notnight-xhdpi")
    fun `selezione sport sul tondo da 192dp, nomi interi in italiano`() {
        verificaSelezione()
    }

    @Test
    @Config(qualifiers = "en-w192dp-h192dp-round-notnight-xhdpi")
    fun `selezione sport sul tondo da 192dp, nomi interi in inglese`() {
        verificaSelezione()
    }
}
