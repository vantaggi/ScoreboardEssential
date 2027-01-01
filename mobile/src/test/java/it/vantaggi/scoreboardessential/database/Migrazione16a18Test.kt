package it.vantaggi.scoreboardessential.database

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * Le migrazioni 16 -> 17 -> 18 senza emulatore: un database scritto con lo schema 16 esportato si apre con Room, che
 * confronta lo schema migrato con quello delle classi. Rosso se una colonna manca o ha un altro tipo.
 */
@RunWith(RobolectricTestRunner::class)
class Migrazione16a18Test {
    @Test
    fun `una partita della versione 16 si apre con la 18 e resta com'era`() {
        val contesto = RuntimeEnvironment.getApplication()
        creaLaVersione16()

        val db =
            Room
                .databaseBuilder(contesto, AppDatabase::class.java, NOME)
                .addMigrations(AppDatabase.MIGRATION_16_17, AppDatabase.MIGRATION_17_18)
                .allowMainThreadQueries()
                .build()
        try {
            val partita = runBlocking { db.matchDao().getMatchById(3) }!!
            assertEquals(2, partita.team1Score)
            assertEquals("1|1@0,2@30000", partita.eventLog)
            assertNull(partita.elapsedMillis)
            assertEquals("una partita di prima si e' giocata coi set dello sport", "", partita.setFormat)
        } finally {
            db.close()
        }
    }

    private fun creaLaVersione16() {
        val schema = JSONObject(File(SCHEMA).readText()).getJSONObject("database")
        val apertura =
            object : SupportSQLiteOpenHelper.Callback(16) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val tabelle = schema.getJSONArray("entities")
                    for (i in 0 until tabelle.length()) {
                        val tabella = tabelle.getJSONObject(i)
                        val nome = tabella.getString("tableName")
                        db.execSQL(tabella.getString("createSql").replace(SEGNAPOSTO, nome))
                        val indici = tabella.optJSONArray("indices") ?: continue
                        for (j in 0 until indici.length()) {
                            db.execSQL(indici.getJSONObject(j).getString("createSql").replace(SEGNAPOSTO, nome))
                        }
                    }
                    val altre = schema.getJSONArray("setupQueries")
                    for (i in 0 until altre.length()) db.execSQL(altre.getString(i))
                    db.execSQL(
                        "INSERT INTO matches (matchId, team1Id, team2Id, team1Score, team2Score, timestamp, isActive, eventLog) " +
                            "VALUES (3, 1, 2, 2, 1, 1790190240000, 0, '1|1@0,2@30000')",
                    )
                }

                override fun onUpgrade(
                    db: SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) = Unit
            }
        val configurazione =
            SupportSQLiteOpenHelper.Configuration
                .builder(RuntimeEnvironment.getApplication())
                .name(NOME)
                .callback(apertura)
                .build()
        FrameworkSQLiteOpenHelperFactory().create(configurazione).apply {
            writableDatabase
            close()
        }
    }

    private companion object {
        const val NOME = "migrazione-16-18"
        const val SCHEMA = "schemas/it.vantaggi.scoreboardessential.database.AppDatabase/16.json"
        const val SEGNAPOSTO = "\${TABLE_NAME}"
    }
}
