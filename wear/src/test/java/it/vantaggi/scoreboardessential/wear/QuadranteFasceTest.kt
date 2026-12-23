package it.vantaggi.scoreboardessential.wear

import android.app.Activity
import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.text.TextPaint
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import it.vantaggi.scoreboardessential.shared.communication.ConnectionState
import it.vantaggi.scoreboardessential.shared.communication.OptimizedWearDataSync
import it.vantaggi.scoreboardessential.wear.databinding.ActivityMainBinding
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import kotlin.math.sqrt

/**
 * Il quadrante a fasce MISURATO: tondo da 192dp, tondo da 227dp e un quadrato.
 *
 * Le misure del design (cifre a 58dp, lati da 78x72dp, nessun testo tagliato, il gruppo
 * cronometro+K dentro l'anello) erano conti sul layout, non misure. Qui si impagina il quadrante
 * vero con la grafica nativa, perche' con quella di default measureText restituisce un pixel a
 * carattere e non direbbe niente (stessa ragione di RigaStatoLarghezzaTest).
 *
 * Il Layout Inspector sull'emulatore resta da fare: qui non c'e' il font di sistema dell'orologio.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuadranteFasceTest {
    private class Quadrante(
        val binding: ActivityMainBinding,
        val viewModel: WearViewModel,
        val densita: Float,
        val radice: ViewGroup,
    ) {
        fun dp(px: Int): Float = px / densita

        /** Il rettangolo di una vista nelle coordinate del quadrante, in dp. */
        fun rettangolo(vista: View): Rect {
            val r = Rect()
            vista.getDrawingRect(r)
            radice.offsetDescendantRectToMyCoords(vista, r)
            return r
        }
    }

    /**
     * Il carattere di sistema grande dell'orologio (Impostazioni, Dimensione del carattere).
     *
     * Va messo sulle risorse dell'activity PRIMA di create(), perche' e' li' che la vista risolve
     * gli sp. RuntimeEnvironment.setFontScale non basta: sull'SDK 34 gli sp passano da un
     * convertitore non lineare che Robolectric non aggiorna, e 58sp restano 58px. Qui si toglie il
     * convertitore e si imposta scaledDensity: la conversione diventa lineare, che e' un po' piu'
     * severa di quella vera (a 1,24 il convertitore del sistema ingrandisce meno di 24%).
     */
    @Suppress("DEPRECATION")
    private fun caratteriGrandi(
        attivita: Activity,
        scala: Float,
    ) {
        val risorse = attivita.resources
        risorse.configuration.fontScale = scala
        val metriche = risorse.displayMetrics
        metriche.scaledDensity = metriche.density * scala
        DisplayMetrics::class.java
            .getDeclaredField("fontScaleConverter")
            .apply { isAccessible = true }
            .set(metriche, null)
    }

    private fun apri(scalaCaratteri: Float = 1f): Quadrante {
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
        if (scalaCaratteri != 1f) caratteriGrandi(controller.get(), scalaCaratteri)
        controller.create().start().visible()
        shadowOf(Looper.getMainLooper()).idle()
        val contenuto = controller.get().findViewById<ViewGroup>(android.R.id.content)
        val binding = ActivityMainBinding.bind(contenuto.getChildAt(0))
        // La ConstraintLayout delle fasce e' il secondo figlio della radice, dopo l'anello.
        val fasce = (binding.root as ViewGroup).getChildAt(1) as ViewGroup
        return Quadrante(binding, viewModel, app.resources.displayMetrics.density, fasce)
    }

    private fun Quadrante.applica(stato: WearScoreState) {
        viewModel.applyStateV2(stato)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun stato(
        primo: String,
        secondo: String,
        hasClock: Boolean = false,
        giochi: String = "",
        periodo: String = "",
        finita: Boolean = false,
        servizio: Int = 0,
        giocatore: Int = 0,
    ) = WearScoreState(
        side1Primary = primo,
        side1Secondary = giochi,
        side2Primary = secondo,
        side2Secondary = "",
        periodLabel = periodo,
        hasClock = hasClock,
        hasAuxTimer = hasClock,
        attributesScorer = false,
        decrementIsUndo = !hasClock,
        sportId = if (hasClock) "football" else "tennis",
        sportLabel = "",
        sportIds = emptyList(),
        sportLabels = emptyList(),
        matchInProgress = !finita,
        matchOver = finita,
        eventLog = "",
        servingSide = servizio,
        servingSlot = giocatore,
    )

    /** Il carattere come lo disegna la vista, alla dimensione data (sp). */
    private fun penna(
        vista: TextView,
        sp: Float,
        unita: Int = TypedValue.COMPLEX_UNIT_SP,
    ): TextPaint {
        val p = TextPaint(vista.paint)
        p.textSize = TypedValue.applyDimension(unita, sp, vista.resources.displayMetrics)
        return p
    }

    private fun larghezzaUtile(vista: TextView) = vista.width - vista.paddingLeft - vista.paddingRight

    // --- cifre ---

    private fun verificaCifre(
        quadrante: Quadrante,
        dpAttesi: Float,
    ) {
        val b = quadrante.binding
        listOf(b.team1Score, b.team2Score).forEach { cifre ->
            // Dimensione FISSA: con l'autoSize "AV" e "40" uscirebbero a misure diverse.
            assertEquals(TextView.AUTO_SIZE_TEXT_TYPE_NONE, cifre.autoSizeTextType)
            val attesa = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dpAttesi, cifre.resources.displayMetrics)
            assertEquals(attesa, cifre.textSize, 0.01f)

            val disponibile = larghezzaUtile(cifre)
            assertTrue("le cifre non sono state impaginate", disponibile > 0)
            // Il token piu' largo e' "AV" (vantaggio): se entra lui entrano 15, 30, 40, PV e 88.
            listOf("AV", "PV", "40", "15", "30", "88").forEach { testo ->
                val larghezza = penna(cifre, dpAttesi, TypedValue.COMPLEX_UNIT_DIP).measureText(testo)
                assertTrue("\"$testo\" misura ${larghezza}px: la grafica non e' nativa?", larghezza > testo.length * 2f)
                assertTrue("\"$testo\" a ${dpAttesi}dp e' largo ${larghezza}px e non entra nei ${disponibile}px", larghezza <= disponibile)
            }
            // E in altezza: senza il margine di font il testo sta fra ascent e descent.
            val metriche = penna(cifre, dpAttesi, TypedValue.COMPLEX_UNIT_DIP).fontMetrics
            val altezza = metriche.descent - metriche.ascent
            assertTrue("le cifre sono alte ${altezza}px e la vista ${cifre.height}px", altezza <= cifre.height)
        }
    }

    private fun verificaLati(quadrante: Quadrante) {
        val b = quadrante.binding
        listOf(b.team1Container, b.team2Container).forEach { lato ->
            val larghezza = quadrante.dp(lato.width)
            val altezza = quadrante.dp(lato.height)
            assertTrue("il lato e' largo ${larghezza}dp, ne servono almeno 78", larghezza >= 78f)
            assertTrue("il lato e' alto ${altezza}dp, ne servono almeno 72", altezza >= 72f)
        }
    }

    /** Le strisce stanno sotto il CENTRO delle colonne delle cifre, non alla meta' di qualcos'altro. */
    private fun verificaStrisce(quadrante: Quadrante) {
        val b = quadrante.binding
        listOf(
            Triple(b.team1Container, b.team1Score, b.team1Stripe),
            Triple(b.team2Container, b.team2Score, b.team2Stripe),
        ).forEach { (lato, cifre, striscia) ->
            val centroCifre = quadrante.rettangolo(cifre).exactCenterX()
            val centroStriscia = striscia.left + striscia.width / 2f
            assertEquals("la striscia non e' centrata sotto le cifre", centroCifre, centroStriscia, 1.5f)
            // Sotto le cifre, mai sovrapposta al bersaglio del lato.
            assertTrue(striscia.top >= lato.bottom)
        }
    }

    /** Un bersaglio non entra nell'altro: le zone morte fra le fasce toccabili sono vere. */
    private fun verificaBersagli(quadrante: Quadrante) {
        val b = quadrante.binding
        val alto = quadrante.rettangolo(b.touchTimer)
        val altoK = quadrante.rettangolo(b.touchKeeper)
        val lato1 = quadrante.rettangolo(b.team1Container)
        val lato2 = quadrante.rettangolo(b.team2Container)
        val menu = quadrante.rettangolo(b.btnMenu)
        assertTrue("cronometro e K non si toccano a meta'", alto.right <= altoK.left)
        assertTrue("i due lati non si sovrappongono", lato1.right <= lato2.left)
        assertTrue("i lati partono sotto i bersagli in alto", lato1.top >= alto.bottom && lato2.top >= altoK.bottom)
        assertTrue("il menu parte sotto i lati", menu.top >= lato1.bottom && menu.top >= lato2.bottom)
        assertTrue("il menu e' alto almeno 48dp", quadrante.dp(menu.height()) >= 48f)
        // D ed E non si toccano da sole: stanno sopra il menu e non intercettano niente.
        listOf(b.faceDetail, b.gestureHint, b.matchTimer, b.keeperTimer).forEach { testo ->
            assertFalse(testo.isClickable)
            assertFalse(testo.isFocusable)
        }
    }

    // --- tondo da 192dp ---

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight")
    fun `tondo da 192dp, cifre a 58dp, lati da 78x72dp, strisce centrate e bersagli separati`() {
        val q = apri()
        assertTrue(
            "la configurazione non e' tonda",
            RuntimeEnvironment
                .getApplication()
                .resources.configuration.isScreenRound,
        )
        q.applica(stato("AV", "40", giochi = "6-4 · 4-3", periodo = "Set 2"))

        verificaCifre(q, 58f)
        verificaLati(q)
        verificaStrisce(q)
        verificaBersagli(q)
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight")
    fun `tondo da 192dp, il gruppo cronometro e K sta dentro l'anello`() {
        val q = apri()
        q.applica(stato("1", "0", hasClock = true))
        q.viewModel.syncMatchTimer(5_052_000L, isRunning = false)
        q.viewModel.setKeeperTimerState(KeeperTimerState.Running(252))
        shadowOf(Looper.getMainLooper()).idle()

        val b = q.binding
        val cronometro = b.matchTimer
        val portiere = b.keeperTimer
        assertEquals("84:12", cronometro.text.toString())
        assertEquals("K 4:12", portiere.text.toString())

        val centro = q.dp(b.root.width) / 2f
        // Il cronometro e' allineato a destra, il K a sinistra: dal centro verso fuori.
        val sinistra = q.dp(cronometro.right) - q.dp(penna(cronometro, 16f, TypedValue.COMPLEX_UNIT_DIP).measureText("84:12").toInt())
        val destra = q.dp(portiere.left) + q.dp(penna(portiere, 13f, TypedValue.COMPLEX_UNIT_DIP).measureText("K 4:12").toInt())
        // Raggio interno dell'anello: la ProgressBar ha innerRadiusRatio 2.3, quindi 192/2.3 = 83.5dp.
        val raggio = centro * 2f / 2.3f
        // La corda a y=32dp. L'angolo alto del testo, che li' sfiorava l'anello, lo controlla
        // QuadranteDentroLAnelloTest sull'inchiostro vero.
        val y = 32f
        val semicorda = sqrt(raggio * raggio - (centro - y) * (centro - y))
        assertTrue("il cronometro esce a sinistra: $sinistra contro ${centro - semicorda}", sinistra >= centro - semicorda)
        assertTrue("il K esce a destra: $destra contro ${centro + semicorda}", destra <= centro + semicorda)
        // Le posizioni sono fisse: il K non si sposta quando il testo cambia.
        val primaDelCambio = portiere.left
        q.viewModel.setKeeperTimerState(KeeperTimerState.Finished)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(primaDelCambio, portiere.left)
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight")
    fun `nessun testo della fascia D e della fascia A e' tagliato`() {
        val q = apri()
        q.applica(stato("0", "0", giochi = "6-4 · 3-6 · 7-5 · 6-2 · 4-3", periodo = "Set 5"))
        val b = q.binding

        // Un cinque set e' il peggior caso di D: si stringe da sola fino a 9sp, e a 9sp deve entrare.
        val dettaglio = b.faceDetail.text.toString()
        assertEquals("Set 5 · 6-4 · 3-6 · 7-5 · 6-2", dettaglio)
        val minimo = penna(b.faceDetail, 9f).measureText(dettaglio)
        assertTrue("D a 9sp e' larga ${minimo}px, la vista ${larghezzaUtile(b.faceDetail)}px", minimo <= larghezzaUtile(b.faceDetail))

        // Il margine di corda di D (16dp) lascia la meta' superiore del cerchio all'altezza giusta.
        assertEquals(16f, q.dp(b.faceDetail.left), 0.5f)
        // La fascia A, a 16dp, entra nel suo spazio anche col cronometro piu' largo.
        val cronometro = penna(b.matchTimer, 16f, TypedValue.COMPLEX_UNIT_DIP).measureText("88:88")
        assertTrue(cronometro <= larghezzaUtile(b.matchTimer))
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight")
    fun `l'etichetta della fascia A senza cronometro e' bianca`() {
        val q = apri()
        q.applica(stato("0", "15", giochi = "6-4 · 4-3", periodo = "Set 2"))

        assertEquals(
            "4 – 3",
            q.binding.matchTimer.text
                .toString(),
        )
        assertEquals(0xFFFFFFFF.toInt(), q.binding.matchTimer.currentTextColor)
    }

    // --- tondo da 227dp ---

    @Test
    @Config(qualifiers = "w227dp-h227dp-round-notnight")
    fun `tondo da 227dp, cifre a 68dp, pallino da 10dp, strisce da 48x5dp`() {
        val q = apri()
        q.applica(stato("AV", "40", giochi = "6-4", periodo = "Set 2", servizio = 1))

        verificaCifre(q, 68f)
        verificaLati(q)
        verificaStrisce(q)
        verificaBersagli(q)
        val b = q.binding
        assertEquals(10f, q.dp(b.team1ServeDot.width), 0.5f)
        assertEquals(48f, q.dp(b.team1Stripe.width), 0.5f)
        assertEquals(5f, q.dp(b.team1Stripe.height), 0.5f)
    }

    // --- quadrato ---

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround-notnight")
    fun `quadrato, i margini di fascia stanno dentro l'anello e le misure restano quelle del tondo`() {
        val q = apri()
        q.applica(stato("AV", "40", giochi = "6-4", periodo = "Set 2", servizio = 2))
        val b = q.binding

        assertFalse(
            RuntimeEnvironment
                .getApplication()
                .resources.configuration.isScreenRound,
        )
        verificaCifre(q, 58f)
        verificaLati(q)
        verificaStrisce(q)
        verificaBersagli(q)
        // Margini a 12dp: la riga di stato e il dettaglio stanno 3dp dentro l'anello lungo la cornice.
        assertEquals(12f, q.dp(b.gestureHint.left), 0.5f)
        assertEquals(12f, q.dp(b.faceDetail.left), 0.5f)
        // L'anello resta: e' la prima vista della radice, e sul quadrato segue la cornice (W3b).
        assertTrue(b.keeperProgressBar.parent === b.root)
        assertTrue(b.keeperProgressBar.progressDrawable is AnelloQuadrato)
    }

    // --- fascia A: TalkBack e posizione ---

    /**
     * TalkBack vede un nodo solo se la vista e' importante per l'accessibilita'. Con "auto" il
     * bersaglio dei game, nella racchetta, non lo e': non e' cliccabile (non e' un comando) e la
     * descrizione la mette solo il delegato, che per View.isImportantForAccessibility non conta.
     * Risultato: i game del set non venivano mai letti.
     */
    private fun verificaBersaglioContestoLeggibile(quadrante: Quadrante) {
        val bersaglio = quadrante.binding.touchTimer
        assertTrue("il bersaglio della fascia A non e' esposto a TalkBack", bersaglio.isImportantForAccessibility)
        val nodo = bersaglio.createAccessibilityNodeInfo()
        assertFalse("il nodo non ha descrizione", nodo.contentDescription.isNullOrEmpty())
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight")
    fun `calcio, il bersaglio del cronometro e' esposto a TalkBack con la sua descrizione`() {
        val q = apri()
        q.applica(stato("1", "0", hasClock = true))
        verificaBersaglioContestoLeggibile(q)
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight")
    fun `tennis, il bersaglio dei game e' esposto a TalkBack con la sua descrizione`() {
        val q = apri()
        q.applica(stato("0", "15", giochi = "6-4 · 4-3", periodo = "Set 2"))
        verificaBersaglioContestoLeggibile(q)
        assertTrue(
            q.binding.touchTimer
                .createAccessibilityNodeInfo()
                .contentDescription
                .contains("4 – 3"),
        )
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight")
    fun `tennis, i game del set stanno al centro dello schermo e nel calcio il cronometro resta a sinistra`() {
        val q = apri()
        q.applica(stato("0", "15", giochi = "6-4 · 4-3", periodo = "Set 2"))
        val centroSchermo = q.binding.root.width / 2f
        val game = q.binding.matchTimer
        assertEquals(
            "i game non sono centrati: la vista va da ${game.left} a ${game.right}",
            centroSchermo,
            (game.left + game.right) / 2f,
            1.5f,
        )
        assertEquals(Gravity.CENTER, game.gravity)

        q.applica(stato("1", "0", hasClock = true))
        // Col cronometro l'allineamento a destra resta: il testo finisce prima del centro, dove
        // comincia il K, e non si sposta quando cambiano le cifre.
        assertTrue("il cronometro non e' piu' a sinistra del centro", q.binding.matchTimer.right <= centroSchermo)
        assertEquals(Gravity.END or Gravity.CENTER_VERTICAL, q.binding.matchTimer.gravity)
    }

    // --- carattere di sistema grande ---

    /**
     * Le cifre nella layout VERA della vista, con i token che il punteggio puo' mostrare: una riga,
     * il testo intero, la riga piu' stretta della vista. Con maxLines=1 e senza ellipsize una cifra
     * che non entra non va a capo ne' mostra i puntini: viene tagliata in silenzio, "AV" diventa
     * "A" e "40" diventa "4", cioe' un punteggio sbagliato a schermo. measureText non lo vede: lo
     * vede solo la layout.
     */
    private fun verificaCifreNellaLayout(
        quadrante: Quadrante,
        scalaCaratteri: Float,
    ) {
        val b = quadrante.binding
        listOf("AV", "88", "40", "10").forEach { testo ->
            quadrante.applica(stato(testo, testo))
            listOf(b.team1Score, b.team2Score).forEach { cifre ->
                assertEquals(testo, cifre.text.toString())
                assertEquals(scalaCaratteri, cifre.resources.configuration.fontScale, 0f)
                val layout = cifre.layout
                assertEquals("\"$testo\" va a capo a fontScale $scalaCaratteri", 1, layout.lineCount)
                assertEquals("\"$testo\" e' tagliato a fontScale $scalaCaratteri", testo.length, layout.getLineEnd(0))
                assertTrue(
                    "\"$testo\" e' largo ${layout.getLineWidth(0)}px nei ${larghezzaUtile(cifre)}px, fontScale $scalaCaratteri",
                    layout.getLineWidth(0) <= larghezzaUtile(cifre),
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight")
    fun `tondo da 192dp, a fontScale 1,24 le cifre restano intere`() {
        val q = apri(1.24f)
        verificaCifreNellaLayout(q, 1.24f)
        verificaCifre(q, 58f)
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight")
    fun `tondo da 192dp, a fontScale 1,0 le cifre restano intere`() {
        val q = apri(1f)
        verificaCifreNellaLayout(q, 1f)
        verificaCifre(q, 58f)
    }

    @Test
    @Config(qualifiers = "w227dp-h227dp-round-notnight")
    fun `tondo da 227dp, a fontScale 1,24 le cifre restano intere`() {
        val q = apri(1.24f)
        verificaCifreNellaLayout(q, 1.24f)
        verificaCifre(q, 68f)
    }

    @Test
    @Config(qualifiers = "w227dp-h227dp-round-notnight")
    fun `tondo da 227dp, a fontScale 1,0 le cifre restano intere`() {
        val q = apri(1f)
        verificaCifreNellaLayout(q, 1f)
        verificaCifre(q, 68f)
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround-notnight")
    fun `quadrato, a fontScale 1,24 le cifre restano intere`() {
        val q = apri(1.24f)
        verificaCifreNellaLayout(q, 1.24f)
        verificaCifre(q, 58f)
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround-notnight")
    fun `quadrato, a fontScale 1,0 le cifre restano intere`() {
        val q = apri(1f)
        verificaCifreNellaLayout(q, 1f)
        verificaCifre(q, 58f)
    }

    @Test
    @Config(qualifiers = "w227dp-h227dp-notround-notnight")
    fun `quadrato grande, misure del tondo grande e margini dentro l'anello`() {
        val q = apri()
        q.applica(stato("AV", "40", giochi = "6-4", periodo = "Set 2"))
        val b = q.binding

        verificaCifre(q, 68f)
        verificaLati(q)
        verificaStrisce(q)
        assertEquals(12f, q.dp(b.gestureHint.left), 0.5f)
    }

    // --- i pallini del servizio: uno o due, senza spostare niente ---

    /** I pallini visibili del lato: quanti sono. */
    private fun pallini(
        q: Quadrante,
        lato: Int,
    ): Int {
        val b = q.binding
        val viste = if (lato == 1) listOf(b.team1ServeDot, b.team1ServeDotSecond) else listOf(b.team2ServeDot, b.team2ServeDotSecond)
        return viste.count { it.visibility == View.VISIBLE }
    }

    /** Il rettangolo del testo che le cifre disegnano davvero, nelle coordinate del loro lato. */
    private fun inchiostro(
        cifre: TextView,
        testo: String,
    ): Rect {
        val limiti = Rect()
        cifre.paint.getTextBounds(testo, 0, testo.length, limiti)
        val x = cifre.left + cifre.paddingLeft + (larghezzaUtile(cifre) - cifre.paint.measureText(testo)) / 2f
        val base = cifre.top + cifre.baseline
        return Rect((x + limiti.left).toInt(), base + limiti.top, (x + limiti.right).toInt(), base + limiti.bottom)
    }

    /**
     * Uno o due pallini: stessa misura, il primo fermo, il secondo accanto verso le cifre; niente
     * sposta le cifre, e i pallini non toccano il testo ne' escono dal lato o dal cerchio.
     */
    private fun verificaPallini(
        q: Quadrante,
        dotDp: Float,
        tondo: Boolean,
    ) {
        val b = q.binding
        val lati =
            listOf(
                Triple(b.team1Container, b.team1Score, listOf(b.team1ServeDot, b.team1ServeDotSecond)),
                Triple(b.team2Container, b.team2Score, listOf(b.team2ServeDot, b.team2ServeDotSecond)),
            )
        // Il caso peggiore per le cifre: i token piu' larghi e piu' alti.
        val token = listOf("AV", "PV", "40", "15", "30", "88")

        lati.forEachIndexed { indice, (lato, cifre, dots) ->
            val squadra = indice + 1
            val altro = 3 - squadra
            q.applica(stato("40", "40", giochi = "6-4", periodo = "Set 2"))
            val cifreSenza = Rect(cifre.left, cifre.top, cifre.right, cifre.bottom)
            q.applica(stato("40", "40", giochi = "6-4", periodo = "Set 2", servizio = squadra, giocatore = 1))
            assertEquals("batte il primo di $squadra: un pallino", 1, pallini(q, squadra))
            assertEquals(0, pallini(q, altro))
            val primoDa = Rect(dots[0].left, dots[0].top, dots[0].right, dots[0].bottom)
            q.applica(stato("40", "40", giochi = "6-4", periodo = "Set 2", servizio = squadra, giocatore = 2))
            assertEquals("batte il secondo di $squadra: due pallini", 2, pallini(q, squadra))
            assertEquals(0, pallini(q, altro))
            // Le cifre e il primo pallino non si muovono quando compare il secondo.
            assertEquals(cifreSenza, Rect(cifre.left, cifre.top, cifre.right, cifre.bottom))
            assertEquals(primoDa, Rect(dots[0].left, dots[0].top, dots[0].right, dots[0].bottom))

            dots.forEach {
                assertEquals("pallino uguale a quello di oggi", dotDp, q.dp(it.width), 0.5f)
                assertEquals(dotDp, q.dp(it.height), 0.5f)
            }
            // Affiancati, con un piccolo spazio, alla stessa altezza.
            assertEquals(dots[0].top, dots[1].top)
            val spazio = if (squadra == 1) dots[1].left - dots[0].right else dots[0].left - dots[1].right
            assertTrue("fra i pallini ci sono ${q.dp(spazio)}dp", q.dp(spazio) in 2f..5f)
            // Il secondo e' verso il centro: dal lato esterno il primo, poi il secondo.
            if (squadra == 1) assertTrue(dots[1].left > dots[0].left) else assertTrue(dots[1].right < dots[0].right)

            // Dentro il lato.
            val sulLato = Rect(0, 0, lato.width, lato.height)
            dots.forEach { assertTrue("il pallino esce dal lato", sulLato.contains(it.left, it.top, it.right, it.bottom)) }

            // Mai sopra il testo, per nessuno dei punteggi piu' larghi.
            val coppia = Rect(minOf(dots[0].left, dots[1].left), dots[0].top, maxOf(dots[0].right, dots[1].right), dots[0].bottom)
            token.forEach { testo ->
                cifre.text = testo
                // Dalle coordinate della cifra a quelle del lato: in mezzo c'e' il suo foglio.
                val foglio = cifre.parent as View
                val segno = inchiostro(cifre, testo).apply { offset(foglio.left, foglio.top) }
                assertFalse("i pallini toccano \"$testo\": $coppia contro $segno", Rect.intersects(coppia, segno))
            }
            cifre.text = "40"

            if (tondo) {
                // Gli spigoli dei pallini stanno dentro il cerchio dello schermo.
                val raggio = q.radice.width / 2f
                dots.forEach { punto ->
                    val r = q.rettangolo(punto)
                    listOf(r.left to r.top, r.right to r.top, r.left to r.bottom, r.right to r.bottom).forEach { (x, y) ->
                        val distanza = sqrt((x - raggio) * (x - raggio) + (y - raggio) * (y - raggio))
                        assertTrue(
                            "uno spigolo e' a ${q.dp(distanza.toInt())}dp dal centro, il raggio e' ${q.dp(raggio.toInt())}dp",
                            distanza <= raggio,
                        )
                    }
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight")
    fun `tondo da 192dp, uno o due pallini senza spostare niente`() {
        val q = apri()
        verificaPallini(q, 8f, tondo = true)
    }

    @Test
    @Config(qualifiers = "w227dp-h227dp-round-notnight")
    fun `tondo da 227dp, uno o due pallini senza spostare niente`() {
        val q = apri()
        verificaPallini(q, 10f, tondo = true)
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround-notnight")
    fun `quadrato, uno o due pallini senza spostare niente`() {
        val q = apri()
        verificaPallini(q, 8f, tondo = false)
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight")
    fun `nel singolare un pallino, a partita finita e nel calcio nessuno`() {
        val q = apri()
        q.applica(stato("40", "30", giochi = "6-4", periodo = "Set 2", servizio = 2, giocatore = 0))
        assertEquals(1, pallini(q, 2))
        assertEquals(0, pallini(q, 1))
        q.applica(stato("2", "0", giochi = "6-4", periodo = "", finita = true))
        assertEquals(0, pallini(q, 1) + pallini(q, 2))
        q.applica(stato("1", "0", hasClock = true))
        assertEquals(0, pallini(q, 1) + pallini(q, 2))
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-notnight")
    fun `TalkBack, il lato che serve dice anche chi batte`() {
        val q = apri()
        val b = q.binding
        q.applica(stato("40", "30", periodo = "Set 1", servizio = 1, giocatore = 2))
        assertTrue(
            b.team1Container.contentDescription
                .toString()
                .endsWith("Team 1 serving, second player"),
        )
        assertFalse(
            b.team2Container.contentDescription
                .toString()
                .contains("serving"),
        )
        q.applica(stato("40", "30", periodo = "Set 1", servizio = 2, giocatore = 1))
        assertTrue(
            b.team2Container.contentDescription
                .toString()
                .endsWith("Team 2 serving, first player"),
        )
        assertFalse(
            b.team1Container.contentDescription
                .toString()
                .contains("serving"),
        )
        q.applica(stato("40", "30", periodo = "Set 1", servizio = 2, giocatore = 0))
        assertTrue(
            b.team2Container.contentDescription
                .toString()
                .endsWith("Team 2 serving"),
        )
    }

    @Test
    @Config(qualifiers = "it-w192dp-h192dp-round-notnight")
    fun `TalkBack in italiano`() {
        val q = apri()
        q.applica(stato("40", "30", periodo = "Set 1", servizio = 1, giocatore = 2))
        assertTrue(
            q.binding.team1Container.contentDescription
                .toString()
                .endsWith("Squadra 1 al servizio, secondo giocatore"),
        )
    }
}
