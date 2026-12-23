package it.vantaggi.scoreboardessential.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** [MatchDao.closeMatch]: la riga, le presenze e le formazioni di una partita finita. */
@RunWith(RobolectricTestRunner::class)
class ChiusuraPartitaTest {
    private lateinit var db: AppDatabase
    private lateinit var matchDao: MatchDao
    private lateinit var playerDao: PlayerDao

    @Before
    fun createDb() {
        db =
            Room
                .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        matchDao = db.matchDao()
        playerDao = db.playerDao()
    }

    @After
    fun closeDb() {
        db.close()
    }

    /**
     * La seconda scrittura fallisce, come se il processo morisse dopo la prima. Senza la
     * transazione la partita risultava chiusa, nello storico e senza giocatori.
     */
    @Test
    fun `se una scrittura fallisce la partita resta viva`() =
        runTest {
            val marioId = playerDao.insert(Player(playerName = "Mario", appearances = 2, goals = 5)).toInt()
            val vivaId =
                matchDao
                    .insert(Match(team1Id = 1, team2Id = 2, team1Score = 0, team2Score = 0, timestamp = 0L, isActive = true))
                    .toInt()
            db.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER blocca_presenze BEFORE UPDATE OF appearances ON players
                BEGIN SELECT RAISE(ABORT, 'interrotta'); END
                """,
            )

            val esito =
                runCatching {
                    matchDao.closeMatch(
                        Match(matchId = vivaId, team1Id = 1, team2Id = 2, team1Score = 1, team2Score = 0, timestamp = 10L),
                        team1PlayerIds = listOf(marioId),
                        team2PlayerIds = emptyList(),
                    )
                }

            assertThat(esito.isFailure).isTrue()
            assertThat(matchDao.getActiveMatchOnce()?.matchId).isEqualTo(vivaId)
        }

    /** Le formazioni in tabella per [matchId], nell'ordine di scrittura: (id, lato). */
    private fun formazioni(matchId: Int): List<Pair<Int, Int>> =
        db.openHelper.readableDatabase
            .query("SELECT playerId, teamNumber FROM MatchPlayerCrossRef WHERE matchId = $matchId ORDER BY rowid")
            .use { c -> buildList { while (c.moveToNext()) add(c.getInt(0) to c.getInt(1)) } }

    /**
     * La riga viva arriva a END MATCH con formazioni vecchie: la rosa e' cambiata dopo l'ultima
     * riscrittura. Aggiungendo con IGNORE restava chi era stato tolto, e l'ordine era quello
     * vecchio con i nuovi in coda. La chiusura le riscrive con la rosa finale.
     */
    @Test
    fun `la chiusura riscrive formazioni vecchie con la rosa finale`() =
        runTest {
            val (marco, anna, luca, sara, piero) =
                listOf("Marco", "Anna", "Luca", "Sara", "Piero").map {
                    playerDao.insert(Player(playerName = it, appearances = 0, goals = 0)).toInt()
                }
            val vivaId =
                matchDao
                    .insert(Match(team1Id = 1, team2Id = 2, team1Score = 0, team2Score = 0, timestamp = 0L, isActive = true))
                    .toInt()
            matchDao.replaceLineup(vivaId, listOf(marco, luca), listOf(anna, sara))

            matchDao.closeMatch(
                Match(matchId = vivaId, team1Id = 1, team2Id = 2, team1Score = 1, team2Score = 0, timestamp = 10L),
                team1PlayerIds = listOf(luca, piero),
                team2PlayerIds = listOf(anna, sara),
            )

            assertThat(formazioni(vivaId)).containsExactly(luca to 1, piero to 1, anna to 2, sara to 2).inOrder()
            assertThat(playerDao.getAllPlayers().first().associate { it.player.playerId to it.player.appearances })
                .containsExactly(marco, 0, anna, 1, luca, 1, sara, 1, piero, 1)
        }

    /**
     * La scrittura delle formazioni fallisce, come se il processo morisse dopo l'insert della
     * riga. Senza la transazione restava una riga viva senza rose, e il ripristino la riportava
     * senza giocatori.
     */
    @Test
    fun `se le formazioni non si scrivono non nasce nemmeno la riga viva`() =
        runTest {
            val marioId = playerDao.insert(Player(playerName = "Mario", appearances = 0, goals = 0)).toInt()
            db.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER blocca_formazioni BEFORE INSERT ON MatchPlayerCrossRef
                BEGIN SELECT RAISE(ABORT, 'interrotta'); END
                """,
            )

            val esito =
                runCatching {
                    matchDao.insertLiveMatch(
                        Match(team1Id = 1, team2Id = 2, team1Score = 1, team2Score = 0, timestamp = 0L, isActive = true),
                        team1PlayerIds = listOf(marioId),
                        team2PlayerIds = emptyList(),
                    )
                }

            assertThat(esito.isFailure).isTrue()
            assertThat(matchDao.getActiveMatchOnce()).isNull()
        }

    /**
     * Rose e ordine di servizio della riga viva si riscrivono insieme: se la seconda scrittura
     * fallisce le formazioni non cambiano. Senza la transazione restavano rose nuove con l'ordine
     * vecchio, cioe' un primo servente che le rose non contengono.
     */
    @Test
    fun `se l'ordine di servizio non si scrive le formazioni restano quelle di prima`() =
        runTest {
            val marco = playerDao.insert(Player(playerName = "Marco", appearances = 0, goals = 0)).toInt()
            val luca = playerDao.insert(Player(playerName = "Luca", appearances = 0, goals = 0)).toInt()
            val vivaId =
                matchDao
                    .insert(Match(team1Id = 1, team2Id = 2, team1Score = 0, team2Score = 0, timestamp = 0L, isActive = true))
                    .toInt()
            matchDao.replaceLineup(vivaId, listOf(marco, luca), emptyList())
            db.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER blocca_ordine BEFORE UPDATE OF serveOrder ON matches
                BEGIN SELECT RAISE(ABORT, 'interrotta'); END
                """,
            )

            val esito =
                runCatching {
                    matchDao.replaceLineupAndServeOrder(vivaId, listOf(luca, marco), emptyList(), "$luca,$marco")
                }

            assertThat(esito.isFailure).isTrue()
            assertThat(formazioni(vivaId)).containsExactly(marco to 1, luca to 1).inOrder()
        }

    /**
     * Le squadre si scrivono con la partita: lo storico legge nome e colore dalla riga di [Team]. Prima
     * ogni partita puntava a 1 e 2, righe mai scritte, e la "Polisportiva Sangiorgese" del tabellone
     * tornava "Squadra 2". Rosso se closeMatch ignora le squadre, sulla riga viva come su quella nuova.
     */
    @Test
    fun `la chiusura scrive nomi e colori delle squadre, sulla riga viva e su quella nuova`() =
        runTest {
            val vivaId =
                matchDao
                    .insert(Match(team1Id = 1, team2Id = 2, team1Score = 0, team2Score = 0, timestamp = 0L, isActive = true))
                    .toInt()
            matchDao.closeMatch(
                Match(matchId = vivaId, team1Id = 1, team2Id = 2, team1Score = 2, team2Score = 1, timestamp = 10L),
                team1PlayerIds = emptyList(),
                team2PlayerIds = emptyList(),
                squadre = squadra("TEAM 1", 11) to squadra("Polisportiva Sangiorgese", 22),
            )
            matchDao.closeMatch(
                Match(team1Id = 1, team2Id = 2, team1Score = 0, team2Score = 0, timestamp = 20L),
                team1PlayerIds = emptyList(),
                team2PlayerIds = emptyList(),
                squadre = squadra("VAN/GLO", 33) to squadra("Rossi", 44),
            )

            val storico = matchDao.getFinishedMatchesWithTeams().first().associateBy { it.match.timestamp }
            assertThat(storico.getValue(10L).team2?.name).isEqualTo("Polisportiva Sangiorgese")
            assertThat(storico.getValue(10L).team2?.color).isEqualTo(22)
            assertThat(storico.getValue(10L).team1?.name).isEqualTo("TEAM 1")
            assertThat(storico.getValue(20L).team1?.name).isEqualTo("VAN/GLO")
            assertThat(storico.getValue(20L).team2?.color).isEqualTo(44)
        }

    /**
     * Le partite salvate prima puntano a 1 e 2 senza una riga: devono restare col predefinito. Con l'id
     * automatico la prima squadra scritta prendeva l'1, e il suo nome finiva su tutto lo storico vecchio.
     */
    @Test
    fun `le squadre nuove non danno il loro nome alle partite salvate prima`() =
        runTest {
            matchDao.insert(Match(team1Id = 1, team2Id = 2, team1Score = 3, team2Score = 1, timestamp = 5L))

            matchDao.closeMatch(
                Match(team1Id = 1, team2Id = 2, team1Score = 1, team2Score = 0, timestamp = 10L),
                team1PlayerIds = emptyList(),
                team2PlayerIds = emptyList(),
                squadre = squadra("Rossi", 1) to squadra("Blu", 2),
            )

            val vecchia = matchDao.getFinishedMatchesWithTeams().first().single { it.match.timestamp == 5L }
            assertThat(vecchia.team1).isNull()
            assertThat(vecchia.team2).isNull()
        }

    private fun squadra(
        nome: String,
        colore: Int,
    ) = Team(name = nome, color = colore, logoUri = null)

    /**
     * Rosso se la cancellazione toglie la sola riga: i gol di una partita di prova restavano nella classifica
     * («0 presenze, 3 gol»), e con loro le presenze, le formazioni e le squadre.
     */
    @Test
    fun `cancellare una partita chiusa toglie gol, presenze, formazioni e squadre, e non quelli delle altre`() =
        runTest {
            val mario = playerDao.insert(Player(playerName = "Mario", appearances = 0, goals = 5)).toInt()
            val luca = playerDao.insert(Player(playerName = "Luca", appearances = 0, goals = 1)).toInt()

            suspend fun chiudi(quando: Long): Match {
                val viva =
                    matchDao
                        .insert(Match(team1Id = 1, team2Id = 2, team1Score = 0, team2Score = 0, timestamp = 0L, isActive = true))
                        .toInt()
                matchDao.closeMatch(
                    Match(matchId = viva, team1Id = 1, team2Id = 2, team1Score = 3, team2Score = 0, timestamp = quando),
                    team1PlayerIds = listOf(mario),
                    team2PlayerIds = listOf(luca),
                    squadre = Team(name = "Rossi", color = 0, logoUri = null) to Team(name = "Blu", color = 0, logoUri = null),
                )
                return matchDao.getMatchWithTeams(viva)!!.match
            }
            val daTenere = chiudi(10L)
            val daTogliere = chiudi(20L)

            // Luca ha azzerato i gol dopo la partita: si toglie quel che c'e', mai sotto zero.
            matchDao.deleteClosedMatch(daTogliere, mapOf(mario to 3, luca to 2))

            val giocatori = playerDao.getAllPlayers().first().associate { it.player.playerId to it.player }
            assertThat(giocatori[mario]!!.goals).isEqualTo(2)
            assertThat(giocatori[luca]!!.goals).isEqualTo(0)
            assertThat(giocatori.values.map { it.appearances }).containsExactly(1, 1)
            assertThat(formazioni(daTogliere.matchId)).isEmpty()
            assertThat(formazioni(daTenere.matchId)).hasSize(2)
            assertThat(matchDao.getMatchWithTeams(daTogliere.matchId)).isNull()
            assertThat(matchDao.getMatchWithTeams(daTenere.matchId)!!.team1?.name).isEqualTo("Rossi")
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM teams").use { c ->
                c.moveToFirst()
                assertThat(c.getInt(0)).isEqualTo(2)
            }
        }
}
