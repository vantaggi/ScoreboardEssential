package it.vantaggi.scoreboardessential.utils

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.util.DisplayMetrics
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.cartelli.Cartelli
import it.vantaggi.scoreboardessential.cartelli.FogliInMostra
import it.vantaggi.scoreboardessential.domain.models.MatchEvent
import it.vantaggi.scoreboardessential.domain.models.MatchEventType
import it.vantaggi.scoreboardessential.domain.models.MatchReportData
import it.vantaggi.scoreboardessential.sportLabel
import it.vantaggi.scoreboardessential.ui.chronicle.ChronicleText
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.text.DateFormat
import java.util.Date

object MatchReportUtils {
    /**
     * Scrive il PDF e restituisce l'Intent per condividerlo, oppure null se il file non si e'
     * potuto scrivere: condividere comunque manderebbe un PDF troncato, o quello precedente.
     *
     * [attributesScorer] viene dalle capacita' dello sport: dove non si chiede chi ha segnato
     * (padel) formazioni e tabellino non hanno niente di vero da mostrare e si nascondono.
     */
    fun generateAndGetShareIntent(
        context: Context,
        data: MatchReportData,
        attributesScorer: Boolean,
    ): Intent? {
        val view = buildReportView(context, data, attributesScorer)

        // PDF Generation
        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 size
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas

        val measureWidth = View.MeasureSpec.makeMeasureSpec(pageInfo.pageWidth, View.MeasureSpec.EXACTLY)
        val measureHeight = View.MeasureSpec.makeMeasureSpec(pageInfo.pageHeight, View.MeasureSpec.UNSPECIFIED)
        view.measure(measureWidth, measureHeight)
        view.layout(0, 0, pageInfo.pageWidth, view.measuredHeight)

        val scala = scalaDellaPagina(view.measuredHeight, pageInfo.pageHeight)
        if (scala < 1f) {
            // La carta resta fino ai bordi, il contenuto si rimpicciolisce al centro.
            canvas.drawColor(context.getColor(R.color.background_canvas_print))
            canvas.translate(pageInfo.pageWidth * (1f - scala) / 2f, 0f)
            canvas.scale(scala, scala)
        }
        view.draw(canvas)
        pdfDocument.finishPage(page)

        val pdfFile = File(context.cacheDir, "match_report.pdf")
        try {
            return shareIntentFor(context, data, pdfFile) { pdfDocument.writeTo(it) }
        } finally {
            pdfDocument.close()
        }
    }

    /**
     * Quanto rimpicciolire un contenuto alto [altezza] perche' stia nel foglio, che e' uno solo: con le rose lunghe e
     * tanti marcatori la fine del tabellino finiva oltre il bordo e nel PDF non c'era. Mai piu' grande del vero.
     */
    internal fun scalaDellaPagina(
        altezza: Int,
        altezzaDelFoglio: Int,
    ): Float = if (altezza <= altezzaDelFoglio) 1f else altezzaDelFoglio.toFloat() / altezza

    /**
     * Scrive [pdfFile] con [write] e prepara l'Intent di condivisione. Lo stream si chiude
     * sempre; se la scrittura fallisce si restituisce null invece di condividere il file.
     */
    internal fun shareIntentFor(
        context: Context,
        data: MatchReportData,
        pdfFile: File,
        write: (OutputStream) -> Unit,
    ): Intent? {
        try {
            FileOutputStream(pdfFile).use(write)
        } catch (e: IOException) {
            e.printStackTrace()
            return null
        }

        val pdfUri = FileProvider.getUriForFile(context, "${context.packageName}.provider", pdfFile)

        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, pdfUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.report_share_subject, data.team1Name, data.team2Name))
            putExtra(Intent.EXTRA_TEXT, context.getString(R.string.report_share_text, data.team1Name, data.team2Name))
        }
    }

    /**
     * Marcature per giocatore. Contano solo quelle attribuite: [MatchEvent.player] da solo non
     * basta, perche' quando il marcatore manca contiene il nome della squadra. Con [team] solo quelle di un lato.
     */
    internal fun countScorers(
        events: List<MatchEvent>,
        team: Int? = null,
    ): Map<String, Int> {
        val scorers = mutableMapOf<String, Int>()
        events.forEach { event ->
            val delLato = team == null || event.team == team
            if (delLato && event.type == MatchEventType.SCORE && event.playerId != null && event.player != null) {
                scorers[event.player] = (scorers[event.player] ?: 0) + 1
            }
        }
        return scorers
    }

    /**
     * Il contesto con cui si gonfia la pagina: tema dell'app, densita' 160 e carattere al 100%. La
     * pagina A4 e' larga 595 punti e `view.draw` disegna un pixel per punto: con la densita' del
     * telefono (2,6 su un Pixel) 16sp diventavano 42 punti e la pagina conteneva venti caratteri per
     * riga. A densita' 1 un dp e' un punto, i corpi sono quelli della scala (16sp = 16pt), e il
     * carattere ingrandito del telefono non cambia un foglio che si stampa. Il tema e' quello chiaro, sempre:
     * i fogli sono pieni del colore anche se l'app e' scura o in alto contrasto.
     */
    private fun contestoDellaPagina(context: Context): Context {
        val configurazione =
            Configuration(context.resources.configuration).apply {
                densityDpi = DisplayMetrics.DENSITY_MEDIUM
                fontScale = 1f
            }
        return ContextThemeWrapper(context.createConfigurationContext(configurazione), R.style.Theme_ScoreboardEssential).apply {
            theme.applyStyle(R.style.ThemeOverlay_App_Chiaro, true)
        }
    }

    /**
     * Una riga di testo di un gruppo: Inter 400 a 14sp con cifre tabulari.
     * Il colore e' sempre quello dell'inchiostro della carta, mai quello della squadra.
     */
    private fun riga(
        context: Context,
        testo: String,
        colore: Int,
    ): TextView =
        TextView(context).apply {
            text = testo
            setTextAppearance(R.style.TextAppearance_App_BodyMedium)
            setTextColor(colore)
            fontFeatureSettings = CIFRE_TABULARI
        }

    /** I nomi di una squadra, uno per riga; senza nessuno, lo stato vuoto [vuoto] in testo secondario. */
    private fun riempiLaColonna(
        context: Context,
        colonna: LinearLayout,
        nomi: List<String>,
        vuoto: Int = R.string.report_pdf_no_players,
    ) {
        if (nomi.isEmpty()) {
            colonna.addView(riga(context, context.getString(vuoto), context.getColor(R.color.text_secondary_print)))
            return
        }
        nomi.forEach { colonna.addView(riga(context, it, context.getColor(R.color.text_primary_print))) }
    }

    /** I marcatori di un lato: il nome e, in fondo alla riga, quanti gol. */
    private fun riempiIMarcatori(
        context: Context,
        colonna: LinearLayout,
        marcatori: Map<String, Int>,
    ) {
        if (marcatori.isEmpty()) return riempiLaColonna(context, colonna, emptyList(), R.string.report_pdf_no_scorers)
        marcatori.forEach { (nome, gol) ->
            val fila = LinearLayout(context)
            val inchiostro = context.getColor(R.color.text_primary_print)
            fila.addView(riga(context, nome, inchiostro), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            fila.addView(riga(context, gol.toString(), inchiostro).apply { typeface = Typeface.create(typeface, PESO_DEI_GOL, false) })
            colonna.addView(fila)
        }
    }

    /** «Calcio · 1 novembre 2026, 18:00 · 1 h 02 min»: solo quello che si sa. */
    private fun sottotitolo(
        context: Context,
        data: MatchReportData,
    ): String =
        listOfNotNull(
            data.sportId?.let { sportLabel(context, it) },
            data.startedAt?.let {
                DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT, context.resources.configuration.locales[0]).format(Date(it))
            },
            data.elapsedMillis?.let { ChronicleText.duration(context.resources, it) },
        ).joinToString(" · ")

    /** La pagina del report, gia' riempita ma non ancora misurata ne' disegnata. */
    internal fun buildReportView(
        context: Context,
        data: MatchReportData,
        attributesScorer: Boolean,
    ): View {
        val pagina = contestoDellaPagina(context)
        val view = LayoutInflater.from(pagina).inflate(R.layout.pdf_match_report, null)

        view.findViewById<TextView>(R.id.pdf_title).text =
            pagina.getString(R.string.report_pdf_teams, data.team1Name, data.team2Name)
        view.findViewById<TextView>(R.id.pdf_subtitle).apply {
            text = sottotitolo(pagina, data)
            visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        }

        // Il colore con cui si e' giocato riempie il foglio; senza, i predefiniti dei lati. Nome e cifre hanno
        // l'inchiostro che regge su quel colore (TeamInk).
        val cartelli = Cartelli(pagina)
        val colore1 = data.team1Color ?: pagina.getColor(R.color.team_side_1)
        val colore2 = data.team2Color ?: pagina.getColor(R.color.team_side_2)
        val fogli = view.findViewById<FogliInMostra>(R.id.pdf_fogli)
        fogli.mostra(
            fogli.faccia(1, data.team1Score.toString(), cartelli, colore1),
            fogli.faccia(2, data.team2Score.toString(), cartelli, colore2),
        )

        fun lato(
            numero: Int,
            nome: String,
            colore: Int,
            nomeSulFoglio: Int,
            titoli: List<Int>,
        ) {
            view.findViewById<TextView>(nomeSulFoglio).apply {
                text = nome
                setTextColor(cartelli.inchiostroDelTesto(colore))
            }
            titoli.forEach { id ->
                view.findViewById<TextView>(id).apply {
                    text = nome
                    val barra = cartelli.barra(colore, numero)
                    barra.setBounds(0, 0, resources.getDimensionPixelSize(R.dimen.space_4), resources.getDimensionPixelSize(R.dimen.space_24))
                    setCompoundDrawables(barra, null, null, null)
                }
            }
        }
        lato(1, data.team1Name, colore1, R.id.pdf_team1_name, listOf(R.id.pdf_team1_players_title, R.id.pdf_team1_scorers_title))
        lato(2, data.team2Name, colore2, R.id.pdf_team2_name, listOf(R.id.pdf_team2_players_title, R.id.pdf_team2_scorers_title))

        if (!attributesScorer) {
            listOf(R.id.pdf_formations_title, R.id.pdf_formations, R.id.pdf_scorers_title, R.id.pdf_scorers)
                .forEach { view.findViewById<View>(it).visibility = View.GONE }
            return view
        }

        riempiLaColonna(pagina, view.findViewById(R.id.pdf_team1_players_list), data.team1Players.map { it.player.playerName })
        riempiLaColonna(pagina, view.findViewById(R.id.pdf_team2_players_list), data.team2Players.map { it.player.playerName })
        riempiIMarcatori(pagina, view.findViewById(R.id.pdf_team1_scorers_list), countScorers(data.matchEvents, team = 1))
        riempiIMarcatori(pagina, view.findViewById(R.id.pdf_team2_scorers_list), countScorers(data.matchEvents, team = 2))
        return view
    }

    private const val CIFRE_TABULARI = "tnum"
    private const val PESO_DEI_GOL = 600
}
