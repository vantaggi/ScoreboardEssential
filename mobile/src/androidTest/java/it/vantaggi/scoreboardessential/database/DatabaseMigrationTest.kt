package it.vantaggi.scoreboardessential.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/**
 * Validazione delle migrazioni contro gli schemi esportati in `mobile/schemas`.
 *
 * **Perche' e' un test strumentato e non un test unitario.** Ci e' stato per un po', ma
 * `MigrationTestHelper` di Room 2.8 sotto Robolectric apre il database per percorso assoluto
 * mentre il driver e' configurato col nome nudo, e fallisce con `IllegalArgumentException`. La
 * classe restava li' con un `@Ignore` e una spiegazione. Un test che non gira non e' un test:
 * era uno di quelli che rendevano verde una CI senza verificare niente. Qui gira davvero, su un
 * dispositivo o un emulatore.
 *
 * **Cosa verifica, oltre allo schema.** Una migrazione puo' produrre uno schema formalmente
 * giusto e dati sbagliati. Questi test inseriscono righe alla versione di partenza e le
 * rileggono dopo, perche' il difetto che e' costato di piu' in questo progetto era esattamente
 * di quel tipo: i valori di default di Kotlin NON sono default SQL, e lo schema atteso da Room
 * non riportava le clausole `DEFAULT` che la migrazione invece creava. Il risultato sarebbe
 * stato un crash all'avvio, a ogni avvio, su ogni telefono gia' installato.
 *
 * **Limite dichiarato:** l'export degli schemi e' stato acceso quando il database era gia' alla
 * versione 11, quindi la piu' vecchia validabile e' quella. Le migrazioni 6->11 non sono
 * verificabili a posteriori senza inventarsi gli schemi precedenti, e uno schema inventato
 * verificherebbe una supposizione invece che la verita'.
 */
@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
    @get:Rule
    val helper: MigrationTestHelper =
        MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            AppDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory(),
        )

    /** Una partita e un giocatore come li scriveva la versione 11, prima del multi-sport. */
    private fun righeDellaVersione11(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO matches (matchId, team1Id, team2Id, team1Score, team2Score, timestamp, isActive) " +
                "VALUES (1, 10, 20, 3, 1, 1700000000000, 0)",
        )
        db.execSQL(
            "INSERT INTO players (playerId, playerName, appearances, goals) VALUES (7, 'Anna', 5, 2)",
        )
    }

    @Test
    @Throws(IOException::class)
    fun migrazione11a12_aggiunge_sport_e_registro_con_i_default_giusti() {
        helper.createDatabase(TEST_DB, 11).apply {
            righeDellaVersione11(this)
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 12, true, AppDatabase.MIGRATION_11_12)

        // Il backfill E' la clausola DEFAULT: una partita salvata prima del multi-sport diventa
        // calcio con cronologia vuota, cioe' "solo punteggio finale". Se il DEFAULT mancasse,
        // qui si leggerebbe null su una colonna NOT NULL -- o la migrazione sarebbe gia' fallita.
        db.query("SELECT sportId, eventLog, team1Score FROM matches WHERE matchId = 1").use { c ->
            assertTrue("la partita della v11 deve sopravvivere alla migrazione", c.moveToFirst())
            assertEquals("football", c.getString(0))
            assertEquals("", c.getString(1))
            assertEquals(3, c.getInt(2))
        }
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun migrazione12a13_collega_i_giocatori_lasciandoli_scollegati() {
        helper.createDatabase(TEST_DB, 11).apply {
            righeDellaVersione11(this)
            close()
        }
        helper.runMigrationsAndValidate(TEST_DB, 12, true, AppDatabase.MIGRATION_11_12).close()

        val db = helper.runMigrationsAndValidate(TEST_DB, 13, true, AppDatabase.MIGRATION_12_13)

        // La colonna e' nullable SENZA default: null significa "non ancora collegato a Padel
        // Elite", che e' lo stato giusto per ogni giocatore che esisteva prima.
        db.query("SELECT playerName, padelPlayerId FROM players WHERE playerId = 7").use { c ->
            assertTrue("il giocatore della v11 deve sopravvivere", c.moveToFirst())
            assertEquals("Anna", c.getString(0))
            assertTrue("chi esisteva prima non e' collegato a nessuno", c.isNull(1))
        }
        db.close()
    }

    /**
     * La 13 -> 14 aggiunge cio' che serve a esportare dallo storico. Una partita di padel gia'
     * chiusa deve uscirne intatta, registro e lati dei giocatori compresi, con i campi nuovi
     * "non noti": ordine vuoto, inizio e id null. E' il valore che fa mancare i campi dal file
     * invece di inventarli.
     */
    @Test
    @Throws(IOException::class)
    fun migrazione13a14_aggiunge_ordine_inizio_e_id_lasciando_intatta_la_partita() {
        helper.createDatabase(TEST_DB, 13).apply {
            execSQL(
                "INSERT INTO matches (matchId, team1Id, team2Id, team1Score, team2Score, timestamp, isActive, sportId, eventLog) " +
                    "VALUES (2, 1, 2, 0, 0, 1790190240000, 0, 'padel', '1|1@0,2@30000')",
            )
            execSQL("INSERT INTO players (playerId, playerName, appearances, goals) VALUES (7, 'Anna', 5, 2)")
            execSQL("INSERT INTO MatchPlayerCrossRef (matchId, playerId, teamNumber) VALUES (2, 7, 2)")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 14, true, AppDatabase.MIGRATION_13_14)

        db.query("SELECT sportId, eventLog, serveOrder, startedAt, matchUuid FROM matches WHERE matchId = 2").use { c ->
            assertTrue("la partita della v13 deve sopravvivere", c.moveToFirst())
            assertEquals("padel", c.getString(0))
            assertEquals("1|1@0,2@30000", c.getString(1))
            assertEquals("ordine non impostato", "", c.getString(2))
            assertTrue("inizio ignoto", c.isNull(3))
            assertTrue("nessun id", c.isNull(4))
        }
        db.query("SELECT teamNumber FROM MatchPlayerCrossRef WHERE matchId = 2 AND playerId = 7").use { c ->
            assertTrue("il giocatore resta nella partita", c.moveToFirst())
            assertEquals("con il suo lato", 2, c.getInt(0))
        }
        db.close()
    }

    /**
     * R-1: la 14 -> 15 aggiunge la tabella dei collegamenti coi giocatori di Padel Elite e basta.
     * Si prova che i giocatori e le partite di prima restano com'erano (compresa la colonna
     * dismessa `padelPlayerId`, che la migrazione non tocca), che la tabella nasce vuota, che le
     * due unicita' tengono e che cancellare un giocatore locale toglie i suoi collegamenti.
     */
    @Test
    @Throws(IOException::class)
    fun migrazione14a15_crea_la_tabella_dei_collegamenti_senza_toccare_il_resto() {
        helper.createDatabase(TEST_DB, 14).apply {
            execSQL("INSERT INTO players (playerId, playerName, appearances, goals, padelPlayerId) VALUES (7, 'Anna', 5, 2, 42)")
            execSQL("INSERT INTO players (playerId, playerName, appearances, goals) VALUES (8, 'Luca', 1, 0)")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 15, true, AppDatabase.MIGRATION_14_15)

        db.query("SELECT playerName, appearances, goals, padelPlayerId FROM players WHERE playerId = 7").use { c ->
            assertTrue("il giocatore della v14 deve sopravvivere", c.moveToFirst())
            assertEquals("Anna", c.getString(0))
            assertEquals(5, c.getInt(1))
            assertEquals(2, c.getInt(2))
            assertEquals("la colonna dismessa non si tocca", 42, c.getInt(3))
        }
        db.query("SELECT COUNT(*) FROM padel_elite_links").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("nessun collegamento finche' l'utente non ne fa uno", 0, c.getInt(0))
        }

        db.execSQL("INSERT INTO padel_elite_links (localPlayerId, groupId, remotePlayerId, remoteName) VALUES (7, 'g-1', 100, 'Anna R.')")
        // Lo stesso giocatore locale non si collega due volte nello stesso gruppo...
        val dueVolteLocale =
            runCatching {
                db.execSQL("INSERT INTO padel_elite_links (localPlayerId, groupId, remotePlayerId, remoteName) VALUES (7, 'g-1', 101, 'X')")
            }
        assertTrue("(giocatore locale, gruppo) e' unico", dueVolteLocale.isFailure)
        // ...e lo stesso giocatore della dashboard non e' di due giocatori locali.
        val dueVolteRemoto =
            runCatching {
                db.execSQL("INSERT INTO padel_elite_links (localPlayerId, groupId, remotePlayerId, remoteName) VALUES (8, 'g-1', 100, 'X')")
            }
        assertTrue("(gruppo, giocatore della dashboard) e' unico", dueVolteRemoto.isFailure)
        // In un altro gruppo, invece, gli stessi numeri sono un'altra cosa.
        db.execSQL("INSERT INTO padel_elite_links (localPlayerId, groupId, remotePlayerId, remoteName) VALUES (7, 'g-2', 100, 'Anna')")

        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL("DELETE FROM players WHERE playerId = 7")
        db.query("SELECT COUNT(*) FROM padel_elite_links").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("cancellare il giocatore toglie i suoi collegamenti", 0, c.getInt(0))
        }
        db.close()
    }

    /**
     * La 15 -> 16 aggiunge la regola del 40-40 della partita. Una partita di padel gia' chiusa deve
     * uscirne intatta e con la regola vuota, cioe' "quella dello sport": e' il punto secco con cui
     * e' stata davvero giocata, e il registro rigiocato dallo storico deve dare lo stesso punteggio.
     */
    @Test
    @Throws(IOException::class)
    fun migrazione15a16_aggiunge_la_regola_del_40_40_vuota_lasciando_intatta_la_partita() {
        helper.createDatabase(TEST_DB, 15).apply {
            execSQL(
                "INSERT INTO matches (matchId, team1Id, team2Id, team1Score, team2Score, timestamp, isActive, sportId, eventLog, " +
                    "serveOrder, startedAt, matchUuid) " +
                    "VALUES (3, 1, 2, 6, 4, 1790190240000, 0, 'padel', '1|1@0,2@30000', '1,2,3,4', 1790190000000, 'u-3')",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 16, true, AppDatabase.MIGRATION_15_16)

        db.query("SELECT sportId, eventLog, serveOrder, matchUuid, deuceRule FROM matches WHERE matchId = 3").use { c ->
            assertTrue("la partita della v15 deve sopravvivere", c.moveToFirst())
            assertEquals("padel", c.getString(0))
            assertEquals("1|1@0,2@30000", c.getString(1))
            assertEquals("1,2,3,4", c.getString(2))
            assertEquals("u-3", c.getString(3))
            assertEquals("la regola dello sport", "", c.getString(4))
        }
        db.close()
    }

    /** La 16 -> 17 aggiunge il tempo del cronometro: una partita gia' chiusa resta com'era, senza tempo. */
    @Test
    @Throws(IOException::class)
    fun migrazione16a17_aggiunge_il_tempo_del_cronometro_lasciando_intatta_la_partita() {
        helper.createDatabase(TEST_DB, 16).apply {
            execSQL(
                "INSERT INTO matches (matchId, team1Id, team2Id, team1Score, team2Score, timestamp, isActive, sportId, eventLog) " +
                    "VALUES (3, 1, 2, 2, 1, 1790190240000, 0, 'football', '1|1@0,2@30000')",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 17, true, AppDatabase.MIGRATION_16_17)

        db.query("SELECT eventLog, elapsedMillis FROM matches WHERE matchId = 3").use { c ->
            assertTrue("la partita della v16 deve sopravvivere", c.moveToFirst())
            assertEquals("1|1@0,2@30000", c.getString(0))
            assertTrue("nessun tempo salvato", c.isNull(1))
        }
        db.close()
    }

    /** La 17 -> 18 aggiunge i set della partita: una di prima resta "coi set dello sport". */
    @Test
    @Throws(IOException::class)
    fun migrazione17a18_aggiunge_i_set_lasciando_intatta_la_partita() {
        helper.createDatabase(TEST_DB, 17).apply {
            execSQL(
                "INSERT INTO matches (matchId, team1Id, team2Id, team1Score, team2Score, timestamp, isActive, sportId, eventLog) " +
                    "VALUES (3, 1, 2, 6, 4, 1790190240000, 0, 'padel', '1|1@0,2@30000')",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 18, true, AppDatabase.MIGRATION_17_18)

        db.query("SELECT eventLog, setFormat FROM matches WHERE matchId = 3").use { c ->
            assertTrue("la partita della v17 deve sopravvivere", c.moveToFirst())
            assertEquals("1|1@0,2@30000", c.getString(0))
            assertEquals("i set dello sport", "", c.getString(1))
        }
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun laCatena11a18_arriva_in_fondo_in_un_colpo_solo() {
        // E' il percorso che fa davvero un telefono rimasto indietro di tre versioni: Room
        // incatena le migrazioni da solo, e l'ordine in cui le applica non e' garantito da
        // nessun test che le provi una per una.
        helper.createDatabase(TEST_DB, 11).apply {
            righeDellaVersione11(this)
            close()
        }

        val db =
            helper.runMigrationsAndValidate(
                TEST_DB,
                AppDatabase.SCHEMA_VERSION,
                true,
                AppDatabase.MIGRATION_11_12,
                AppDatabase.MIGRATION_12_13,
                AppDatabase.MIGRATION_13_14,
                AppDatabase.MIGRATION_14_15,
                AppDatabase.MIGRATION_15_16,
                AppDatabase.MIGRATION_16_17,
                AppDatabase.MIGRATION_17_18,
            )

        db.query("SELECT sportId, serveOrder, matchUuid FROM matches WHERE matchId = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("football", c.getString(0))
            assertEquals("", c.getString(1))
            assertTrue(c.isNull(2))
        }
        // L'indice deve chiamarsi ESATTAMENTE come quello che Room genera da @Index: un nome
        // diverso fa fallire la validazione all'avvio, a ogni avvio, senza fix remoto possibile.
        val indice = "SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_matches_sportId_timestamp'"
        db.query(indice).use { c ->
            assertTrue("l'indice del multi-sport deve esistere col nome che Room si aspetta", c.moveToFirst())
        }
        db.close()
    }

    companion object {
        private const val TEST_DB = "migration-test"
    }
}
