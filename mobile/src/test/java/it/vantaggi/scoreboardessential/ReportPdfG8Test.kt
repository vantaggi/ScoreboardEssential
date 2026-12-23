package it.vantaggi.scoreboardessential

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.card.MaterialCardView
import it.vantaggi.scoreboardessential.cartelli.BarraDiSquadra
import it.vantaggi.scoreboardessential.core.TeamInk
import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.domain.models.MatchEvent
import it.vantaggi.scoreboardessential.domain.models.MatchEventType
import it.vantaggi.scoreboardessential.domain.models.MatchReportData
import it.vantaggi.scoreboardessential.utils.MatchReportUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import it.vantaggi.scoreboardessential.shared.R as SharedR

/**
 * Passo G-8, il report PDF. Esce dal telefono e si stampa, quindi sta su CARTA CHIARA (DESIGN.md,
 * conflitto 14): gli stessi ruoli del tema scuro nei valori `print_*`. Qui si controlla che la
 * pagina non abbia colori Street, colori scritti a mano o maiuscolo, che ogni testo sia Inter con
 * cifre tabulari e al massimo tre pesi, che i colori dei lati siano quelli della partita (come nella
 * Cronaca) sui fogli pieni, che il testo regga 4,5:1 sul suo fondo e che la pagina stia in un
 * foglio A4. Ogni controllo ha la sua falsificazione.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w411dp-h923dp-xxhdpi")
class ReportPdfG8Test {
    private val base: Context get() = ApplicationProvider.getApplicationContext()
    private val tema: Context get() = ContextThemeWrapper(base, R.style.Theme_ScoreboardEssential)

    private fun file(percorso: String) = File("src/main/$percorso")

    private val carta get() = base.getColor(R.color.background_canvas_print)

    private fun giocatore(nome: String) = PlayerWithRoles(Player(playerName = nome, appearances = 3, goals = 2), emptyList())

    private fun gol(
        nome: String,
        id: Int,
        lato: Int = 1,
    ) = MatchEvent(timestamp = "10:00", event = "GOL", team = lato, player = nome, type = MatchEventType.SCORE, playerId = id)

    private fun partita(
        giocatori1: Int = 11,
        giocatori2: Int = 11,
        colore1: Int? = null,
        colore2: Int? = null,
    ) = MatchReportData(
        team1Name = "Rossi 1",
        team1Score = 3,
        team1Color = colore1,
        team1Players = List(giocatori1) { giocatore("Giocatore Uno $it") },
        team2Name = "Blu 2",
        team2Score = 2,
        team2Color = colore2,
        team2Players = List(giocatori2) { giocatore("Giocatore Due $it") },
        matchEvents = listOf(gol("Giocatore Uno 3", 3), gol("Giocatore Uno 3", 3), gol("Giocatore Due 5", 15, lato = 2)),
    )

    private fun pagina(dati: MatchReportData = partita()) = MatchReportUtils.buildReportView(tema, dati, attributesScorer = true)

    private fun tutti(radice: View): List<View> =
        listOf(radice) + ((radice as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { tutti(g.getChildAt(it)) } } ?: emptyList())

    private fun testi(radice: View) = tutti(radice).filterIsInstance<TextView>()

    // --- Niente Street, niente colori scritti a mano, niente maiuscolo ---

    private val street =
        "concrete_gray|stencil_white|sidewalk_gray|graffiti_[a-z_]+|asphalt_[a-z]+|outline_gray|neon_cyan|" +
            "team_spray_yellow|team_electric_green|error_red|error_text"

    /** Toglie i commenti (che possono nominare i colori di prima o un esadecimale) prima di cercare i difetti. */
    private fun senzaCommenti(testo: String) =
        testo
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("(?m)^\\s*//.*$"), "")

    private fun difetti(sorgente: String): List<String> {
        val s = senzaCommenti(sorgente)
        val trovati = mutableListOf<String>()
        Regex("@color/($street)|R\\.color\\.($street)").findAll(s).forEach { trovati += it.value }
        // Un colore scritto a mano: #RRGGBB o #AARRGGBB, oppure Color.rgb / parseColor / 0xFF...
        Regex("#[0-9A-Fa-f]{6,8}\\b|Color\\.(rgb|argb|parseColor)|0x[Ff][Ff][0-9A-Fa-f]{6}").findAll(s).forEach { trovati += it.value }
        if (s.contains("textAllCaps=\"true\"") || s.contains("isAllCaps") || s.contains(".uppercase(") || s.contains(".toUpperCase(")) {
            trovati += "maiuscolo"
        }
        if (s.contains("Street\"") || s.contains(".Street") || s.contains("_Street")) trovati += "stile Street"
        if (Regex("(android:elevation|app:cardElevation)=\"(?!0dp)[^\"]+\"").containsMatchIn(s)) trovati += "ombra"
        return trovati
    }

    @Test
    fun `nessun colore Street ne' colore scritto a mano ne' maiuscolo ne' ombra nei file del PDF`() {
        val file =
            listOf(
                "res/layout/pdf_match_report.xml",
                "java/it/vantaggi/scoreboardessential/utils/MatchReportUtils.kt",
            )
        for (percorso in file) {
            val sorgente = file(percorso).readText()
            assertEquals("$percorso: ${difetti(sorgente)}", emptyList<String>(), difetti(sorgente))
        }
    }

    // Falsificazione: ogni difetto, messo in un esempio, viene trovato; e un commento che lo nomina no.
    @Test
    fun `il controllo del PDF vede ciascun difetto`() {
        assertTrue(difetti("""<TextView android:textColor="@color/stencil_white" />""").isNotEmpty())
        assertTrue(difetti("""<View android:background="@color/asphalt_dark" />""").isNotEmpty())
        assertTrue(difetti("""setTextColor(context.getColor(R.color.sidewalk_gray))""").isNotEmpty())
        assertTrue(difetti("""<View android:background="#121212" />""").isNotEmpty())
        assertTrue(difetti("""setBackgroundColor(Color.parseColor("#E0E0E0"))""").isNotEmpty())
        assertTrue(difetti("""<TextView android:textAllCaps="true" />""").isNotEmpty())
        assertTrue(difetti("""titolo.text = titolo.text.toString().uppercase()""").isNotEmpty())
        assertTrue(difetti("""setTextAppearance(R.style.TextAppearance_App_BodyLarge_Street)""").isNotEmpty())
        assertTrue(difetti("""<View android:elevation="4dp" />""").isNotEmpty())
        val commento = """<!-- il vecchio #121212 e @color/stencil_white --> <View android:elevation="0dp" />"""
        assertEquals(emptyList<String>(), difetti(commento))
    }

    @Test
    fun `le stringhe del PDF non sono in maiuscolo in nessuna lingua`() {
        fun maiuscolo(valore: String) = valore.any { it.isLetter() } && valore == valore.uppercase()
        for (lingua in listOf("values", "values-it")) {
            val xml = file("res/$lingua/strings.xml").readText()
            val stringhe =
                Regex("<string name=\"((?:report_pdf_[a-z_]+)|label_formations)\">([^<]*)</string>")
                    .findAll(xml)
                    .associate { it.groupValues[1] to it.groupValues[2] }
            assertTrue("$lingua: poche stringhe ${stringhe.keys}", stringhe.size >= 6)
            val gridate = stringhe.filterValues { maiuscolo(it) }
            assertEquals("$lingua: ${gridate.keys}", emptyMap<String, String>(), gridate)
        }
        // Falsificazione: i testi di prima erano tutti maiuscoli e il controllo li vede.
        assertTrue(maiuscolo("MATCH REPORT"))
        assertTrue(maiuscolo("TABELLINO MARCATORI"))
        assertTrue(!maiuscolo("Match report"))
        assertTrue(!maiuscolo("Tabellino marcatori"))
    }

    @Test
    fun `i colori Street del PDF non esistono piu' in colors xml`() {
        val colori = file("res/values/colors.xml").readText()
        for (nome in listOf("asphalt_black", "stencil_white", "sidewalk_gray", "background_surface_print", "border_subtle_print")) {
            assertTrue("$nome e' ancora definito", !colori.contains("name=\"$nome\""))
        }
        // La carta e' fatta di token con nome di ruolo, nessuno e' un colore di prima.
        for (nome in listOf(
            "background_canvas_print",
            "text_primary_print",
            "text_secondary_print",
        )) {
            assertTrue("$nome manca", colori.contains("name=\"$nome\""))
        }
    }

    // --- Cifre tabulari, Inter, tre pesi ---

    @Test
    fun `ogni testo della pagina ha le cifre tabulari`() {
        val vista = pagina()
        val tutte = testi(vista)

        assertTrue("pochi testi: ${tutte.size}", tutte.size >= 30)
        val senza = tutte.filter { it.fontFeatureSettings?.contains("tnum") != true }.map { it.text.toString() }
        assertEquals(emptyList<String>(), senza)
        // Tabulari davvero: "11" e "88" occupano lo stesso spazio nelle righe di testo.
        val nome = vista.findViewById<LinearLayout>(R.id.pdf_team1_players_list).getChildAt(0) as TextView
        assertEquals(larghezza(nome, "11"), larghezza(nome, "88"), 0.01f)
        // Falsificazione: senza la feature le cifre di Inter sono proporzionali e "11" e "88" misurano diverso.
        val libero = TextView(tema).apply { typeface = nome.typeface }
        assertNull(libero.fontFeatureSettings)
        assertTrue(Math.abs(larghezza(libero, "11") - larghezza(libero, "88")) > 1f)
    }

    private fun larghezza(
        vista: TextView,
        testo: String,
    ): Float = Paint(vista.paint).apply { textSize = 100f }.measureText(testo)

    private fun inter(
        peso: Int,
        vista: TextView,
    ) = Paint().apply {
        typeface = Typeface.create(ResourcesCompat.getFont(base, SharedR.font.inter)!!, peso, false)
        textSize = 100f
        letterSpacing = vista.letterSpacing
        fontFeatureSettings = "tnum"
    }

    @Test
    fun `il testo e' Inter in al massimo tre pesi, e titolo e nomi delle squadre sono in Anton`() {
        val vista = pagina()

        val pesi = testi(vista).map { it.paint.typeface.weight }.toSet()
        assertTrue("pesi usati: $pesi", pesi.isNotEmpty() && pesi.size <= 3 && pesi.all { it in setOf(400, 500, 600) })
        // Il titolo e i nomi delle squadre sono in Anton, i giocatori in Inter 400: la larghezza e' quella del file.
        val giocatore = vista.findViewById<LinearLayout>(R.id.pdf_team1_players_list).getChildAt(0) as TextView
        assertEquals(400, giocatore.paint.typeface.weight)
        assertEquals(inter(400, giocatore).measureText("Giocatore Uno 3"), larghezza(giocatore, "Giocatore Uno 3"), 0.5f)
        val anton =
            Paint().apply {
                typeface = ResourcesCompat.getFont(base, SharedR.font.anton)
                textSize = 100f
                fontFeatureSettings =
                    "tnum"
            }
        for (id in listOf(R.id.pdf_title, R.id.pdf_team1_name, R.id.pdf_team2_players_title)) {
            assertEquals(anton.measureText("Rossi"), larghezza(vista.findViewById(id), "Rossi"), 0.5f)
        }
        // Falsificazione: un grassetto di sistema ha peso 700 e il controllo lo scarta.
        assertTrue(Typeface.DEFAULT_BOLD.weight !in setOf(400, 500, 600))
    }

    // --- Colori dei lati: quelli della partita, sui fogli e nelle barre ---

    /** La pagina come esce, a un pixel per punto. */
    private fun disegna(vista: View): Bitmap {
        vista.measure(
            View.MeasureSpec.makeMeasureSpec(595, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(842, View.MeasureSpec.UNSPECIFIED),
        )
        vista.layout(0, 0, 595, vista.measuredHeight)
        return Bitmap.createBitmap(595, vista.measuredHeight, Bitmap.Config.ARGB_8888).also { vista.draw(Canvas(it)) }
    }

    /** Il colore del foglio di un lato, preso accanto al bordo, a meta' altezza: li' non ci sono ne' nome ne' cifra. */
    private fun fogli(vista: View): Pair<Int, Int> {
        val foto = disegna(vista)
        val fogli = vista.findViewById<View>(R.id.pdf_fogli)
        val riquadro = Rect(0, 0, fogli.width, fogli.height)
        (vista as ViewGroup).offsetDescendantRectToMyCoords(fogli, riquadro)
        val y = riquadro.centerY()
        val dentro = vista.resources.getDimensionPixelSize(R.dimen.space_24)
        return foto.getPixel(riquadro.left + dentro, y) to foto.getPixel(riquadro.right - dentro, y)
    }

    private fun barra(
        vista: View,
        id: Int,
    ) = vista.findViewById<TextView>(id).compoundDrawables[0] as BarraDiSquadra

    @Test
    fun `i fogli e le barre hanno i colori della partita, e il lato 2 e' spezzato`() {
        val bluNotte = 0xFF1A237E.toInt()
        val giallo = 0xFFFFD600.toInt()
        val vista = pagina(partita(colore1 = bluNotte, colore2 = giallo))

        assertEquals(bluNotte to giallo, fogli(vista))
        for (tipo in listOf(
            R.id.pdf_team1_players_title to R.id.pdf_team2_players_title,
            R.id.pdf_team1_scorers_title to R.id.pdf_team2_scorers_title,
        )) {
            assertEquals(bluNotte to false, barra(vista, tipo.first).let { it.colore to it.spezzata })
            assertEquals(giallo to true, barra(vista, tipo.second).let { it.colore to it.spezzata })
        }
    }

    @Test
    fun `senza colore scelto i fogli hanno i predefiniti dei lati, pieni anche con l'app scura`() {
        val predefiniti = base.getColor(R.color.team_side_1) to base.getColor(R.color.team_side_2)
        assertEquals(predefiniti, fogli(pagina(partita())))
        // L'app in alto contrasto ha i fogli neri: il foglio stampato no.
        val contrasto = ContextThemeWrapper(base, R.style.Theme_ScoreboardEssential)
        contrasto.theme.applyStyle(R.style.ThemeOverlay_App_AltoContrasto, true)
        assertEquals(predefiniti, fogli(MatchReportUtils.buildReportView(contrasto, partita(), attributesScorer = true)))
    }

    // --- Contrasto del testo sul suo fondo ---

    @Test
    fun `ogni testo della pagina e' leggibile con qualunque colore di squadra`() {
        for (colore in listOf(null, 0xFFFFD600.toInt(), 0xFF1A237E.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFE5383B.toInt())) {
            val vista = pagina(partita(colore1 = colore, colore2 = colore))
            val sulFoglio =
                mapOf(
                    R.id.pdf_team1_name to (colore ?: base.getColor(R.color.team_side_1)),
                    R.id.pdf_team2_name to (colore ?: base.getColor(R.color.team_side_2)),
                )
            for (testo in testi(vista)) {
                val c = TeamInk.contrast(testo.currentTextColor, sulFoglio[testo.id] ?: carta)
                assertTrue("\"${testo.text}\" con squadra $colore fa %.2f:1".format(c), c >= 4.5)
            }
        }
        // Falsificazione: i testi del tema scuro su carta non passano.
        assertTrue(TeamInk.contrast(base.getColor(R.color.text_primary_standard), carta) < 4.5)
    }

    @Test
    fun `la pagina e' carta bianca, senza card ne' ombre`() {
        val vista = pagina()
        assertEquals(carta, (vista.background as ColorDrawable).color)
        assertTrue(tutti(vista).none { it is MaterialCardView })
        assertTrue(tutti(vista).all { it.elevation == 0f })
    }

    @Test
    fun `sotto il titolo ci sono sport, inizio e durata, e senza niente la riga non c'e'`() {
        val completa = pagina(partita().copy(sportId = "football", startedAt = 1_790_190_240_000L, elapsedMillis = 62 * 60_000L))
        assertEquals("Rossi 1, Blu 2", completa.findViewById<TextView>(R.id.pdf_title).text.toString())
        val riga = completa.findViewById<TextView>(R.id.pdf_subtitle).text.toString()
        assertTrue(riga, riga.startsWith("Calcio · ") && riga.contains("settembre 2026") && riga.endsWith(" · 1 h 02 min"))
        assertEquals(View.GONE, pagina().findViewById<View>(R.id.pdf_subtitle).visibility)
    }

    // --- La pagina sta in un A4, anche col carattere ingrandito del telefono ---

    @Test
    fun `la pagina si disegna a densita 1 e carattere 100 per cento anche su un telefono denso`() {
        // Questo test gira a xxhdpi (densita 3): con quella la pagina da 595 punti conterrebbe venti caratteri per riga.
        assertEquals(3f, base.resources.displayMetrics.density, 0.01f)
        val vista = pagina()

        assertEquals(1f, vista.resources.displayMetrics.density, 0.001f)
        assertEquals(1f, vista.resources.configuration.fontScale, 0.001f)
        assertEquals(16, vista.resources.getDimensionPixelSize(R.dimen.space_16))
    }

    @Test
    fun `un report di calcio a undici contro undici sta in un foglio A4`() {
        val vista = pagina(partita(giocatori1 = 11, giocatori2 = 11))
        vista.measure(
            View.MeasureSpec.makeMeasureSpec(595, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(842, View.MeasureSpec.UNSPECIFIED),
        )

        assertTrue("la pagina e' alta ${vista.measuredHeight} su 842", vista.measuredHeight in 300..842)
        // Falsificazione: con quindici giocatori per lato la pagina cresce, quindi il controllo misura davvero il contenuto.
        val lunga = pagina(partita(giocatori1 = 15, giocatori2 = 15))
        lunga.measure(
            View.MeasureSpec.makeMeasureSpec(595, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(842, View.MeasureSpec.UNSPECIFIED),
        )
        assertTrue(lunga.measuredHeight > vista.measuredHeight)
    }

    // --- Stati: vuoto, e il tabellino solo dove c'e' un marcatore ---

    @Test
    fun `una squadra senza giocatori ha lo stato vuoto in testo secondario`() {
        val vista = pagina(partita(giocatori1 = 0, giocatori2 = 2))

        val vuota = vista.findViewById<LinearLayout>(R.id.pdf_team1_players_list)
        assertEquals(1, vuota.childCount)
        val stato = vuota.getChildAt(0) as TextView
        assertEquals(base.getString(R.string.report_pdf_no_players), stato.text.toString())
        assertEquals(base.getColor(R.color.text_secondary_print), stato.currentTextColor)
        assertEquals(2, vista.findViewById<LinearLayout>(R.id.pdf_team2_players_list).childCount)
    }

    @Test
    fun `il tabellino elenca i marcatori attribuiti e non compare dove non si attribuisce`() {
        val conMarcatori = pagina()

        fun righe(id: Int) =
            conMarcatori.findViewById<LinearLayout>(id).let { l ->
                (0 until l.childCount).map { i ->
                    testi(l.getChildAt(i)).map {
                        it.text.toString()
                    }
                }
            }
        assertEquals(listOf(listOf("Giocatore Uno 3", "2")), righe(R.id.pdf_team1_scorers_list))
        assertEquals(listOf(listOf("Giocatore Due 5", "1")), righe(R.id.pdf_team2_scorers_list))

        val padel = MatchReportUtils.buildReportView(tema, partita(), attributesScorer = false)
        for (id in listOf(R.id.pdf_formations_title, R.id.pdf_formations, R.id.pdf_scorers_title, R.id.pdf_scorers)) {
            assertEquals(View.GONE, padel.findViewById<View>(id).visibility)
        }
    }

    /** Rosso se la pagina non si rimpicciolisce: con 18 giocatori per parte la fine del report usciva dal foglio. */
    @Test
    fun `un report piu' lungo del foglio si rimpicciolisce e ci sta tutto`() {
        fun altezza(dati: MatchReportData): Int {
            val vista = pagina(dati)
            vista.measure(
                View.MeasureSpec.makeMeasureSpec(595, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(842, View.MeasureSpec.UNSPECIFIED),
            )
            return vista.measuredHeight
        }
        val normale = altezza(partita())
        assertEquals("11 contro 11 ($normale punti) resta a grandezza vera", 1f, MatchReportUtils.scalaDellaPagina(normale, 842))
        val lunga = altezza(partita(giocatori1 = 30, giocatori2 = 30))
        assertTrue("il caso di prova non esce dal foglio: $lunga", lunga > 842)
        assertTrue(lunga * MatchReportUtils.scalaDellaPagina(lunga, 842) <= 842.5f)
    }
}
