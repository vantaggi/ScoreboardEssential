package it.vantaggi.scoreboardessential

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import it.vantaggi.scoreboardessential.cartelli.FondoDelFoglio
import it.vantaggi.scoreboardessential.core.LoggedEvent
import it.vantaggi.scoreboardessential.core.MatchLogCodec
import it.vantaggi.scoreboardessential.core.ScoringEvent
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.core.TeamInk
import it.vantaggi.scoreboardessential.database.Match
import it.vantaggi.scoreboardessential.database.MatchWithTeams
import it.vantaggi.scoreboardessential.database.Team
import it.vantaggi.scoreboardessential.repository.MatchRepository
import it.vantaggi.scoreboardessential.ui.MatchHistoryUiState
import it.vantaggi.scoreboardessential.ui.MatchHistoryViewModel
import it.vantaggi.scoreboardessential.ui.RigaDeiSet
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * La cronologia: i colori con cui si e' giocato, chi ha vinto, sport e durata, la riga dei set.
 */
@RunWith(AndroidJUnit4::class)
class StoricoDelContornoTest {
    private val base: Context get() = ApplicationProvider.getApplicationContext()
    private val tema: Context get() = ContextThemeWrapper(base, R.style.Theme_ScoreboardEssential)

    private val bluNotte = 0xFF1A237E.toInt()
    private val giallo = 0xFFFFD600.toInt()
    private val fine = 1_790_193_000_000L

    private fun punti(
        lato: Int,
        quanti: Int,
    ) = List(quanti) { LoggedEvent(ScoringEvent.Point(side = lato)) }

    private fun partita(
        sport: String,
        punteggio: Pair<Int, Int>,
        registro: List<LoggedEvent> = emptyList(),
        minuti: Long? = null,
    ) = Match(
        team1Id = 1,
        team2Id = 2,
        team1Score = punteggio.first,
        team2Score = punteggio.second,
        timestamp = fine,
        sportId = sport,
        eventLog = MatchLogCodec.encode(registro),
        startedAt = minuti?.let { fine - it * 60_000L },
    )

    private fun scheda(
        match: Match,
        giocatori: String = "",
    ): Pair<MatchHistoryAdapter.MatchViewHolder, View> {
        val vista = LayoutInflater.from(tema).inflate(R.layout.match_item, FrameLayout(tema), false)
        val riga = MatchHistoryAdapter.MatchViewHolder(vista, {}, {}, {})
        val squadre =
            MatchWithTeams(
                match,
                Team(id = 1, name = "Blu", color = bluNotte, logoUri = null),
                Team(id = 2, name = "Gialli", color = giallo, logoUri = null),
                emptyList(),
            )
        riga.bind(MatchHistoryUiState(squadre, giocatori, RigaDeiSet.of(match), gameInterrotti = RigaDeiSet.gameInterrotti(match)))
        return riga to vista
    }

    private fun testo(
        vista: View,
        id: Int,
    ) = vista.findViewById<TextView>(id)

    // Prima i nomi erano sempre giallo e verde: Team.color veniva ignorato. Ora il colore sta nel cartellino.
    @Test
    fun `il cartellino di chi ha vinto e' pieno del colore con cui si e' giocato, l'altro e' neutro`() {
        val (_, vista) = scheda(partita(SportRegistry.PADEL, 6 to 4))
        val blu = testo(vista, R.id.team1_score_textview)
        assertEquals(bluNotte, (blu.background as FondoDelFoglio).corpo)
        assertEquals(TeamInk.BIANCO, blu.currentTextColor)
        assertNotEquals(giallo, (testo(vista, R.id.team2_score_textview).background as FondoDelFoglio).corpo)

        val (_, gialli) = scheda(partita(SportRegistry.PADEL, 4 to 6))
        val giallo2 = testo(gialli, R.id.team2_score_textview)
        assertEquals(giallo, (giallo2.background as FondoDelFoglio).corpo)
        assertEquals(TeamInk.NERO, giallo2.currentTextColor)
    }

    /**
     * Rosso se un padel chiuso a campo scaduto torna 0-0 nello storico, o se chi era avanti risulta vincitore.
     * Le partite gia' salvate hanno solo lo 0-0 e il registro: si leggono da li'. Passa dal ViewModel vero.
     */
    @Test
    fun `il padel interrotto mostra i game e nessun vincitore`() {
        fun nelloStorico(match: Match): Pair<View, Int?> {
            val archivio = mock<MatchRepository>()
            whenever(archivio.allMatches).thenReturn(emptyFlow())
            val stato =
                MatchHistoryViewModel(archivio)
                    .elenco(listOf(MatchWithTeams(match, null, null, emptyList())))
                    .single()
            val vista = LayoutInflater.from(tema).inflate(R.layout.match_item, FrameLayout(tema), false)
            MatchHistoryAdapter.MatchViewHolder(vista, {}, {}, {}).bind(stato)
            return vista to stato.winnerSide
        }

        fun numeri(vista: View) = listOf(R.id.team1_score_textview, R.id.team2_score_textview).map { testo(vista, it).text.toString() }
        val cinqueTre = punti(1, 12) + punti(2, 12) + punti(1, 8)
        val (interrotto, vincitore) = nelloStorico(partita(SportRegistry.PADEL, 0 to 0, cinqueTre + punti(2, 1)))
        assertEquals(listOf("5", "3"), numeri(interrotto))
        assertNull("nessuno ha vinto", vincitore)
        assertEquals(
            "nomi uguali, come in un pari",
            testo(interrotto, R.id.team1_name_textview).currentTextColor,
            testo(interrotto, R.id.team2_name_textview).currentTextColor,
        )

        // Finito, il set si legge dal punteggio salvato, col suo vincitore.
        val (finito, haVinto) = nelloStorico(partita(SportRegistry.PADEL, 6 to 3, cinqueTre + punti(1, 4)))
        assertEquals(listOf("6", "3"), numeri(finito))
        assertEquals(1, haVinto)
        // Senza un game, o senza registro, resta 0-0.
        assertEquals(listOf("0", "0"), numeri(nelloStorico(partita(SportRegistry.PADEL, 0 to 0, punti(1, 2))).first))
        assertEquals(listOf("0", "0"), numeri(nelloStorico(partita(SportRegistry.PADEL, 0 to 0)).first))
        // Il tennis conta i set: 0-0, coi game del set aperto nella riga sotto.
        val (tennis, _) = nelloStorico(partita(SportRegistry.TENNIS, 0 to 0, cinqueTre))
        assertEquals(listOf("0", "0"), numeri(tennis))
        assertEquals("5-3", testo(tennis, R.id.sets_textview).text.toString())
    }

    // Chi ha vinto si legge senza il colore: testo primario e peso 600 il vincitore, secondario lo sconfitto.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun `il nome di chi vince e' piu' forte di quello di chi perde`() {
        val chiaro = base.getColor(R.color.text_primary)
        val grigio = base.getColor(R.color.text_secondary)

        fun nomi(punti: Pair<Int, Int>) =
            scheda(partita(SportRegistry.FOOTBALL, punti)).second.let { v ->
                listOf(R.id.team1_name_textview, R.id.team2_name_textview).map { testo(v, it) }.map {
                    it.currentTextColor to
                        (it.typeface.weight >= 600)
                }
            }
        assertEquals(listOf(chiaro to true, grigio to false), nomi(3 to 1))
        assertEquals(listOf(grigio to false, chiaro to true), nomi(0 to 2))
        assertEquals("nel pari nessuno e' lo sconfitto", 1, nomi(2 to 2).toSet().size)
    }

    // Un 6-4 di padel, un 2-1 di tennis e un 2-1 di calcio erano indistinguibili. Dal passo 5b la data
    // e' il titolo del giorno sopra le schede (GiorniDelloStorico): nella riga resta l'ora.
    @Test
    @Config(qualifiers = "it")
    fun `la riga meta dice sport ora e durata, il giorno sta nel titolo`() {
        val (_, vista) = scheda(partita(SportRegistry.PADEL, 6 to 4, minuti = 47))
        val meta = testo(vista, R.id.timestamp_textview).text.toString()
        assertTrue(meta, Regex("""Padel · \d\d:\d\d · 47 min""").matches(meta))

        val (_, senzaDurata) = scheda(partita(SportRegistry.FOOTBALL, 2 to 1))
        val metaSenza = testo(senzaDurata, R.id.timestamp_textview).text.toString()
        assertTrue(metaSenza, Regex("""Calcio · \d\d:\d\d""").matches(metaSenza))
    }

    /**
     * Visto su emulatore: una partita di calcio di due minuti, ripresa sopra una riga viva del
     * giorno prima, mostrava "12 h 30 min". La card sottraeva l'inizio dalla chiusura, cioe' contava
     * anche il tempo in cui l'app era chiusa; il registro porta invece il tempo di gioco, che
     * l'orologio della partita non fa avanzare mentre nessuno gioca.
     * Nel calcio vale invece il cronometro (MainViewModelTest).
     */
    @Test
    @Config(qualifiers = "it")
    fun `la durata e' il tempo di gioco del registro, non quello fra inizio e chiusura`() {
        val registro =
            listOf(
                LoggedEvent(ScoringEvent.Point(side = 1), 0L),
                LoggedEvent(ScoringEvent.Point(side = 2), 45_000L),
                LoggedEvent(ScoringEvent.Point(side = 1), 100_000L),
            )
        val ripresa = partita(SportRegistry.PADEL, 2 to 1, registro).copy(startedAt = fine - 750 * 60_000L)

        val (_, vista) = scheda(ripresa)

        val meta = testo(vista, R.id.timestamp_textview).text.toString()
        assertTrue(meta, Regex("""Padel · \d\d:\d\d · 2 min""").matches(meta))
    }

    /**
     * L'ora della riga e' quella d'inizio, come nella Cronaca: con la chiusura la stessa partita diceva
     * 19:02 nello storico e 19:01 nella Cronaca (giro di prove del 28-10). Senza inizio resta la chiusura.
     * Rosso se la riga torna a leggere la chiusura.
     */
    @Test
    @Config(qualifiers = "it")
    fun `l'ora della riga e' quella d'inizio come nella Cronaca`() {
        val ora = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        val (_, vista) = scheda(partita(SportRegistry.PADEL, 6 to 4, minuti = 47))
        val meta = testo(vista, R.id.timestamp_textview).text.toString()
        assertTrue(meta, meta.contains(ora.format(java.util.Date(fine - 47 * 60_000L))))

        val (_, senzaInizio) = scheda(partita(SportRegistry.FOOTBALL, 0 to 0))
        val metaSenza = testo(senzaInizio, R.id.timestamp_textview).text.toString()
        assertTrue(metaSenza, metaSenza.contains(ora.format(java.util.Date(fine))))
    }

    @Test
    @Config(qualifiers = "it")
    fun `l'elenco dei giocatori ha l'etichetta nella lingua dell'app`() {
        val (_, vista) = scheda(partita(SportRegistry.FOOTBALL, 2 to 1), "Mario, Luca")
        assertEquals("Giocatori: Mario, Luca", testo(vista, R.id.players_textview).text.toString())
    }

    // La riga dei set si rigioca dal registro con le regole del tennis: tre set, tutti 6-0.
    @Test
    fun `il tennis mostra i set chiusi dal motore`() {
        val registro = punti(1, 24) + punti(2, 24) + punti(1, 24)
        val match = partita(SportRegistry.TENNIS, 2 to 1, registro)

        assertEquals("6-0 · 0-6 · 6-0", RigaDeiSet.of(match))
        val (_, vista) = scheda(match)
        assertEquals("6-0 · 0-6 · 6-0", testo(vista, R.id.sets_textview).text.toString())
    }

    // Una partita interrotta non perde il set in corso.
    @Test
    fun `il set in corso conta come un set in piu`() {
        val registro = punti(1, 24) + punti(2, 4)
        assertEquals("6-0 · 0-1", RigaDeiSet.of(partita(SportRegistry.TENNIS, 1 to 0, registro)))
    }

    /** I set sono della partita, non dello sport. Rosso se la riga legge la configurazione del padel, che e' a set unico. */
    @Test
    fun `un padel col super tie-break mostra i due set e i punti del super`() {
        val registro = punti(1, 24) + punti(2, 24) + punti(1, 8) + punti(2, 7) + punti(1, 2)
        val partita = partita(SportRegistry.PADEL, 2 to 1, registro).copy(setFormat = "BEST_OF_3_SUPER")
        assertEquals("6-0 · 0-6 · 10-7", RigaDeiSet.of(partita))
        // Interrotta al terzo set non inventa un vincitore del super: restano i due set giocati.
        val interrotta = partita.copy(team2Score = 1, team1Score = 1, eventLog = MatchLogCodec.encode(registro.dropLast(2)))
        assertEquals("6-0 · 0-6", RigaDeiSet.of(interrotta))
    }

    // Subito dopo la chiusura di un set il successivo e' 0-0 anche con qualche punto giocato: non e' un set.
    @Test
    fun `un set in corso senza game non entra nella riga`() {
        val registro = punti(1, 24) + punti(2, 2)
        assertEquals("6-0", RigaDeiSet.of(partita(SportRegistry.TENNIS, 1 to 0, registro)))
    }

    @Test
    fun `dove non c'e' niente da aggiungere la riga dei set manca`() {
        assertNull("calcio", RigaDeiSet.of(partita(SportRegistry.FOOTBALL, 2 to 1, punti(1, 2) + punti(2, 1))))
        assertNull("padel a set unico: il punteggio e' quel set", RigaDeiSet.of(partita(SportRegistry.PADEL, 6 to 0, punti(1, 24))))
        assertNull("tennis senza registro", RigaDeiSet.of(partita(SportRegistry.TENNIS, 2 to 1)))
    }

    // Nel padel la riga dice la regola, nel calcio non c'e' riga.
    @Test
    @Config(qualifiers = "it")
    fun `il padel senza set dice la regola e il calcio niente`() {
        val (_, padel) = scheda(partita(SportRegistry.PADEL, 6 to 4))
        assertEquals(View.VISIBLE, testo(padel, R.id.sets_textview).visibility)
        assertEquals("Set unico · punto secco sul 40–40 · tie-break a\u00A07", testo(padel, R.id.sets_textview).text.toString())

        val (_, calcio) = scheda(partita(SportRegistry.FOOTBALL, 2 to 1))
        assertEquals(View.GONE, testo(calcio, R.id.sets_textview).visibility)
    }
}
