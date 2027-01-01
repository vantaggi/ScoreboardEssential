package it.vantaggi.scoreboardessential.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import it.vantaggi.scoreboardessential.core.MatchPlayer
import kotlinx.coroutines.flow.Flow

/** L'ultimo id di squadra a cui puntano le partite salvate prima che le squadre si scrivessero. */
private const val ULTIMO_ID_SENZA_RIGA = 2

@Dao
interface MatchDao {
    @Query("SELECT * FROM matches WHERE matchId = :matchId")
    suspend fun getMatchById(matchId: Int): Match?

    /** La partita col suo identificativo del file (`matchId` del formato 2): chiave dell'invio a Padel Elite. */
    @Query("SELECT * FROM matches WHERE matchUuid = :matchUuid LIMIT 1")
    suspend fun getMatchByUuid(matchUuid: String): Match?

    /** Una partita con le sue squadre, per la Cronaca: nomi e colori con cui si e' giocato. */
    @Transaction
    @Query("SELECT * FROM matches WHERE matchId = :matchId")
    suspend fun getMatchWithTeams(matchId: Int): MatchWithTeams?

    /**
     * I giocatori di una partita CON IL LORO LATO, nella forma che l'export si aspetta: di una
     * partita chiusa, e di quella viva per ripristinarne le rose.
     *
     * [MatchWithPlayers] non basta: la relazione attraverso la tabella ponte restituisce le
     * righe dei giocatori e perde `teamNumber`, cioe' proprio il lato. L'ordine e' quello in cui
     * [replaceLineup] le ha scritte, prima il roster 1 e poi il 2, come nell'export dal vivo:
     * ogni riscrittura cancella e reinserisce, quindi i rowid seguono l'ordine delle rose.
     */
    @Query(
        """
        SELECT p.playerId AS localId, p.playerName AS name, cr.teamNumber AS side
        FROM MatchPlayerCrossRef cr
        INNER JOIN players p ON p.playerId = cr.playerId
        WHERE cr.matchId = :matchId
        ORDER BY cr.teamNumber, cr.rowid
    """,
    )
    suspend fun getMatchLineup(matchId: Int): List<MatchPlayer>

    /** Quante partite chiuse ha giocato un giocatore: un indizio per riconoscerlo. */
    @Query(
        """
        SELECT COUNT(*) FROM matches m
        INNER JOIN MatchPlayerCrossRef cr ON cr.matchId = m.matchId
        WHERE cr.playerId = :playerId AND m.isActive = 0
    """,
    )
    suspend fun countClosedMatchesOf(playerId: Int): Int

    /** L'ultima partita chiusa di un giocatore, se ce n'e' una. */
    @Query(
        """
        SELECT m.* FROM matches m
        INNER JOIN MatchPlayerCrossRef cr ON cr.matchId = m.matchId
        WHERE cr.playerId = :playerId AND m.isActive = 0
        ORDER BY m.timestamp DESC
        LIMIT 1
    """,
    )
    suspend fun lastClosedMatchOf(playerId: Int): Match?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(match: Match): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMatchPlayerCrossRef(crossRef: MatchPlayerCrossRef)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMatchPlayerCrossRefs(crossRefs: List<MatchPlayerCrossRef>)

    @Transaction
    @Query("SELECT * FROM matches ORDER BY timestamp DESC")
    fun getAllMatchesWithPlayers(): Flow<List<MatchWithPlayers>>

    /**
     * Lo storico: solo le partite chiuse.
     *
     * Prima c'era anche la riga viva. Cancellarla da li' lasciava il ViewModel della partita con
     * un id che non esisteva piu': ogni punto aggiornava zero righe senza errore, e END MATCH
     * diceva "salvata" per una partita che non c'era.
     */
    @Transaction
    @Query("SELECT * FROM matches WHERE isActive = 0 ORDER BY timestamp DESC")
    fun getFinishedMatchesWithTeams(): Flow<List<MatchWithTeams>>

    @Delete
    suspend fun delete(match: Match)

    /**
     * Cancella la sola riga, per ID e non "quella attiva": l'id lo possiede gia' il ViewModel, e
     * cancellare per condizione significherebbe rileggere quale sia la riga attiva un istante
     * prima di distruggerla. Per buttare via una partita viva c'e' [deleteLiveMatch].
     */
    @Query("DELETE FROM matches WHERE matchId = :matchId")
    suspend fun deleteById(matchId: Int)

    /** Le formazioni di una partita. Non ci sono FK in cascata: chi cancella la riga le cancella. */
    @Query("DELETE FROM MatchPlayerCrossRef WHERE matchId = :matchId")
    suspend fun deleteLineup(matchId: Int)

    /**
     * Butta via una partita viva con le sue formazioni, tutto o niente.
     *
     * La riga viva ha le sue MatchPlayerCrossRef fin dal primo punto (servono a ripristinarne le
     * rose): cancellata la sola riga, restavano orfane.
     */
    @Transaction
    suspend fun deleteLiveMatch(matchId: Int) {
        deleteLineup(matchId)
        deleteById(matchId)
    }

    /** Una presenza in meno a chi era nelle formazioni di [matchId]: il contrario di [incrementAppearances]. */
    @Query(
        """
        UPDATE players SET appearances = appearances - 1
        WHERE appearances > 0 AND playerId IN (SELECT playerId FROM MatchPlayerCrossRef WHERE matchId = :matchId)
    """,
    )
    suspend fun decrementAppearancesOf(matchId: Int)

    /** Toglie [gol] gol a un giocatore, senza scendere sotto zero (i suoi potrebbero essere stati azzerati). */
    @Query("UPDATE players SET goals = MAX(goals - :gol, 0) WHERE playerId = :playerId")
    suspend fun removeGoals(
        playerId: Int,
        gol: Int,
    )

    /** Le righe di squadra di una partita cancellata, se nessun'altra partita le usa. */
    @Query(
        """
        DELETE FROM teams WHERE id IN (:ids)
          AND NOT EXISTS (SELECT 1 FROM matches WHERE team1Id = teams.id OR team2Id = teams.id)
    """,
    )
    suspend fun deleteUnusedTeams(ids: List<Int>)

    /**
     * Cancella una partita dello storico con tutto cio' che la chiusura aveva scritto, tutto o niente.
     *
     * Partite e vittorie si contano dalle partite salvate e calavano da sole; i gol stanno in una colonna del
     * giocatore e restavano: cancellata una partita di prova, la classifica diceva «0 presenze, 3 gol».
     * [golPerGiocatore] viene dal registro della partita.
     */
    @Transaction
    suspend fun deleteClosedMatch(
        match: Match,
        golPerGiocatore: Map<Int, Int>,
    ) {
        golPerGiocatore.forEach { (playerId, gol) -> removeGoals(playerId, gol) }
        decrementAppearancesOf(match.matchId)
        deleteLineup(match.matchId)
        delete(match)
        deleteUnusedTeams(listOf(match.team1Id, match.team2Id))
    }

    /**
     * Riscrive le formazioni di una partita nell'ordine delle rose: prima il roster 1, poi il 2.
     *
     * Cancella e reinserisce invece di aggiungere: un giocatore tolto dalla rosa deve sparire, e
     * i rowid nuovi tengono l'ordine che [getMatchLineup] rilegge.
     */
    @Transaction
    suspend fun replaceLineup(
        matchId: Int,
        team1PlayerIds: List<Int>,
        team2PlayerIds: List<Int>,
    ) {
        deleteLineup(matchId)
        insertMatchPlayerCrossRefs(
            team1PlayerIds.map { MatchPlayerCrossRef(matchId, it, teamNumber = 1) } +
                team2PlayerIds.map { MatchPlayerCrossRef(matchId, it, teamNumber = 2) },
        )
    }

    /**
     * Riscrive formazioni e ordine di servizio della riga viva insieme, tutto o niente: due
     * scritture separate potevano fermarsi a meta' e lasciare rose nuove con l'ordine vecchio,
     * cioe' un primo servente che le rose non contengono.
     */
    @Transaction
    suspend fun replaceLineupAndServeOrder(
        matchId: Int,
        team1PlayerIds: List<Int>,
        team2PlayerIds: List<Int>,
        serveOrder: String,
    ) {
        replaceLineup(matchId, team1PlayerIds, team2PlayerIds)
        updateLiveServeOrder(matchId, serveOrder)
    }

    /**
     * Fa nascere la riga viva con le sue formazioni, tutto o niente; restituisce l'id della riga.
     *
     * Erano due scritture separate: se il processo moriva tra le due, la partita tornava col
     * ripristino ma senza rose.
     */
    @Transaction
    suspend fun insertLiveMatch(
        match: Match,
        team1PlayerIds: List<Int>,
        team2PlayerIds: List<Int>,
    ): Long {
        val id = insert(match)
        replaceLineup(id.toInt(), team1PlayerIds, team2PlayerIds)
        return id
    }

    @Query("SELECT * FROM matches WHERE isActive = 1 LIMIT 1")
    fun getActiveMatch(): Flow<Match?>

    /**
     * La partita in corso, letta una volta sola.
     *
     * `isActive` esisteva gia' ma non veniva MAI messa a 1: nessuna riga la valorizzava, quindi
     * [getActiveMatch] poteva soltanto emettere null e non aveva chiamanti. Da qui diventa il
     * meccanismo che ripristina una partita dopo la morte del processo.
     */
    @Query("SELECT * FROM matches WHERE isActive = 1 ORDER BY timestamp DESC LIMIT 1")
    suspend fun getActiveMatchOnce(): Match?

    /** Aggiorna la riga viva: una scrittura per punto, mirata alle sole colonne che cambiano. */
    @Query(
        """
        UPDATE matches SET team1Score = :team1, team2Score = :team2, eventLog = :eventLog
        WHERE matchId = :matchId
    """,
    )
    suspend fun updateLiveMatch(
        matchId: Int,
        team1: Int,
        team2: Int,
        eventLog: String,
    )

    /** L'inizio della riga viva, quando il primo punto arriva su una riga rimasta senza eventi. */
    @Query("UPDATE matches SET startedAt = :startedAt WHERE matchId = :matchId")
    suspend fun updateLiveStartedAt(
        matchId: Int,
        startedAt: Long,
    )

    /** L'ordine di servizio della riga viva, quando cambia con le rose a registro vuoto. */
    @Query("UPDATE matches SET serveOrder = :serveOrder WHERE matchId = :matchId")
    suspend fun updateLiveServeOrder(
        matchId: Int,
        serveOrder: String,
    )

    /** La regola del 40-40 della riga viva, quando cambia dalle impostazioni a registro vuoto. */
    @Query("UPDATE matches SET deuceRule = :deuceRule WHERE matchId = :matchId")
    suspend fun updateLiveDeuceRule(
        matchId: Int,
        deuceRule: String,
    )

    /** I set della riga viva: cambiano a registro vuoto, e con «Continua al meglio di 3» a set unico finito. */
    @Query("UPDATE matches SET setFormat = :setFormat WHERE matchId = :matchId")
    suspend fun updateLiveSetFormat(
        matchId: Int,
        setFormat: String,
    )

    /** Chiude la partita viva: smette di essere attiva e fissa il risultato finale. */
    @Query(
        """
        UPDATE matches SET isActive = 0, team1Score = :team1, team2Score = :team2,
            eventLog = :eventLog, timestamp = :timestamp, elapsedMillis = :elapsedMillis
        WHERE matchId = :matchId
    """,
    )
    suspend fun finalizeMatch(
        matchId: Int,
        team1: Int,
        team2: Int,
        eventLog: String,
        timestamp: Long,
        elapsedMillis: Long?,
    )

    /**
     * Una presenza in piu' a ciascun giocatore, incrementata nel database.
     *
     * Sta qui e non in [PlayerDao] perche' deve girare nella stessa transazione di [closeMatch].
     * Stessa ragione di [PlayerDao.incrementGoals]: un @Update di riga intera fatto dalla copia
     * tenuta nella rosa riscriveva anche i gol, riportandoli a prima della partita.
     */
    @Query("UPDATE players SET appearances = appearances + 1 WHERE playerId IN (:playerIds)")
    suspend fun incrementAppearances(playerIds: List<Int>)

    @Query("SELECT MAX(id) FROM teams")
    suspend fun maxTeamId(): Int?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTeam(team: Team): Long

    /** Le squadre della partita: le righe di [Team] scritte alla chiusura, coi nomi e i colori di quel momento. */
    @Query("UPDATE matches SET team1Id = :team1Id, team2Id = :team2Id WHERE matchId = :matchId")
    suspend fun updateMatchTeams(
        matchId: Int,
        team1Id: Int,
        team2Id: Int,
    )

    /**
     * Scrive le due squadre di una partita e ne restituisce gli id, sempre oltre [ULTIMO_ID_SENZA_RIGA].
     *
     * Le partite salvate prima puntano tutte a 1 e 2, righe che non sono mai state scritte: lo storico le
     * mostra col predefinito. Con l'id automatico la prima squadra salvata prenderebbe l'1, e il suo nome
     * comparirebbe su tutte le partite vecchie.
     */
    @Transaction
    suspend fun insertMatchTeams(squadre: Pair<Team, Team>): Pair<Int, Int> {
        val base = maxOf(maxTeamId() ?: 0, ULTIMO_ID_SENZA_RIGA)
        insertTeam(squadre.first.copy(id = base + 1))
        insertTeam(squadre.second.copy(id = base + 2))
        return (base + 1) to (base + 2)
    }

    /**
     * Salva una partita finita: la riga, le presenze e le formazioni, tutto o niente.
     *
     * Erano tre scritture separate: se il processo moriva dopo la prima, la partita restava
     * nello storico senza giocatori e [getPlayerWinCounts] non la contava.
     *
     * Con [Match.matchId] diverso da zero chiude quella riga viva invece di inserirne una nuova.
     *
     * [squadre] sono i nomi e i colori con cui si e' giocato: senza, lo storico diceva "Squadra 2" anche
     * per la "Polisportiva Sangiorgese" del tabellone, perche' la partita puntava a righe mai scritte.
     */
    @Transaction
    suspend fun closeMatch(
        match: Match,
        team1PlayerIds: List<Int>,
        team2PlayerIds: List<Int>,
        squadre: Pair<Team, Team>? = null,
    ) {
        val ids = squadre?.let { insertMatchTeams(it) }
        val matchId =
            if (match.matchId != 0) {
                finalizeMatch(
                    match.matchId,
                    match.team1Score,
                    match.team2Score,
                    match.eventLog,
                    match.timestamp,
                    match.elapsedMillis,
                )
                if (ids != null) updateMatchTeams(match.matchId, ids.first, ids.second)
                match.matchId
            } else {
                val riga = if (ids != null) match.copy(team1Id = ids.first, team2Id = ids.second) else match
                insert(riga).toInt()
            }
        incrementAppearances(team1PlayerIds + team2PlayerIds)
        // La riga viva ha gia' le formazioni scritte dal primo punto: si riscrivono con le rose
        // di adesso, senza doppioni e nello stesso ordine.
        replaceLineup(matchId, team1PlayerIds, team2PlayerIds)
    }

    @Query(
        """
        SELECT COUNT(*) FROM matches
        INNER JOIN MatchPlayerCrossRef ON matches.matchId = MatchPlayerCrossRef.matchId
        WHERE MatchPlayerCrossRef.playerId = :playerId AND matches.isActive = 0
    """,
    )
    fun getFinishedMatchesCountForPlayer(playerId: Int): Flow<Int>

    /**
     * Number of matches each player won, derived from their team affiliation
     * ([MatchPlayerCrossRef.teamNumber]) and the final match score. Players on the
     * winning side of a finished match are counted once per match.
     *
     * Solo partite chiuse: la riga viva ha le sue formazioni fin dal primo punto, e un 1-0 in
     * corso contava gia' come vittoria.
     */
    @Query(
        """
        SELECT cr.playerId AS playerId, COUNT(*) AS wins
        FROM MatchPlayerCrossRef cr
        INNER JOIN matches m ON cr.matchId = m.matchId
        WHERE m.isActive = 0
          AND ((cr.teamNumber = 1 AND m.team1Score > m.team2Score)
            OR (cr.teamNumber = 2 AND m.team2Score > m.team1Score))
        GROUP BY cr.playerId
    """,
    )
    fun getPlayerWinCounts(): Flow<List<PlayerWinCount>>

    /**
     * La classifica di uno sport senza marcatori (padel, tennis): per ogni giocatore le partite
     * chiuse giocate e vinte in [sportId], prima chi ne ha vinte di piu', a parita' chi ne ha
     * giocate di meno, poi il nome. Solo letture: nessuna colonna nuova, nessuna migrazione.
     */
    @Query(
        """
        SELECT cr.playerId AS playerId, p.playerName AS playerName, COUNT(*) AS played,
          SUM(CASE WHEN (cr.teamNumber = 1 AND m.team1Score > m.team2Score)
                     OR (cr.teamNumber = 2 AND m.team2Score > m.team1Score) THEN 1 ELSE 0 END) AS won
        FROM MatchPlayerCrossRef cr
        INNER JOIN matches m ON cr.matchId = m.matchId
        INNER JOIN players p ON p.playerId = cr.playerId
        WHERE m.isActive = 0 AND m.sportId = :sportId
        GROUP BY cr.playerId
        ORDER BY won DESC, played ASC, p.playerName COLLATE NOCASE ASC
        LIMIT :limit
    """,
    )
    fun getPlayerRecords(
        sportId: String,
        limit: Int,
    ): Flow<List<PlayerRecord>>

    /**
     * Le partite chiuse di ogni giocatore, giocate e vinte, uno sport per volta. Con questa si
     * separano le statistiche per sport senza sommarle: [Player.appearances] e' un totale unico.
     * Solo letture: nessuna colonna nuova, nessuna migrazione.
     */
    @Query(
        """
        SELECT cr.playerId AS playerId, m.sportId AS sportId, COUNT(*) AS played,
          SUM(CASE WHEN (cr.teamNumber = 1 AND m.team1Score > m.team2Score)
                     OR (cr.teamNumber = 2 AND m.team2Score > m.team1Score) THEN 1 ELSE 0 END) AS won
        FROM MatchPlayerCrossRef cr
        INNER JOIN matches m ON cr.matchId = m.matchId
        WHERE m.isActive = 0
        GROUP BY cr.playerId, m.sportId
    """,
    )
    fun getPlayerSportCounts(): Flow<List<PlayerSportCount>>
}
