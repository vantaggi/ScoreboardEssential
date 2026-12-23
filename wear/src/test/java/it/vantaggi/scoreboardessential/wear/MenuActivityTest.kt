package it.vantaggi.scoreboardessential.wear

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.card.MaterialCardView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast
import java.time.Duration
import java.util.Locale

/**
 * Il menu partita vero, con la sua conferma sul posto.
 *
 * Il tempo e' di due specie e si sposta in due posti: l'istante che misura la finestra della
 * conferma (l'orologio iniettato in [MenuActivity.orologio]) e il looper che fa rientrare la card
 * e chiude il menu da solo. [avanza] li muove insieme; niente Thread.sleep.
 */
@RunWith(RobolectricTestRunner::class)
class MenuActivityTest {
    private var adesso = 1_000_000L

    private val base =
        InputMenu(
            inCoda = 0,
            collegato = true,
            partitaIniziata = true,
            haElencoSport = true,
            sport = "Padel",
            risultato = "6–4",
        )

    @Before
    fun setup() {
        MenuActivity.orologio = { adesso }
    }

    @After
    fun ripristina() {
        MenuActivity.orologio = SystemClock::uptimeMillis
        MenuActivity.apriIlNegozio = AppDelTelefono::apriIlNegozio
    }

    @Test
    fun `l'invito apre Google Play sul telefono e dice com'e' andata senza chiudere il menu`() {
        var rispondi: ((Boolean) -> Unit)? = null
        MenuActivity.apriIlNegozio = { _, esito -> rispondi = esito }
        val activity = apri(base.copy(collegato = false, appTelefonoManca = true))
        val invito = card(activity, 0)
        assertEquals(activity.getString(R.string.wear_menu_phone_app_install), sottotitolo(invito).text.toString())

        invito.performClick()
        rispondi!!(false)
        assertEquals(activity.getString(R.string.wear_menu_phone_app_failed), sottotitolo(invito).text.toString())

        invito.performClick()
        rispondi!!(true)
        assertEquals(activity.getString(R.string.wear_menu_phone_app_opened), sottotitolo(invito).text.toString())
        assertFalse(activity.isFinishing)
    }

    private fun apri(input: InputMenu = base): MenuActivity {
        val intent = MenuActivity.intent(RuntimeEnvironment.getApplication(), input)
        return Robolectric.buildActivity(MenuActivity::class.java, intent).setup().get()
    }

    private fun avanza(millisecondi: Long) {
        adesso += millisecondi
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millisecondi))
    }

    private fun card(
        activity: MenuActivity,
        posizione: Int,
    ) = activity.findViewById<LinearLayout>(R.id.menu_voci).getChildAt(posizione) as MaterialCardView

    private fun fine(activity: MenuActivity) = card(activity, 1)

    private fun titolo(carta: MaterialCardView) = carta.findViewById<TextView>(R.id.sport_name).text.toString()

    private fun sottotitolo(carta: MaterialCardView) = carta.findViewById<TextView>(R.id.sport_current)

    private fun colore(id: Int) = RuntimeEnvironment.getApplication().getColor(id)

    private fun azione(activity: MenuActivity) = shadowOf(activity).resultIntent?.getStringExtra(MenuActivity.EXTRA_AZIONE)

    /** Rosso se due voci sono piene insieme, o se resta piena una voce che non si puo' toccare. */
    @Test
    fun `una voce sola e' piena d'inchiostro, la prima da fare fra quelle accese`() {
        fun piene(input: InputMenu): List<String> {
            val gruppo = apri(input).findViewById<LinearLayout>(R.id.menu_voci)
            return (0 until gruppo.childCount)
                .map { gruppo.getChildAt(it) as MaterialCardView }
                .filter { it.cardBackgroundColor.defaultColor == colore(R.color.accent_default) }
                .map(::titolo)
        }
        val app = RuntimeEnvironment.getApplication()
        assertEquals(listOf(app.getString(R.string.wear_menu_end)), piene(base))
        assertEquals("a coda piena niente da fare qui", emptyList<String>(), piene(base.copy(inCoda = 2)))
        assertEquals(
            listOf(app.getString(R.string.wear_next_match)),
            piene(base.copy(partitaIniziata = false, tempoAvviato = true, prossima = "VAN/BIA - GLO/ROS")),
        )
    }

    @Test
    fun `un tocco solo non chiude niente e la card diventa rossa piena`() {
        val activity = apri()

        fine(activity).performClick()

        assertFalse(activity.isFinishing)
        assertEquals(activity.getString(R.string.wear_menu_end_confirm, "6–4"), titolo(fine(activity)))
        assertEquals(activity.getString(R.string.wear_menu_tap_again), sottotitolo(fine(activity)).text.toString())
        assertEquals(colore(R.color.status_error), fine(activity).cardBackgroundColor.defaultColor)
        // Testo nero sul rosso pieno, come dice il design (5.46:1).
        assertEquals(colore(R.color.background_watch), sottotitolo(fine(activity)).currentTextColor)
        assertNull(ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `il secondo tocco dopo 600 ms chiude con la fine partita`() {
        val activity = apri()
        fine(activity).performClick()

        avanza(600)
        fine(activity).performClick()

        assertTrue(activity.isFinishing)
        assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
        assertEquals(MenuActivity.AZIONE_FINE, azione(activity))
    }

    @Test
    fun `il secondo tocco prima di 600 ms non chiude e non rimette la card a posto`() {
        val activity = apri()
        fine(activity).performClick()

        avanza(599)
        fine(activity).performClick()

        assertFalse(activity.isFinishing)
        assertEquals(colore(R.color.status_error), fine(activity).cardBackgroundColor.defaultColor)
        // La finestra non e' ripartita: un millisecondo dopo, il secondo tocco vale.
        avanza(1)
        fine(activity).performClick()
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `dopo 5 secondi la card torna com'era e il tocco successivo e' di nuovo il primo`() {
        val activity = apri()
        val prima = titolo(fine(activity))
        fine(activity).performClick()

        avanza(ConfermaSulPosto.SCADENZA_MS)

        assertEquals(prima, titolo(fine(activity)))
        assertEquals(colore(R.color.accent_default), fine(activity).cardBackgroundColor.defaultColor)
        assertEquals(colore(R.color.on_accent), fine(activity).findViewById<TextView>(R.id.sport_name).currentTextColor)

        // Con la card com'era, il tocco non puo' valere come conferma: arma di nuovo.
        fine(activity).performClick()
        assertFalse(activity.isFinishing)
        assertEquals(colore(R.color.status_error), fine(activity).cardBackgroundColor.defaultColor)
    }

    @Test
    fun `con la coda piena FINE PARTITA e' spenta, non si arma e dice quanti punti`() {
        val activity = apri(base.copy(inCoda = 2))

        assertFalse(fine(activity).isEnabled)
        assertEquals(
            activity.resources.getQuantityString(R.plurals.wear_menu_deliver_first, 2, 2),
            sottotitolo(fine(activity)).text.toString(),
        )
        assertEquals(colore(R.color.status_warning), sottotitolo(fine(activity)).currentTextColor)

        fine(activity).performClick()
        avanza(1_000)
        fine(activity).performClick()

        assertFalse(activity.isFinishing)
        assertNull(azione(activity))
        // Nessun Toast, nessun dialogo: la voce spenta tace.
        assertNull(ShadowToast.getTextOfLatestToast())
    }

    /**
     * Lo 0-0 giocato a tempo, passando dall'intent come nel menu vero: [MenuVociTest] prova la funzione
     * pura, qui si prova che tempoAvviato arrivi davvero all'activity. Rosso se l'extra non viene scritto
     * o riletto: la voce resterebbe spenta con "Niente da salvare" (PR #220 lo aveva dimenticato).
     */
    @Test
    fun `a registro vuoto col tempo avviato FINE PARTITA e' accesa e chiude`() {
        val activity = apri(base.copy(partitaIniziata = false, tempoAvviato = true, risultato = "0–0"))

        assertTrue(fine(activity).isEnabled)

        fine(activity).performClick()
        avanza(1_000)
        fine(activity).performClick()

        assertTrue(activity.isFinishing)
        assertEquals(MenuActivity.AZIONE_FINE, azione(activity))
    }

    @Test
    fun `a partita non cominciata FINE PARTITA e' spenta e dice che non c'e' niente da salvare`() {
        val activity = apri(base.copy(partitaIniziata = false))

        assertFalse(fine(activity).isEnabled)
        assertEquals(activity.getString(R.string.wear_menu_nothing_to_save), sottotitolo(fine(activity)).text.toString())

        fine(activity).performClick()
        avanza(1_000)
        fine(activity).performClick()

        assertFalse(activity.isFinishing)
        assertNull(azione(activity))
    }

    @Test
    fun `la card della fine partita si annuncia a TalkBack, quella dello sport no`() {
        val activity = apri(base.copy(partitaIniziata = false))

        assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, fine(activity).accessibilityLiveRegion)
        assertEquals(View.ACCESSIBILITY_LIVE_REGION_NONE, card(activity, 0).accessibilityLiveRegion)
    }

    @Test
    fun `SPORT attiva chiude e chiede la lista degli sport`() {
        val activity = apri(base.copy(partitaIniziata = false))

        card(activity, 0).performClick()

        assertTrue(activity.isFinishing)
        assertEquals(MenuActivity.AZIONE_SPORT, azione(activity))
    }

    @Test
    fun `con la partita cominciata SPORT e' spenta e non apre niente`() {
        val activity = apri()

        card(activity, 0).performClick()

        assertFalse(activity.isFinishing)
        assertEquals(activity.getString(R.string.wear_sport_locked), sottotitolo(card(activity, 0)).text.toString())
        assertNull(ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `senza elenco di sport c'e' solo la fine partita`() {
        val activity = apri(base.copy(haElencoSport = false))

        assertEquals(1, activity.findViewById<LinearLayout>(R.id.menu_voci).childCount)
        assertEquals(activity.getString(R.string.wear_menu_end), titolo(card(activity, 0)))
    }

    @Test
    fun `senza nessun tocco il menu si chiude da solo dopo 20 secondi`() {
        // L'avvio dell'activity consuma qualche millisecondo del looper di Robolectric: il conto dei
        // 20 secondi parte da onCreate, dentro quella finestra. Si misura da prima e da dopo.
        assertEquals(20_000L, MenuActivity.CHIUSURA_AUTOMATICA_MS)
        val prima = SystemClock.uptimeMillis()
        val activity = apri()
        val dopo = SystemClock.uptimeMillis()

        avanza(prima + MenuActivity.CHIUSURA_AUTOMATICA_MS - 1 - dopo)
        assertFalse(activity.isFinishing)

        avanza(dopo - prima + 1)
        assertTrue(activity.isFinishing)
        assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
    }

    @Test
    fun `un'interazione riporta a 20 secondi la chiusura automatica`() {
        val activity = apri()

        avanza(MenuActivity.CHIUSURA_AUTOMATICA_MS - 1_000)
        activity.onUserInteraction()
        avanza(MenuActivity.CHIUSURA_AUTOMATICA_MS - 1_000)
        assertFalse(activity.isFinishing)

        avanza(1_000)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `ruotare la corona e' un'interazione e riporta a 20 secondi la chiusura automatica`() {
        val activity = apri()
        val corona = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_SCROLL, 0f, 0f, 0)

        avanza(MenuActivity.CHIUSURA_AUTOMATICA_MS - 1_000)
        activity.dispatchGenericMotionEvent(corona)
        avanza(MenuActivity.CHIUSURA_AUTOMATICA_MS - 1_000)
        assertFalse(activity.isFinishing)

        avanza(1_000)
        assertTrue(activity.isFinishing)
        corona.recycle()
    }

    // --- Le frasi sul tondo ---

    private fun contesto(lingua: String): Context {
        val app = RuntimeEnvironment.getApplication()
        val configurazione = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(lingua)) }
        return app.createConfigurationContext(configurazione)
    }

    /**
     * Il tondo da 192dp lascia circa 100dp alla voce: un sottotitolo va a capo oltre una ventina di
     * caratteri. Il tetto qui e' una stima da confermare con il Layout Inspector, non una misura.
     */
    private fun verificaLunghezze(lingua: String) {
        val contesto = contesto(lingua)
        val sottotitoli =
            listOf(
                SottotitoloVoce.PartitaInCorso,
                SottotitoloVoce.ServeIlTelefono,
                SottotitoloVoce.NienteDaSalvare,
                SottotitoloVoce.SalvaRisultato("40–AV"),
            ) + listOf(1, 2, 99, 999).map { SottotitoloVoce.PrimaConsegna(it) }
        sottotitoli.forEach { sottotitolo ->
            val testo = sottotitolo.testo(contesto)
            assertTrue("[$lingua] \"$testo\" e' vuota", testo.isNotBlank())
            assertTrue("[$lingua] \"$testo\" ha ${testo.length} caratteri, il massimo e' 26", testo.length <= 26)
        }
        listOf(
            contesto.getString(R.string.wear_menu_end),
            contesto.getString(R.string.wear_menu_end_confirm, "40–AV"),
            contesto.getString(R.string.wear_menu_tap_again),
        ).forEach { testo ->
            assertTrue("[$lingua] \"$testo\" ha ${testo.length} caratteri, il massimo e' 16", testo.length <= 16)
        }
    }

    @Test
    fun `in italiano ogni frase del menu entra nel tondo`() = verificaLunghezze("it")

    @Test
    fun `in inglese ogni frase del menu entra nel tondo`() = verificaLunghezze("en")

    @Test
    fun `le due lingue sono davvero due e il design dice questo in italiano`() {
        assertEquals("Prima consegna 2\u00A0punti", SottotitoloVoce.PrimaConsegna(2).testo(contesto("it")))
        assertEquals("Prima consegna 1\u00A0punto", SottotitoloVoce.PrimaConsegna(1).testo(contesto("it")))
        assertEquals("Deliver 2\u00A0points first", SottotitoloVoce.PrimaConsegna(2).testo(contesto("en")))
        assertEquals("Serve il telefono", SottotitoloVoce.ServeIlTelefono.testo(contesto("it")))
        assertEquals("Niente da salvare", SottotitoloVoce.NienteDaSalvare.testo(contesto("it")))
        assertEquals("Nothing to save", SottotitoloVoce.NienteDaSalvare.testo(contesto("en")))
        assertEquals("Salva 3–2 sul telefono", SottotitoloVoce.SalvaRisultato("3–2").testo(contesto("it")))
        assertEquals("Chiudere 3–2?", contesto("it").getString(R.string.wear_menu_end_confirm, "3–2"))
        assertEquals("Fine partita", contesto("it").getString(R.string.wear_menu_end))
    }
}
