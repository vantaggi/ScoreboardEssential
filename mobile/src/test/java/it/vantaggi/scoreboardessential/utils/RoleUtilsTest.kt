package it.vantaggi.scoreboardessential.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import it.vantaggi.scoreboardessential.database.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * I ruoli nella lingua in uso. Rosso se in inglese torna un nome italiano (com'era prima del 23 dicembre 2026), se una
 * sigla italiana cambia o se un ruolo che il database crea non ha il suo testo.
 */
@RunWith(RobolectricTestRunner::class)
class RoleUtilsTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun sigla(nome: String) = RoleUtils.getRoleAbbreviation(context, nome)

    /** I ruoli come li crea il database, letti da li': uno nuovo senza testo fa fallire il test. */
    private fun ruoliDelDatabase(): List<Pair<String, String>> {
        val db =
            androidx.sqlite.db.framework
                .FrameworkSQLiteOpenHelperFactory()
                .create(
                    androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration
                        .builder(context)
                        .callback(
                            object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
                                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                                    db.execSQL("CREATE TABLE roles (roleId INTEGER PRIMARY KEY, name TEXT, category TEXT)")
                                    AppDatabase.populateRoles(db)
                                }

                                override fun onUpgrade(
                                    db: androidx.sqlite.db.SupportSQLiteDatabase,
                                    oldVersion: Int,
                                    newVersion: Int,
                                ) = Unit
                            },
                        ).build(),
                )
        return db.use { aperto ->
            aperto.readableDatabase.query("SELECT name, category FROM roles").use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) }
            }
        }
    }

    @Test
    @Config(qualifiers = "it")
    fun `in italiano le sigle sono quelle di sempre`() {
        val attese =
            mapOf(
                "Portiere" to "POR",
                "Difensore Centrale" to "DC",
                "Terzino Sinistro" to "TS",
                "Terzino Destro" to "TD",
                "Libero" to "LIB",
                "Mediano" to "MED",
                "Centrocampista Centrale" to "CC",
                "Trequartista" to "TRQ",
                "Esterno Sinistro" to "ES",
                "Esterno Destro" to "ED",
                "Ala Sinistra" to "AS",
                "Ala Destra" to "AD",
                "Seconda Punta" to "SP",
                "Centravanti" to "ATT",
            )
        assertEquals(attese, attese.mapValues { sigla(it.key) })
    }

    @Test
    @Config(qualifiers = "en")
    fun `in inglese nessun ruolo e nessuna categoria restano in italiano`() {
        val ruoli = ruoliDelDatabase()
        assertEquals(14, ruoli.size)
        ruoli.forEach { (nome, categoria) ->
            assertNotEquals(nome, RoleUtils.nome(context, nome))
            assertNotEquals(categoria, RoleUtils.categoria(context, categoria))
        }
        assertEquals("Left back", RoleUtils.nome(context, "Terzino Sinistro"))
        assertEquals("GK", sigla("Portiere"))
        // Due ruoli diversi non possono avere la stessa sigla: sulla riga del giocatore c'e' solo quella.
        assertEquals(14, ruoli.map { sigla(it.first) }.toSet().size)
    }

    @Test
    fun `un nome che non e' fra i predefiniti resta com'e' e fa la sigla con le iniziali`() {
        assertEquals("Coach", RoleUtils.nome(context, "Coach"))
        val attese =
            mapOf(
                "Unknown" to "UNK",
                "Portierone" to "POR",
                "A" to "A",
                "Attacking Midfielder" to "AM",
                "Very Long Role Name" to "VLR",
                "lowercase role" to "LR",
                "" to "",
                "   " to "",
                "A  B" to "AB",
                " A B " to "AB",
            )
        assertEquals(attese, attese.mapValues { sigla(it.key) })
    }
}
