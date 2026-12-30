package it.vantaggi.scoreboardessential

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import it.vantaggi.scoreboardessential.cartelli.Cartelli
import it.vantaggi.scoreboardessential.core.MatchEngine
import it.vantaggi.scoreboardessential.core.RacketRules
import it.vantaggi.scoreboardessential.core.ScoringEvent
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.core.dettaglioDelLato
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Le immagini del README (vetrina), non un controllo: la colonna di gioco vera, gonfiata col tema
 * dell'app e riempita con i dati finti di una partita di padel giocata dal motore, salvata in
 * `mobile/build/vetrina/`. Gira solo con `VETRINA=1` (`scripts/vetrina.sh`). MainActivity sotto
 * Robolectric non si monta: qui si usano le stesse funzioni che lei chiama per servizio e zone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w411dp-h923dp-xhdpi")
class VetrinaDelTelefonoTest {
    /** `VETRINA_LINGUA=it` (scripts/scheda-play.sh): le immagini del negozio, piu' dense e in una cartella per lingua. */
    private val lingua: String? = System.getenv("VETRINA_LINGUA")
    private val cartella = if (lingua == null) "build/vetrina" else "build/vetrina/$lingua"

    // Nomi finti: nessun giocatore vero nelle immagini pubbliche.
    private val rose = listOf(listOf("Rossi", "Bianchi"), listOf("Verdi", "Neri"))

    private fun gonfia(): View {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val contesto = ContextThemeWrapper(app, R.style.Theme_ScoreboardEssential)
        // Il tema del primo avvio: i cartelli pieni.
        contesto.theme.applyStyle(R.style.ThemeOverlay_App_Chiaro, true)
        val radice = LayoutInflater.from(contesto).inflate(R.layout.content_scoreboard_live, null)
        radice.layoutDirection = View.LAYOUT_DIRECTION_LTR
        return radice
    }

    private fun gioca(
        eventi: List<ScoringEvent>,
        sport: String,
    ) = (SportRegistry.byId(sport) as RacketRules).let { regole ->
        val motore = MatchEngine(regole)
        eventi.forEach { motore.apply(it) }
        regole.display(motore.state)
    }

    private fun game(lato: Int) = List(4) { ScoringEvent.Point(lato) }

    private fun riempi(
        radice: View,
        eventi: List<ScoringEvent>,
        sport: String = SportRegistry.PADEL,
        nomi: List<String> = listOf("ROS/BIA", "VER/NER"),
        rose: List<List<String>> = this.rose,
    ) {
        val c = radice.context
        val d = gioca(eventi, sport)
        radice.findViewById<TextView>(R.id.team1_score_textview).text = d.side1Primary
        radice.findViewById<TextView>(R.id.team2_score_textview).text = d.side2Primary
        mostraGliSlotDelServizio(radice, sportConServizio = true)
        mostraMenoUnoODettaglio(radice, sportASet = true)
        mostraIlServizio(radice, d, nomi[0], nomi[1], rose)
        coloraLeZone(radice)
        listOf(R.id.timer_start_button, R.id.keeper_slot).forEach { radice.findViewById<View>(it).visibility = View.GONE }
        val alServizio = if (d.servingSide == 2) nomi[1] else nomi[0]
        radice.findViewById<TextView>(R.id.match_period_textview).apply {
            visibility = View.VISIBLE
            text = c.getString(R.string.score_period_serving, sportLabel(c, sport), alServizio)
        }
        val aPiuSet = SportRegistry.byId(sport).config.sets > 1
        listOf(R.id.team1_detail_textview to d.side1Secondary, R.id.team2_detail_textview to d.side2Secondary).forEach { (id, testo) ->
            val vista = radice.findViewById<TextView>(id)
            vista.text = testoDelDettaglio(vista, dettaglioDelLato(testo, d.matchOver, aPiuSet), aPiuSet)
        }
        val ultimo = (eventi.lastOrNull() as? ScoringEvent.Point)?.let { nomi[it.side - 1] } ?: nomi[0]
        radice.findViewById<TextView>(R.id.last_action_text).text =
            c.getString(R.string.strip_point, ultimo, "${d.side1Primary}-${d.side2Primary}")
    }

    private fun coloraLeZone(radice: View) {
        val c = radice.context
        val fogli =
            listOf(
                Triple(R.id.team1_foglio, R.id.team1_add_button_card, R.id.team1_plus_icon) to R.color.team_side_1,
                Triple(R.id.team2_foglio, R.id.team2_add_button_card, R.id.team2_plus_icon) to R.color.team_side_2,
            )
        fogli.forEachIndexed { i, (viste, risorsa) ->
            val foglio = radice.findViewById<View>(viste.first)
            val cartelli = Cartelli(foglio.context)
            val colore = ContextCompat.getColor(c, risorsa)
            dipingiIlFoglio(cartelli, foglio, i + 1, colore, perso = false)
            applicaColoreDiSquadra(
                cartelli,
                radice.findViewById<MaterialCardView>(viste.second),
                radice.findViewById<ImageView>(viste.third),
                colore,
            )
        }
        // L'orologio collegato, come in aggiornaIconaOrologio.
        radice.findViewById<ImageView>(R.id.wear_status_icon).apply {
            setImageResource(R.drawable.ic_watch_check)
            imageTintList = ColorStateList.valueOf(ContextCompat.getColor(c, R.color.text_on_watch))
        }
    }

    /** Il calcio: gol, cronometro e portiere al posto di game e servizio. */
    private fun riempiDiCalcio(radice: View) {
        val c = radice.context
        val nomi = if (lingua == "it") listOf("Arancio", "Celesti") else listOf("Oranges", "Blues")
        radice.findViewById<TextView>(R.id.team1_score_textview).text = "3"
        radice.findViewById<TextView>(R.id.team2_score_textview).text = "2"
        radice.findViewById<TextView>(R.id.team1_name_textview).text = nomi[0]
        radice.findViewById<TextView>(R.id.team2_name_textview).text = nomi[1]
        mostraGliSlotDelServizio(radice, sportConServizio = false)
        mostraMenoUnoODettaglio(radice, sportASet = false)
        coloraLeZone(radice)
        // La partita corre: glifo di pausa e tempi in bianco, come fanno gli observer di MainActivity.
        radice.findViewById<MaterialButton>(R.id.timer_start_button).apply {
            text = "32:15"
            setIconResource(R.drawable.ic_pause)
            setTextColor(ContextCompat.getColor(c, R.color.text_on_watch))
        }
        radice.findViewById<TextView>(R.id.keeper_timer_textview).apply {
            text = "03:20"
            setTextColor(ContextCompat.getColor(c, R.color.text_on_watch))
        }
        radice.findViewById<View>(R.id.match_period_textview).visibility = View.INVISIBLE
        radice.findViewById<TextView>(R.id.last_action_text).text = c.getString(R.string.strip_goal_by, nomi[0], "Marco")
    }

    private fun misura(radice: View) {
        val densita = radice.resources.displayMetrics.density
        radice.measure(
            View.MeasureSpec.makeMeasureSpec((411 * densita).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((923 * densita).toInt(), View.MeasureSpec.EXACTLY),
        )
        radice.layout(0, 0, radice.measuredWidth, radice.measuredHeight)
    }

    /** Come MainActivity.dimensionaINumeri: il token piu' largo dello sport sul foglio. */
    private fun dimensionaINumeri(
        radice: View,
        token: List<String>,
    ) {
        val scatola = radice.findViewById<View>(R.id.team1_score_box)
        val uno = radice.findViewById<TextView>(R.id.team1_score_textview)
        val due = radice.findViewById<TextView>(R.id.team2_score_textview)
        val r = radice.resources
        val prova = Paint(uno.paint).apply { textSize = 100f }
        val metriche = prova.fontMetrics
        val disponibile = scatola.width - r.getDimension(R.dimen.space_16)
        val pixel =
            minOf(
                r.getDimension(R.dimen.score_text_max),
                100f * disponibile / token.maxOf { prova.measureText(it) },
                100f * scatola.height / (metriche.descent - metriche.ascent),
            ).coerceAtLeast(r.getDimension(R.dimen.score_text_min))
        listOf(uno, due).forEach {
            it.setTextSize(TypedValue.COMPLEX_UNIT_PX, pixel)
        }
    }

    private fun cattura(
        radice: View,
        nome: String,
        token: List<String> = TOKEN_LARGHI_RACCHETTA,
    ) {
        misura(radice)
        dimensionaINumeri(radice, token)
        misura(radice)
        val immagine = Bitmap.createBitmap(radice.measuredWidth, radice.measuredHeight, Bitmap.Config.ARGB_8888)
        Canvas(immagine).apply {
            drawColor(ContextCompat.getColor(radice.context, R.color.background_watch))
            radice.draw(this)
        }
        val file = File("$cartella/$nome.png")
        file.parentFile!!.mkdirs()
        FileOutputStream(file).use { immagine.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun calcio() {
        assumeTrue("solo con VETRINA=1", System.getenv("VETRINA") == "1")
        lingua?.let { RuntimeEnvironment.setQualifiers("+$it-xxhdpi") }
        val radice = gonfia()
        riempiDiCalcio(radice)
        cattura(radice, "calcio", TOKEN_LARGHI_CALCIO)
    }

    /** Il tennis: un singolare al secondo set, coi vantaggi. */
    @Test
    fun tennis() {
        assumeTrue("solo con VETRINA=1", System.getenv("VETRINA") == "1")
        lingua?.let { RuntimeEnvironment.setQualifiers("+$it-xxhdpi") }
        val primoSet = List(4) { game(1) + game(2) }.flatten() + game(1) + game(1)
        val secondoSet = game(2) + game(1) + game(2)
        val punti = listOf(1, 2, 1, 2, 2).map { ScoringEvent.Point(it) }
        val radice = gonfia()
        riempi(radice, primoSet + secondoSet + punti, SportRegistry.TENNIS, listOf("Anna", "Elena"), emptyList())
        cattura(radice, "tennis")
    }

    /** L'icona del negozio: i due strati dell'icona dell'app, ritagliati ai 72dp visibili. La maschera la mette Google. */
    @Test
    fun icona() {
        assumeTrue("solo con VETRINA=1", System.getenv("VETRINA") == "1")
        val c = ApplicationProvider.getApplicationContext<Context>()
        val immagine = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val tela = Canvas(immagine)
        listOf(R.drawable.ic_launcher_background_vs, R.drawable.ic_launcher_foreground_vs).forEach {
            ContextCompat.getDrawable(c, it)!!.apply {
                setBounds(-128, -128, 640, 640)
                draw(tela)
            }
        }
        val file = File("$cartella/icona.png")
        file.parentFile!!.mkdirs()
        FileOutputStream(file).use { immagine.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun partita() {
        assumeTrue("solo con VETRINA=1", System.getenv("VETRINA") == "1")
        lingua?.let { RuntimeEnvironment.setQualifiers("+$it-xxhdpi") }
        val p1 = ScoringEvent.Point(1)
        val p2 = ScoringEvent.Point(2)
        val base = game(1) + game(2) + game(1) + game(2) + game(1)
        val copertina = gonfia()
        riempi(copertina, base + listOf(p2, p1, p1))
        cattura(copertina, "telefono-copertina")
        val giro = listOf(p1, p2, p1, p1, p2, p2, p1, p1)
        var eventi = base
        for (i in 0..giro.size) {
            if (i > 0) eventi = eventi + giro[i - 1]
            val radice = gonfia()
            riempi(radice, eventi)
            cattura(radice, "telefono-teaser-%02d".format(i))
        }
    }
}
