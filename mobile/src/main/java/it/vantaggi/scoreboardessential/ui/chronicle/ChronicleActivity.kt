package it.vantaggi.scoreboardessential.ui.chronicle

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.RelativeSizeSpan
import android.text.style.SuperscriptSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.DimenRes
import androidx.annotation.FontRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.isEmpty
import androidx.core.view.isNotEmpty
import androidx.lifecycle.lifecycleScope
import it.vantaggi.scoreboardessential.FunzioniExtra
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.ScoreboardEssentialApplication
import it.vantaggi.scoreboardessential.cartelli.Cartelli
import it.vantaggi.scoreboardessential.core.EtichettaSquadra
import it.vantaggi.scoreboardessential.core.GameStat
import it.vantaggi.scoreboardessential.core.MatchPlayer
import it.vantaggi.scoreboardessential.core.MatchStats
import it.vantaggi.scoreboardessential.core.MatchTimes
import it.vantaggi.scoreboardessential.core.ServeLine
import it.vantaggi.scoreboardessential.core.ServeStats
import it.vantaggi.scoreboardessential.core.TeamInk
import it.vantaggi.scoreboardessential.database.Match
import it.vantaggi.scoreboardessential.database.MatchWithTeams
import it.vantaggi.scoreboardessential.sportLabel
import it.vantaggi.scoreboardessential.ui.EmptyStateView
import it.vantaggi.scoreboardessential.ui.FilaOColonna
import it.vantaggi.scoreboardessential.ui.aggiungiMattonella
import it.vantaggi.scoreboardessential.utils.MatchExportUtils
import it.vantaggi.scoreboardessential.utils.enableEdgeToEdgeConAspetto
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import it.vantaggi.scoreboardessential.shared.R as SharedR

/**
 * La Cronaca di una partita chiusa: la stessa della dashboard di Padel Elite, sui dati del
 * telefono e senza rete (`docs/dashboard/SCOREBOARD_CRONACA_APP.md`, sezione 4).
 *
 * Il calcolo e' tutto in [MatchStats]; qui ci sono solo impaginazione e parole. Si mostra solo
 * cio' che c'e' (revisione dei menu, passo 5): una sezione senza dati sparisce, e se mancano
 * servizio o tempi lo dice una riga in fondo, con il perche' e cosa fare, invece di quattro
 * gruppi che spiegano un'assenza. Una partita salvata senza ordine di servizio o senza tempi non
 * deve sembrare una partita in cui nessuno ha servito o durata zero. L'andamento compare da tre
 * punti in su: prima basta il tabellone. Senza nessun punto resta il tabellone, che lo dice.
 *
 * Schermata di contorno nello stile dei cartelli: tutto sta sulla pagina, senza riquadri; i numeri che
 * contano sono in Anton (tabellone, game, tempi) e il resto in Inter con cifre tabulari. I colori delle
 * squadre sono quelli con cui si e' giocato e stanno solo nella grafica (barre, cartellini, andamento):
 * il lato 2 ha sempre un segno in piu', la barra spezzata o la riga in fondo al cartellino. Solo il
 * servizio, che e' una tabella, ha il fondo del gruppo. Nessun maiuscolo.
 */
class ChronicleActivity : AppCompatActivity() {
    private val cartelli by lazy { Cartelli(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdgeConAspetto()
        setContentView(R.layout.activity_chronicle)
        setSupportActionBar(findViewById(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        // Edge-to-edge: gli insets di sistema diventano padding del contenitore radice, come nello storico.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById<View>(R.id.chronicle_root)) { view, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            windowInsets
        }

        val matchId = intent.getIntExtra(EXTRA_MATCH_ID, NO_MATCH)
        lifecycleScope.launch {
            val dao = (application as ScoreboardEssentialApplication).database.matchDao()
            val riga = dao.getMatchWithTeams(matchId)
            // Rigiocare il registro costa qualche millisecondo anche per una partita lunga: non
            // serve un altro thread.
            val stats = riga?.let { MatchExportUtils.savedEngine(it.match) }?.let { MatchStats.of(it) }
            if (riga == null || stats == null) {
                findViewById<EmptyStateView>(R.id.chronicle_unavailable).apply {
                    visibility = View.VISIBLE
                    actionButton.setOnClickListener { finish() }
                }
                return@launch
            }
            render(riga, dao.getMatchLineup(matchId), stats)
        }
    }

    /** Si torna allo storico da cui si e' arrivati, senza ricrearlo. */
    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    /** La Toolbar tiene il sottotitolo su una riga: col carattere grande data e durata finivano coi puntini. */
    private fun lasciaAndareACapo(barra: Toolbar) {
        barra.children.filterIsInstance<TextView>().filter { it.text == barra.subtitle }.forEach {
            it.isSingleLine = false
            it.maxLines = SUBTITLE_LINES
        }
    }

    private fun render(
        riga: MatchWithTeams,
        lineup: List<MatchPlayer>,
        s: MatchStats,
    ) {
        val teams =
            listOf(
                EtichettaSquadra.mostrato(riga.team1?.name, getString(R.string.label_team_1)),
                EtichettaSquadra.mostrato(riga.team2?.name, getString(R.string.label_team_2)),
            )
        // Il colore con cui si e' giocato; i predefiniti solo se la squadra non c'e' piu'.
        val paints =
            listOf(
                riga.team1?.color ?: color(R.color.team_side_1),
                riga.team2?.color ?: color(R.color.team_side_2),
            )
        supportActionBar?.subtitle = subtitle(riga.match, s)
        lasciaAndareACapo(findViewById(R.id.toolbar))
        findViewById<View>(R.id.chronicle_sections).visibility = View.VISIBLE

        scoreboard(section(R.id.section_scoreboard, R.string.chronicle_section_scoreboard), s, teams, paints)
        if (shown(R.id.section_momentum, FunzioniExtra.attive && s.points.size >= MOMENTUM_MIN_POINTS)) {
            momentum(section(R.id.section_momentum, R.string.chronicle_section_momentum), s, teams, paints)
        }
        if (shown(R.id.section_games, s.games.isNotEmpty())) {
            games(section(R.id.section_games, R.string.chronicle_section_games), s, teams, paints)
        }
        val serveStats = s.serve.takeIf { FunzioniExtra.attive }
        shown(R.id.section_serve, serveStats != null)
        if (serveStats != null) {
            serve(section(R.id.section_serve, R.string.chronicle_section_serve), s, serveStats, teams, paints, riga.match, lineup)
        }
        val timeStats = s.times
        shown(R.id.section_times, timeStats != null)
        if (timeStats != null) times(section(R.id.section_times, R.string.chronicle_section_times), s, timeStats, teams)
        if (shown(R.id.section_moments, FunzioniExtra.attive && s.moments.isNotEmpty())) {
            moments(section(R.id.section_moments, R.string.chronicle_section_moments), s, teams, paints)
        }
        notRecorded(s, riga.match)
    }

    /** Mostra la sezione [id] solo se [present]; la risposta e' [present]. */
    private fun shown(
        id: Int,
        present: Boolean,
    ): Boolean {
        findViewById<View>(id).visibility = if (present) View.VISIBLE else View.GONE
        return present
    }

    /**
     * La riga in fondo per cio' che la partita non ha registrato: servizio e tempi, con il perche' e
     * cosa fare. Senza punti non c'e': lo dice gia' il tabellone, e senza punti non c'e' altro.
     */
    private fun notRecorded(
        s: MatchStats,
        match: Match,
    ) {
        val title = findViewById<TextView>(R.id.chronicle_not_recorded)
        val reason = findViewById<TextView>(R.id.chronicle_not_recorded_reason)
        val singles = MatchStats.isSingles(match.sportId, Match.decodeServeOrder(match.serveOrder))
        // Che cosa manca e il suo perche'.
        val missing = mutableListOf<Pair<Int, Int>>()
        if (FunzioniExtra.attive && s.points.isNotEmpty() && s.serve == null) {
            val why = if (singles) R.string.chronicle_serve_unknown_singles_reason else R.string.chronicle_serve_unknown_reason
            missing += R.string.chronicle_not_recorded_serve to why
        }
        if (s.points.isNotEmpty() && s.times == null) {
            missing += R.string.chronicle_not_recorded_times to R.string.chronicle_times_unknown_reason
        }
        title.visibility = if (missing.isEmpty()) View.GONE else View.VISIBLE
        reason.visibility = title.visibility
        if (missing.isEmpty()) return
        val names = missing.map { getString(it.first) }
        title.text =
            if (names.size == 1) {
                getString(R.string.chronicle_not_recorded_one, names[0])
            } else {
                getString(R.string.chronicle_not_recorded_two, names[0], names[1])
            }
        reason.text = missing.joinToString(" ") { getString(it.second) }
    }

    /** "Padel · 23/09/2026 21:04 · 1 h 12 min": la durata solo se il tabellone l'ha misurata. */
    private fun subtitle(
        match: Match,
        s: MatchStats,
    ): String {
        val date = SimpleDateFormat(DATE_PATTERN, Locale.getDefault()).format(Date(match.startedAt ?: match.timestamp))
        return listOfNotNull(
            sportLabel(this, match.sportId),
            date,
            s.times?.let { ChronicleText.duration(resources, it.totalMs) },
        ).joinToString(" · ")
    }

    private fun section(
        id: Int,
        @StringRes title: Int,
    ): LinearLayout {
        val group = findViewById<View>(id)
        group.findViewById<TextView>(R.id.section_title).setText(title)
        return group.findViewById<LinearLayout>(R.id.section_body).also { it.removeAllViews() }
    }

    // 1. Tabellone: coppie, set con il tie-break in apice, "Interrotta", punti e game. Il titolo non si vede:
    // sotto il nome della pagina il tabellone si riconosce da solo.
    private fun scoreboard(
        body: LinearLayout,
        s: MatchStats,
        teams: List<String>,
        paints: List<Int>,
    ) {
        findViewById<View>(R.id.section_scoreboard).findViewById<View>(R.id.section_title).visibility = View.GONE
        if (s.points.isEmpty()) return empty(body, R.string.chronicle_no_points, R.string.chronicle_no_points_reason)
        // Il set in corso si mostra solo se ha almeno un game: uno 0-0 non racconta niente.
        val columns =
            s.sets.map { it.games to it.tieBreak } +
                listOfNotNull(s.current?.takeIf { it.games.sum() > 0 }?.let { it.games to null })
        // La colonna dei nomi si stringe e va a capo: col testo al 200% un nome lungo («Polisportiva
        // Sangiorgese») allargava la tabella oltre il bordo destro.
        val table =
            TableLayout(this).apply {
                setColumnStretchable(1, true)
                setColumnShrinkable(1, true)
            }
        for (side in 1..2) {
            val lost = s.ended && s.winnerTeam != side
            val row = TableRow(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(
                bar(paints[side - 1], side),
                TableRow.LayoutParams(dimen(R.dimen.cronaca_barra), dimen(R.dimen.cronaca_barra_altezza)),
            )
            // Chi ha perso si legge senza il colore: testo secondario e peso 400; interrotta, nessuno ha perso.
            row.addView(
                text(
                    teams[side - 1],
                    if (lost) R.color.text_secondary else R.color.text_primary,
                    size = NAME_SP,
                    weight = if (lost) WEIGHT_REGULAR else WEIGHT_SEMIBOLD,
                ).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    setPaddingRelative(dimen(R.dimen.space_12), 0, dimen(R.dimen.space_8), 0)
                },
            )
            columns.forEachIndexed { i, (games, tieBreak) ->
                // Il numero pieno e' di chi ha vinto quel set; nel set in corso sono pieni tutti e due.
                val setLost = i < s.sets.size && games[side - 1] < games[2 - side]
                row.addView(
                    digits(
                        setScore(games[side - 1], tieBreak?.get(side - 1)),
                        if (setLost) R.color.text_secondary else R.color.text_primary,
                    ),
                )
            }
            table.addView(row, TableLayout.LayoutParams(MATCH, WRAP).apply { topMargin = if (side == 1) 0 else dimen(R.dimen.space_8) })
        }
        body.addView(table)

        val foot = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        if (!s.ended) {
            foot.addView(
                text(
                    getString(R.string.chronicle_interrupted),
                    R.color.text_secondary,
                    size = CAPTION_SP,
                    weight = WEIGHT_SEMIBOLD,
                ).apply {
                    background = badge()
                    setPaddingRelative(dimen(R.dimen.space_8), dimen(R.dimen.space_4), dimen(R.dimen.space_8), dimen(R.dimen.space_4))
                },
                LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dimen(R.dimen.space_8) },
            )
        }
        foot.addView(
            caption(getString(R.string.chronicle_totals, s.pointsWon[0], s.pointsWon[1], s.gamesWon[0], s.gamesWon[1])),
            LinearLayout.LayoutParams(0, WRAP, 1f),
        )
        body.addView(foot, blockParams(top = dimen(R.dimen.space_12)))
    }

    /**
     * Una cifra del tabellone in Anton. Cresce col carattere fino a [DIGIT_MAX_SCALE]: e' gia' grande, e al 200%
     * cinque set toglierebbero il posto ai nomi.
     */
    private fun digits(
        value: CharSequence,
        @ColorRes ink: Int,
    ): TextView =
        TextView(this).apply {
            setTextAppearance(R.style.TextAppearance_App_Punteggio)
            text = value
            setTextColor(color(ink))
            val scale = resources.configuration.fontScale.coerceAtMost(DIGIT_MAX_SCALE)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.cronaca_cifra) * scale)
            includeFontPadding = false
            minWidth = dimen(R.dimen.space_32)
            setPaddingRelative(dimen(R.dimen.space_8), 0, 0, 0)
        }

    private fun setScore(
        games: Int,
        tieBreak: Int?,
    ): CharSequence {
        if (tieBreak == null) return games.toString()
        return SpannableStringBuilder(games.toString()).apply {
            val start = length
            append(tieBreak.toString())
            setSpan(SuperscriptSpan(), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(RelativeSizeSpan(SUPERSCRIPT_SIZE), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    // 2. Andamento: una domanda sola, chi e' stato avanti nei punti vinti.
    private fun momentum(
        body: LinearLayout,
        s: MatchStats,
        teams: List<String>,
        paints: List<Int>,
    ) {
        val diffs = s.points.map { it.diff }
        val setEnds = s.points.indices.filter { s.points[it].setWon && !s.points[it].matchWon }
        val chart =
            MomentumView(this).apply {
                setData(diffs, setEnds, paints[0], paints[1], teams[0], teams[1])
                contentDescription =
                    getString(
                        R.string.chronicle_momentum_description,
                        teams[0],
                        maxOf(0, diffs.max()),
                        teams[1],
                        maxOf(0, -diffs.min()),
                    )
            }
        body.addView(chart, LinearLayout.LayoutParams(MATCH, WRAP))
        body.addView(caption(getString(R.string.chronicle_momentum_caption)), blockParams(top = dimen(R.dimen.space_4)))
    }

    // 3. Game per game: un cartellino per game nel colore di chi l'ha vinto, in fila e a capo.
    private fun games(
        body: LinearLayout,
        s: MatchStats,
        teams: List<String>,
        paints: List<Int>,
    ) {
        val gap = dimen(R.dimen.space_4)
        // Sette in fila col carattere normale, meno quando e' grande: il cartellino si allarga col suo numero.
        val perRow = (GAMES_PER_ROW / resources.configuration.fontScale.coerceAtLeast(1f)).toInt()
        s.games.groupBy { it.set }.forEach { (set, games) ->
            val closed = set < s.sets.size
            val title = caption(getString(if (closed) R.string.chronicle_set else R.string.chronicle_set_open, set + 1))
            body.addView(title, blockParams(top = if (body.isEmpty()) 0 else dimen(R.dimen.space_16)))
            games.chunked(perRow).forEach { line ->
                val row = LinearLayout(this)
                line.forEachIndexed { i, g ->
                    val cell = gameCell(g, teams, paints, row)
                    (cell.layoutParams as LinearLayout.LayoutParams).marginStart = if (i == 0) 0 else gap
                    row.addView(cell)
                }
                // I posti vuoti dell'ultima fila: i cartellini restano larghi come quelli sopra.
                repeat(perRow - line.size) {
                    row.addView(Space(this), LinearLayout.LayoutParams(0, 0, 1f).apply { marginStart = gap })
                }
                body.addView(row, blockParams(top = gap))
            }
        }
        // La B esiste solo se si sapeva chi serviva.
        val legend = if (s.serve != null) R.string.chronicle_games_legend_breaks else R.string.chronicle_games_legend
        body.addView(caption(getString(legend, teams[0], teams[1])), blockParams(top = dimen(R.dimen.space_8)))
    }

    private fun gameCell(
        g: GameStat,
        teams: List<String>,
        paints: List<Int>,
        row: LinearLayout,
    ): View {
        val isBreak = g.hold == false
        val label =
            if (g.tieBreak) {
                getString(R.string.chronicle_tiebreak_cell, g.score[g.winner - 1], g.score[2 - g.winner])
            } else {
                "${g.gamesAfter[0]}-${g.gamesAfter[1]}"
            }
        val paint = paints[g.winner - 1]
        val ink = TeamInk.on(paint)
        val cell = layoutInflater.inflate(R.layout.item_cronaca_game, row, false)
        cell.background = cartelli.cartellino(paint, g.winner)
        cell.findViewById<TextView>(R.id.game_punteggio).apply {
            text = label
            setTextColor(ink)
        }
        cell.findViewById<TextView>(R.id.game_break).apply {
            visibility = if (isBreak) View.VISIBLE else View.GONE
            setTextColor(ink)
        }
        cell.contentDescription =
            getString(if (isBreak) R.string.chronicle_game_cd_break else R.string.chronicle_game_cd, label, teams[g.winner - 1])
        return cell
    }

    // 4. Servizio.
    private fun serve(
        body: LinearLayout,
        s: MatchStats,
        serve: ServeStats,
        teams: List<String>,
        paints: List<Int>,
        match: Match,
        lineup: List<MatchPlayer>,
    ) {
        body.setBackgroundResource(R.drawable.fondo_mattonella)
        val order = Match.decodeServeOrder(match.serveOrder)
        val names = lineup.associate { it.localId to it.name }
        val table =
            TableLayout(this).apply {
                setColumnStretchable(0, true)
                setColumnShrinkable(0, true)
            }
        val stretta = FilaOColonna.inColonna(body)
        if (!stretta) {
            addTableRow(
                table,
                caption(getString(R.string.chronicle_serve_header_player)),
                caption(getString(R.string.chronicle_serve_header_points)),
                caption(getString(R.string.chronicle_serve_header_games)),
            )
        }

        // Dove tre colonne spezzerebbero i nomi, ogni riga diventa il nome e sotto i suoi due dati, con la parola accanto.
        fun riga(
            nome: View,
            linea: ServeLine,
        ) {
            if (!stretta) return addTableRow(table, *serveLineCells(nome, linea))
            val punti = getString(R.string.chronicle_times_set_line, getString(R.string.chronicle_serve_header_points), puntiVinti(linea))
            val game = getString(R.string.chronicle_times_set_line, getString(R.string.chronicle_serve_header_games), gameTenuti(linea))
            val blocco = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            blocco.addView(nome)
            blocco.addView(caption("$punti\n$game"))
            addRow(body, blocco)
        }
        // Nel singolare non si sa chi serviva come persona: una riga per lato, col nome della squadra.
        serve.bySide.takeIf { serve.byPlayer.isEmpty() }?.forEachIndexed { i, line ->
            riga(withBar(text(teams[i], weight = WEIGHT_MEDIUM), paints[i], i + 1), line)
        }
        // Per coppia, come nella dashboard; dentro la coppia, nell'ordine di servizio. Il lato e'
        // la posizione nell'ordine, la stessa regola con cui MatchStats sa chi serviva.
        serve.byPlayer
            .sortedBy { order.indexOf(it.playerId) % 2 }
            .forEach { p ->
                val side = order.indexOf(p.playerId) % 2 + 1
                val name = names[p.playerId] ?: getString(R.string.chronicle_player_unknown, p.playerId)
                riga(withBar(text(name, weight = WEIGHT_MEDIUM), paints[side - 1], side), p.line)
            }
        if (!stretta) body.addView(table)
        for (side in 1..2) {
            val converted = s.breaks.converted[side - 1]
            val chances = s.breaks.chances[side - 1]
            addRow(body, withBar(text(getString(R.string.chronicle_breaks, teams[side - 1], converted, chances)), paints[side - 1], side))
        }
    }

    private fun serveLineCells(
        label: View,
        line: ServeLine,
    ): Array<View> =
        arrayOf(
            label,
            text(puntiVinti(line), weight = WEIGHT_SEMIBOLD),
            text(gameTenuti(line), weight = WEIGHT_SEMIBOLD),
        )

    private fun puntiVinti(line: ServeLine) = percent(line.won, line.points)

    private fun gameTenuti(line: ServeLine) = getString(R.string.chronicle_out_of, line.held, line.games)

    private fun percent(
        won: Int,
        played: Int,
    ): String =
        if (played == 0) {
            getString(R.string.chronicle_no_value)
        } else {
            getString(R.string.chronicle_percent, (won * PERCENT / played.toDouble()).roundToInt())
        }

    // 5. Tempi.
    private fun times(
        body: LinearLayout,
        s: MatchStats,
        t: MatchTimes,
        teams: List<String>,
    ) {
        val tiles = LinearLayout(this)
        listOf(
            t.totalMs to R.string.chronicle_times_total,
            t.avgGameMs to R.string.chronicle_times_game,
            t.avgPointMs to R.string.chronicle_times_point,
        ).forEach { (ms, label) -> tiles.aggiungiMattonella(ChronicleText.shortDuration(resources, ms), getString(label)) }
        body.addView(tiles, LinearLayout.LayoutParams(MATCH, WRAP))
        // Con un set solo la sua durata e' quella della partita.
        val sets =
            s.sets.zip(t.setDurationsMs) { set, ms ->
                getString(
                    R.string.chronicle_times_set_line,
                    getString(R.string.chronicle_times_set, set.index + 1, set.games[0], set.games[1]),
                    ChronicleText.duration(resources, ms),
                )
            }
        if (sets.size > 1) body.addView(caption(sets.joinToString("\n")), blockParams(top = dimen(R.dimen.space_12)))
        t.longestGame?.let { g ->
            val played = g.score.sum()
            body.addView(
                caption(
                    resources.getQuantityString(
                        R.plurals.chronicle_times_longest,
                        played,
                        ChronicleText.duration(resources, g.durationMs),
                        played,
                        g.set + 1,
                        teams[g.winner - 1],
                        g.gamesAfter[0],
                        g.gamesAfter[1],
                    ),
                ),
                blockParams(top = dimen(R.dimen.space_8)),
            )
        }
    }

    // 6. Momenti chiave: le frasi le scrive ChronicleText dai dati tipizzati.
    private fun moments(
        body: LinearLayout,
        s: MatchStats,
        teams: List<String>,
        paints: List<Int>,
    ) {
        s.moments.forEach { m ->
            val side = ChronicleText.side(m)
            body.addView(
                withBar(text(ChronicleText.moment(resources, m, teams), weight = WEIGHT_MEDIUM), side?.let { paints[it - 1] }, side ?: 1),
                blockParams(top = if (body.isEmpty()) 0 else dimen(R.dimen.space_12)),
            )
        }
    }

    /** Il colore di un lato davanti a una riga, spezzato per il lato 2. */
    private fun bar(
        paint: Int,
        side: Int,
    ): View =
        View(this).apply {
            background = cartelli.barra(paint, side)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    /** La barra sottile davanti al testo; senza colore (un momento di tutti e due) resta lo spazio. */
    private fun withBar(
        label: TextView,
        paint: Int?,
        side: Int,
    ): LinearLayout =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            val mark = paint?.let { bar(it, side) } ?: Space(this@ChronicleActivity)
            addView(
                mark,
                LinearLayout.LayoutParams(dimen(R.dimen.space_4), dimen(R.dimen.space_24)).apply { marginEnd = dimen(R.dimen.space_12) },
            )
            addView(label, LinearLayout.LayoutParams(0, WRAP, 1f))
        }

    /**
     * Lo stato vuoto di una sezione: che cosa manca, e se serve perche' e cosa fare. Il titolo e'
     * una frase senza punto, il motivo la spiegazione in testo secondario.
     */
    private fun empty(
        body: LinearLayout,
        @StringRes title: Int,
        @StringRes reason: Int? = null,
    ) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(text(getString(title), size = NAME_SP, weight = WEIGHT_SEMIBOLD))
        reason?.let { box.addView(text(getString(it), R.color.text_secondary), blockParams(top = dimen(R.dimen.space_4))) }
        body.addView(box, blockParams())
    }

    /** Una riga del gruppo: space_16 ai lati, space_12 sopra e sotto, e la linea sottile rientrata prima di ogni riga tranne la prima. */
    private fun addRow(
        body: LinearLayout,
        content: View,
    ) {
        if (body.isNotEmpty()) body.addView(divider(LinearLayout.LayoutParams(MATCH, dimen(R.dimen.border_width))))
        val row =
            FrameLayout(this).apply {
                setPaddingRelative(dimen(R.dimen.space_16), dimen(R.dimen.space_12), dimen(R.dimen.space_16), dimen(R.dimen.space_12))
                addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
            }
        body.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    /**
     * Una riga di tabella con le stesse misure di [addRow], cosi' le colonne di numeri restano in
     * fila: la prima cella a sinistra, le altre a destra.
     */
    private fun addTableRow(
        table: TableLayout,
        vararg cells: View,
    ) {
        if (table.isNotEmpty()) table.addView(divider(TableLayout.LayoutParams(MATCH, dimen(R.dimen.border_width))))
        val row =
            TableRow(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                cells.forEachIndexed { i, cell ->
                    if (i > 0 && cell is TextView) cell.gravity = Gravity.END
                    cell.setPaddingRelative(
                        dimen(if (i == 0) R.dimen.space_16 else R.dimen.space_12),
                        dimen(R.dimen.space_12),
                        if (i == cells.lastIndex) dimen(R.dimen.space_16) else 0,
                        dimen(R.dimen.space_12),
                    )
                    addView(cell)
                }
            }
        table.addView(row)
    }

    /** `border-subtle` di 1dp rientrata di space_16 (il bordo del testo); non e' letta da TalkBack. */
    private fun divider(params: LinearLayout.LayoutParams): View =
        View(this).apply {
            setBackgroundColor(color(R.color.border_subtle))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            params.marginStart = dimen(R.dimen.space_16)
            layoutParams = params
        }

    /** Il badge: solo bordo e testo, raggio 6, senza sfondo (come i ruoli dei giocatori). */
    private fun badge() =
        GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            setStroke(dimen(R.dimen.border_width), color(R.color.border_strong))
            cornerRadius = resources.getDimension(R.dimen.radius_badge)
        }

    private fun caption(value: CharSequence): TextView = text(value, R.color.text_secondary, size = CAPTION_SP)

    /**
     * Il testo della Cronaca e' Inter con cifre tabulari (`tnum`): i numeri stanno in fila e
     * non ballano. Tre pesi in tutta la schermata: 400, 500 e 600. Mai maiuscolo.
     */
    private fun text(
        value: CharSequence,
        @ColorRes ink: Int = R.color.text_primary,
        size: Float = BODY_SP,
        weight: Int = WEIGHT_REGULAR,
    ): TextView =
        TextView(this).apply {
            text = value
            setTextColor(color(ink))
            textSize = size
            typeface = Typeface.create(font(SharedR.font.inter), weight, false)
            fontFeatureSettings = TABULAR
        }

    /** Il carattere di res/font (modulo shared). Se manca, Typeface.DEFAULT: meglio un testo storto che nessun testo. */
    private fun font(
        @FontRes id: Int,
    ): Typeface = ResourcesCompat.getFont(this, id) ?: Typeface.DEFAULT

    private fun blockParams(top: Int = 0) =
        LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = top
        }

    private fun color(
        @ColorRes id: Int,
    ): Int = ContextCompat.getColor(this, id)

    private fun dimen(
        @DimenRes id: Int,
    ): Int = resources.getDimensionPixelSize(id)

    companion object {
        const val EXTRA_MATCH_ID = "it.vantaggi.scoreboardessential.extra.MATCH_ID"
        private const val NO_MATCH = -1
        private const val DATE_PATTERN = "dd/MM/yyyy HH:mm"
        private const val WEIGHT_REGULAR = 400
        private const val WEIGHT_MEDIUM = 500
        private const val WEIGHT_SEMIBOLD = 600

        // I corpi della scala in sp: didascalia e testo 14, i nomi delle squadre 16.
        private const val CAPTION_SP = 14f
        private const val BODY_SP = 14f
        private const val NAME_SP = 16f
        private const val DIGIT_MAX_SCALE = 1.3f
        private const val GAMES_PER_ROW = 7
        private const val TABULAR = "tnum"
        private const val SUPERSCRIPT_SIZE = 0.4f
        private const val PERCENT = 100
        private const val SUBTITLE_LINES = 3

        // Con meno punti la linea dell'andamento non dice niente che il tabellone non dica gia'.
        private const val MOMENTUM_MIN_POINTS = 3
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        fun intent(
            context: Context,
            matchId: Int,
        ): Intent = Intent(context, ChronicleActivity::class.java).putExtra(EXTRA_MATCH_ID, matchId)
    }
}
