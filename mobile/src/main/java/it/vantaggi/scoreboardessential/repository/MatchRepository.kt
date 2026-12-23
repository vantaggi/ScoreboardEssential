package it.vantaggi.scoreboardessential.repository

import android.content.Context
import android.content.SharedPreferences
import it.vantaggi.scoreboardessential.BuildConfig
import it.vantaggi.scoreboardessential.core.ExportResult
import it.vantaggi.scoreboardessential.core.MatchLogCodec
import it.vantaggi.scoreboardessential.core.ScoringEvent
import it.vantaggi.scoreboardessential.database.Match
import it.vantaggi.scoreboardessential.database.MatchDao
import it.vantaggi.scoreboardessential.database.MatchWithTeams
import it.vantaggi.scoreboardessential.database.PadelEliteLink
import it.vantaggi.scoreboardessential.database.PadelEliteLinkDao
import it.vantaggi.scoreboardessential.utils.MatchExportUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import java.time.ZoneId

class MatchRepository(
    private val matchDao: MatchDao,
    private val context: Context,
    private val colorRepository: ColorRepository,
    /** I collegamenti ai giocatori di Padel Elite (R-1); senza, l'invio non porta nessun `padelPlayerId`. */
    private val padelLinkDao: PadelEliteLinkDao? = null,
) {
    companion object {
        private const val PREFS_NAME = "it.vantaggi.scoreboardessential.PREFERENCES"
        private const val KEY_TEAM1_COLOR = "team1_color"
        private const val KEY_TEAM2_COLOR = "team2_color"
    }

    private val sharedPreferences: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _team1Color =
        MutableStateFlow(colorRepository.getTeam1DefaultColor())
    val team1Color: StateFlow<Int> = _team1Color

    private val _team2Color =
        MutableStateFlow(colorRepository.getTeam2DefaultColor())
    val team2Color: StateFlow<Int> = _team2Color

    private val preferenceChangeListener =
        SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            when (key) {
                KEY_TEAM1_COLOR -> {
                    _team1Color.value =
                        prefs.getInt(
                            key,
                            colorRepository.getTeam1DefaultColor(),
                        )
                }

                KEY_TEAM2_COLOR -> {
                    _team2Color.value =
                        prefs.getInt(
                            key,
                            colorRepository.getTeam2DefaultColor(),
                        )
                }
            }
        }

    init {
        _team1Color.value =
            sharedPreferences.getInt(
                KEY_TEAM1_COLOR,
                colorRepository.getTeam1DefaultColor(),
            )
        _team2Color.value =
            sharedPreferences.getInt(
                KEY_TEAM2_COLOR,
                colorRepository.getTeam2DefaultColor(),
            )
        sharedPreferences.registerOnSharedPreferenceChangeListener(preferenceChangeListener)
    }

    fun close() {
        sharedPreferences.unregisterOnSharedPreferenceChangeListener(preferenceChangeListener)
    }

    /** Lo storico: le partite chiuse. La partita in corso sta sulla schermata di gioco. */
    val allMatches: Flow<List<MatchWithTeams>> = matchDao.getFinishedMatchesWithTeams()

    /** Cancella una partita chiusa e cio' che aveva contato: formazioni, squadre, presenze e gol dei marcatori. */
    suspend fun deleteMatch(match: Match) {
        val gol =
            MatchLogCodec
                .decode(match.eventLog)
                .orEmpty()
                .mapNotNull { (it.event as? ScoringEvent.Point)?.playerId }
                .groupingBy { it }
                .eachCount()
        matchDao.deleteClosedMatch(match, gol)
    }

    /**
     * L'export di una partita gia' chiusa, dallo storico: registro, ordine di servizio, id e
     * inizio salvati sulla riga, giocatori e lati dalla tabella ponte. Null se la riga non
     * esiste piu' (cancellata da un'altra schermata nel frattempo).
     *
     * Sta qui e non nel ViewModel della partita: lo storico non deve costruirne uno per esportare.
     */
    suspend fun buildSavedExport(
        matchId: Int,
        padelGroupId: String? = null,
    ): ExportResult? = buildSavedExportWithLinks(matchId, padelGroupId)?.result

    /** L'export e i collegamenti del gruppo con cui e' stato costruito (una lettura sola: la firma dell'invio e il file coincidono). */
    class SavedExport(
        val result: ExportResult,
        val links: List<PadelEliteLink>,
    )

    suspend fun buildSavedExportWithLinks(
        matchId: Int,
        padelGroupId: String? = null,
    ): SavedExport? {
        val partita = matchDao.getMatchById(matchId) ?: return null
        val schieramento = matchDao.getMatchLineup(matchId)
        // Il file da condividere resta anonimo (nessun gruppo): i collegamenti sono di UN gruppo, e
        // solo l'invio a quel gruppo li porta, come `padelPlayerId` dei giocatori collegati.
        val legami = padelGroupId?.let { padelLinkDao?.linksOf(it) }.orEmpty()
        val collegati = legami.associate { it.localPlayerId to it.remotePlayerId }
        val esito = MatchExportUtils.savedMatchExport(partita, schieramento, BuildConfig.VERSION_NAME, ZoneId.systemDefault(), collegati)
        return SavedExport(esito, legami)
    }

    /** La partita con questo identificativo e' nello storico, chiusa (non e' ancora la riga viva a meta'). */
    suspend fun isClosedByUuid(matchUuid: String): Boolean = matchDao.getMatchByUuid(matchUuid)?.isActive == false

    /** I collegamenti di un gruppo (id locale -> id della dashboard): li porta anche il file della diretta, come l'invio (R-1). */
    suspend fun padelLinkMap(padelGroupId: String): Map<Int, Int> =
        padelLinkDao?.linksOf(padelGroupId).orEmpty().associate { it.localPlayerId to it.remotePlayerId }

    /** Tutti i collegamenti, e si rinnovano a ogni cambiamento: la card dello storico suggerisce "Invia di nuovo". */
    val padelLinks: Flow<List<PadelEliteLink>>
        get() = padelLinkDao?.observeAll() ?: flowOf(emptyList())

    /**
     * Lo stesso export, trovando la partita dal suo identificativo del file: e' la chiave dell'invio.
     * Null se non c'e'. [padelGroupId] e' il gruppo di destinazione dell'invio (R-1).
     */
    suspend fun buildSavedExportByUuid(
        matchUuid: String,
        padelGroupId: String? = null,
    ): ExportResult? = buildSavedExportByUuidWithLinks(matchUuid, padelGroupId)?.result

    suspend fun buildSavedExportByUuidWithLinks(
        matchUuid: String,
        padelGroupId: String? = null,
    ): SavedExport? = matchDao.getMatchByUuid(matchUuid)?.let { buildSavedExportWithLinks(it.matchId, padelGroupId) }
}
