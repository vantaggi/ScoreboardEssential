package it.vantaggi.scoreboardessential

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.text.TextUtils
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import it.vantaggi.scoreboardessential.core.PresenteDellaDashboard.Collegato
import it.vantaggi.scoreboardessential.core.PresenteDellaDashboard.Ospite
import it.vantaggi.scoreboardessential.core.Risultato
import it.vantaggi.scoreboardessential.core.Serata
import it.vantaggi.scoreboardessential.core.Traduzione
import it.vantaggi.scoreboardessential.database.AppDatabase
import it.vantaggi.scoreboardessential.database.Player
import it.vantaggi.scoreboardessential.padelelite.FonteSerataDashboard
import it.vantaggi.scoreboardessential.padelelite.GironeDellaDashboard
import it.vantaggi.scoreboardessential.padelelite.PadelEliteActivity
import it.vantaggi.scoreboardessential.padelelite.SerataDashboard
import it.vantaggi.scoreboardessential.repository.SerataPrefsStore
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.time.LocalDate

/**
 * La schermata Serata gonfiata davvero: i gruppi che servono, il primario, la sola lettura, e il gruppo
 * "Dalla dashboard" nei suoi stati (con una fonte finta al posto della rete).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "it")
class SerataActivityTest {
    private lateinit var db: AppDatabase
    private val contesto: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun prepara() {
        db =
            Room
                .inMemoryDatabaseBuilder(contesto, AppDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor { it.run() }
                .setTransactionExecutor { it.run() }
                .build()
        val campo = AppDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true }
        campo.set(null, db)
        // Senza accesso: la schermata di sempre, qualunque sia il local.properties di chi lancia i test.
        SerataActivity.fonteDiProva = FonteSerataDashboard { SerataDashboard.Spenta }
    }

    @After
    fun chiudi() {
        SerataActivity.fonteDiProva = null
        AppDatabase::class.java
            .getDeclaredField("instance")
            .apply { isAccessible = true }
            .set(null, null)
        db.close()
    }

    private fun giocatori(vararg nomi: String): List<Int> =
        runBlocking { nomi.map { db.playerDao().insert(Player(playerName = it, appearances = 0, goals = 0)).toInt() } }

    private fun apri(inCorso: Boolean = false) =
        Robolectric
            .buildActivity(
                SerataActivity::class.java,
                Intent(contesto, SerataActivity::class.java).putExtra(SerataActivity.EXTRA_PARTITA_IN_CORSO, inCorso),
            ).setup()

    /** Quante voci mostra una lista: righe della RecyclerView o etichette del gruppo che va a capo. */
    private fun Activity.righe(id: Int): Int =
        when (val lista = findViewById<View>(id)) {
            is RecyclerView -> lista.adapter!!.itemCount
            else -> (lista as ChipGroup).childCount
        }

    @Test
    fun `senza serata c'e' solo la rosa, l'ospite, e il primario spento che dice quanti ne mancano`() {
        giocatori("A", "B")
        val attivita = apri().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(View.GONE, attivita.findViewById<View>(R.id.serata_next_group).visibility)
        assertEquals(View.GONE, attivita.findViewById<View>(R.id.serata_bench_group).visibility)
        assertEquals("due giocatori e Aggiungi un ospite", 3, attivita.righe(R.id.serata_present))
        assertFalse(attivita.findViewById<MaterialButton>(R.id.serata_start_button).isEnabled)
        assertTrue(attivita.findViewById<android.widget.TextView>(R.id.serata_start_hint).text.contains("Ne mancano 4"))
        assertEquals(View.GONE, attivita.findViewById<View>(R.id.serata_close_button).visibility)
    }

    /** Rosso se l'etichetta appena toccata mostra lo stato di prima: l'ascoltatore vecchio rimetteva la spunta. */
    @Test
    fun `l'etichetta di un presente si riempie al tocco e si svuota al secondo`() {
        giocatori("A", "B")
        val attivita = apri().get()
        val looper = shadowOf(android.os.Looper.getMainLooper())
        looper.idle()
        val gruppo = attivita.findViewById<ChipGroup>(R.id.serata_present)

        fun spunte() = (0..1).map { (gruppo.getChildAt(it) as com.google.android.material.chip.Chip).isChecked }
        assertEquals(listOf(false, false), spunte())
        gruppo.getChildAt(0).performClick()
        aspetta { spunte() == listOf(true, false) }
        assertEquals(listOf(true, false), spunte())
        gruppo.getChildAt(1).performClick()
        aspetta { spunte() == listOf(true, true) }
        assertEquals(listOf(true, true), spunte())
        gruppo.getChildAt(0).performClick()
        aspetta { spunte() == listOf(false, true) }
        assertEquals(listOf(false, true), spunte())
    }

    @Test
    fun `con cinque presenti si vedono i due fogli con quattro posti, tre comandi e una panchina`() {
        val ids = giocatori("A", "B", "C", "D", "E")
        SerataPrefsStore(contesto.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)).save(Serata.nuova(ids))
        val attivita = apri().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(View.VISIBLE, attivita.findViewById<View>(R.id.serata_next_group).visibility)
        // I nomi stanno sui due fogli, nell'ordine della prossima partita: nessuno vuoto e nessuno due volte.
        val nomi =
            listOf(R.id.serata_posto0, R.id.serata_posto1, R.id.serata_posto2, R.id.serata_posto3).map {
                attivita
                    .findViewById<View>(it)
                    .findViewById<TextView>(R.id.posto_nome)
                    .text
                    .toString()
            }
        assertEquals(setOf("A", "B", "C", "D"), nomi.toSet())
        assertEquals(
            "senza partite giocate Stesse coppie e' spento",
            listOf(true, false, true),
            listOf(R.id.serata_ruota, R.id.serata_stesse, R.id.serata_lati).map { attivita.findViewById<View>(it).isEnabled },
        )
        assertEquals(1, attivita.righe(R.id.serata_bench))
        assertEquals(View.GONE, attivita.findViewById<View>(R.id.serata_bench_empty).visibility)
        val avvio = attivita.findViewById<MaterialButton>(R.id.serata_start_button)
        assertTrue(avvio.isEnabled)
        assertEquals("Partita 1", attivita.supportActionBar?.title?.toString())
        assertEquals(View.VISIBLE, attivita.findViewById<View>(R.id.serata_close_button).visibility)

        avvio.performClick()
        assertEquals(Activity.RESULT_OK, shadowOf(attivita).resultCode)
        assertTrue(attivita.isFinishing)
    }

    @Test
    fun `con quattro presenti la panchina e' vuota e lo dice`() {
        val ids = giocatori("A", "B", "C", "D")
        SerataPrefsStore(contesto.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)).save(Serata.nuova(ids))
        val attivita = apri().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(View.VISIBLE, attivita.findViewById<View>(R.id.serata_bench_group).visibility)
        assertEquals(View.VISIBLE, attivita.findViewById<View>(R.id.serata_bench_empty).visibility)
        assertEquals(0, attivita.righe(R.id.serata_bench))
    }

    @Test
    fun `alla quarta partita dei quattro dice che e' lo spareggio, quale partita rigioca e com'era finita`() {
        val ids = giocatori("A", "B", "C", "D")
        val memoria = SerataPrefsStore(contesto.getSharedPreferences("app_prefs", Context.MODE_PRIVATE))
        // Prima del giro la riga non c'e'.
        memoria.save(Serata.nuova(ids))
        val prima = apri().get()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, prima.findViewById<View>(R.id.serata_next_reason).visibility)

        val giro =
            listOf(Risultato(6, 2), Risultato(6, 5), Risultato(3, 6))
                .fold(Serata.nuova(ids)) { s, r -> s.consegna().chiudiPartita(risultato = r) }
        memoria.save(giro)
        val attivita = apri().get()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("Partita 4", attivita.supportActionBar?.title?.toString())
        val motivo = attivita.findViewById<TextView>(R.id.serata_next_reason)
        assertEquals(View.VISIBLE, motivo.visibility)
        assertEquals("Spareggio: si rigioca la partita 2, la più combattuta (6-5 in game).", motivo.text.toString())
    }

    @Test
    fun `durante una partita la schermata e' di sola lettura e lo dice in testa`() {
        val ids = giocatori("A", "B", "C", "D")
        SerataPrefsStore(contesto.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)).save(Serata.nuova(ids))
        val attivita = apri(inCorso = true).get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(View.VISIBLE, attivita.findViewById<View>(R.id.serata_readonly_notice).visibility)
        assertFalse(attivita.findViewById<MaterialButton>(R.id.serata_start_button).isEnabled)
        assertEquals(View.GONE, attivita.findViewById<View>(R.id.serata_close_button).visibility)
    }

    // ---- Dalla dashboard ----

    private val giovedi = LocalDate.of(2026, 10, 15)

    /** Una fonte finta che conta le letture. */
    private var letture = 0

    private fun dallaDashboard(risposta: SerataDashboard) {
        SerataActivity.fonteDiProva =
            FonteSerataDashboard {
                letture++
                risposta
            }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun Activity.testo(id: Int) = findViewById<TextView>(id).text.toString()

    /** La riga [posizione] di una lista, dopo averla misurata e disposta come farebbe lo schermo; null se non c'e'. */
    private fun Activity.riga(
        lista: Int,
        posizione: Int,
    ): View? {
        val vista = findViewById<RecyclerView>(lista)
        vista.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY),
        )
        vista.layout(0, 0, 1080, 2000)
        return vista.findViewHolderForAdapterPosition(posizione)?.itemView
    }

    /**
     * Fa girare il looper finche' [condizione] e' vera (al massimo 5 secondi): una lista che cambia calcola le
     * differenze su un altro thread, e il risultato arriva al thread principale dopo.
     */
    private fun aspetta(condizione: () -> Boolean) {
        val limite = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < limite) {
            idle()
            if (condizione()) return
            Thread.sleep(10)
        }
    }

    @Test
    fun `senza accesso o senza gruppo il gruppo della dashboard non c'e'`() {
        giocatori("A")
        val attivita = apri().get()
        idle()
        assertEquals(View.GONE, attivita.findViewById<View>(R.id.serata_dashboard_group).visibility)
    }

    @Test
    fun `mentre legge lo dice, senza proposte`() {
        SerataActivity.fonteDiProva = FonteSerataDashboard { awaitCancellation() }
        val attivita = apri().get()
        idle()

        assertEquals(View.VISIBLE, attivita.findViewById<View>(R.id.serata_dashboard_group).visibility)
        assertEquals("Lettura della serata dalla dashboard in corso.", attivita.testo(R.id.serata_dashboard_status))
        assertEquals(0, attivita.righe(R.id.serata_dashboard_rows))
        assertEquals(View.GONE, attivita.findViewById<View>(R.id.serata_dashboard_action).visibility)
    }

    @Test
    fun `la serata pronta dice giorno, presenti, ospiti e assenti dalla rosa, e propone presenti e gironi`() {
        val ids = giocatori("A", "B", "C", "D", "E", "F", "G", "H")
        val collegati = ids.mapIndexed { i, id -> Collegato(100 + i, "Nome$i", id) }
        dallaDashboard(
            SerataDashboard.Pronta(
                giovedi,
                Traduzione(collegati + Ospite(300, "Zeta"), nonTrovati = 1),
                gironi = listOf(GironeDellaDashboard(Traduzione(collegati.take(4))), GironeDellaDashboard(Traduzione(collegati.drop(4)))),
            ),
        )
        val attivita = apri().get()
        aspetta { attivita.righe(R.id.serata_dashboard_rows) == 3 }

        val stato = attivita.testo(R.id.serata_dashboard_status)
        assertTrue(stato, stato.startsWith("Serata di giovedì 15 ottobre, 9 presenti."))
        assertTrue(stato, stato.contains("1 non collegato entra come ospite."))
        assertTrue(stato, stato.contains("1 non è nella rosa del gruppo e resta fuori."))
        assertEquals("Usa i presenti e due gironi", 3, attivita.righe(R.id.serata_dashboard_rows))
        assertEquals(View.GONE, attivita.findViewById<View>(R.id.serata_dashboard_action).visibility)
        assertEquals(
            "Girone B: Nome4, Nome5, Nome6, Nome7. Tocca per usarlo come presenti",
            attivita.riga(R.id.serata_dashboard_rows, 2)?.contentDescription,
        )
    }

    @Test
    fun `le righe dei gironi vanno a capo per intero, le altre restano a due righe`() {
        val ids = giocatori("A", "B", "C", "D")
        val collegati = ids.mapIndexed { i, id -> Collegato(100 + i, "Nome$i", id) }
        dallaDashboard(SerataDashboard.Pronta(giovedi, Traduzione(collegati), gironi = listOf(GironeDellaDashboard(Traduzione(collegati)))))
        val attivita = apri().get()
        aspetta { attivita.righe(R.id.serata_dashboard_rows) == 2 }

        val presenti = attivita.riga(R.id.serata_dashboard_rows, 0)!!.findViewById<TextView>(R.id.serata_row_title)
        val girone = attivita.riga(R.id.serata_dashboard_rows, 1)!!.findViewById<TextView>(R.id.serata_row_title)
        assertEquals("Girone A: Nome0, Nome1, Nome2, Nome3", girone.text.toString())
        assertEquals("a 360dp e al 200% il girone non si taglia", Int.MAX_VALUE, girone.maxLines)
        assertEquals(null, girone.ellipsize)
        assertEquals(2, presenti.maxLines)
        assertEquals(TextUtils.TruncateAt.END, presenti.ellipsize)
    }

    @Test
    fun `usa i presenti riempie la serata solo al tocco, crea l'ospite e spunta la proposta`() {
        val ids = giocatori("A", "B", "C")
        dallaDashboard(
            SerataDashboard.Pronta(
                giovedi,
                Traduzione(ids.mapIndexed { i, id -> Collegato(100 + i, "x", id) } + Ospite(300, "Zeta")),
            ),
        )
        val attivita = apri().get()
        aspetta { attivita.righe(R.id.serata_dashboard_rows) == 1 }
        val memoria = SerataPrefsStore(contesto.getSharedPreferences("app_prefs", Context.MODE_PRIVATE))
        assertEquals("prima del tocco niente", null, memoria.load())

        attivita.riga(R.id.serata_dashboard_rows, 0)!!.performClick()
        aspetta { attivita.righe(R.id.serata_present) == 5 && attivita.riga(R.id.serata_dashboard_rows, 0)?.isSelected == true }

        val serata = memoria.load()!!
        assertEquals(4, serata.presenti.size)
        assertEquals(ids, serata.presenti.take(3))
        assertTrue("con quattro presenti si puo' cominciare", attivita.findViewById<MaterialButton>(R.id.serata_start_button).isEnabled)
        assertTrue(attivita.riga(R.id.serata_dashboard_rows, 0)!!.isSelected)
        assertEquals("i tre e l'ospite, piu' Aggiungi un ospite", 5, attivita.righe(R.id.serata_present))
    }

    @Test
    fun `il messaggio con Annulla resta otto secondi, non i tre di sistema`() {
        val ids = giocatori("A", "B", "C", "D")
        dallaDashboard(SerataDashboard.Pronta(giovedi, Traduzione(ids.mapIndexed { i, id -> Collegato(100 + i, "x", id) })))
        val attivita = apri().get()
        aspetta { attivita.righe(R.id.serata_dashboard_rows) == 1 }

        attivita.riga(R.id.serata_dashboard_rows, 0)!!.performClick()
        aspetta { attivita.avvisoConAnnulla != null }

        assertEquals("a bordo campo si guarda di sfuggita", 8000, attivita.avvisoConAnnulla!!.duration)
    }

    @Test
    fun `con i gironi salvati Usa i presenti chiede quale girone gioca, e il girone scelto diventa i presenti`() {
        val ids = giocatori("A", "B", "C", "D", "E", "F", "G", "H")
        val collegati = ids.mapIndexed { i, id -> Collegato(100 + i, "Nome$i", id) }
        dallaDashboard(
            SerataDashboard.Pronta(
                giovedi,
                Traduzione(collegati),
                gironi = listOf(GironeDellaDashboard(Traduzione(collegati.take(4))), GironeDellaDashboard(Traduzione(collegati.drop(4)))),
            ),
        )
        val attivita = apri().get()
        aspetta { attivita.righe(R.id.serata_dashboard_rows) == 3 }

        attivita.riga(R.id.serata_dashboard_rows, 0)!!.performClick()
        idle()
        val dialogo = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(dialogo.isShowing)
        // I due gironi e "tutti i presenti": niente e' cambiato finche' non si sceglie.
        assertEquals(3, dialogo.listView.adapter.count)
        val memoria = SerataPrefsStore(contesto.getSharedPreferences("app_prefs", Context.MODE_PRIVATE))
        assertEquals(null, memoria.load())

        // Il girone B, non i primi quattro arrivati.
        dialogo.listView.performItemClick(null, 1, 1)
        aspetta { memoria.load() != null }
        assertEquals(ids.drop(4), memoria.load()!!.presenti)
    }

    @Test
    fun `nessuna serata configurata e nessun presente lo dicono, senza proposte`() {
        dallaDashboard(SerataDashboard.NonConfigurata)
        val senzaSerata = apri().get()
        idle()
        assertEquals("Il gruppo non ha una serata configurata nella dashboard.", senzaSerata.testo(R.id.serata_dashboard_status))
        assertEquals(0, senzaSerata.righe(R.id.serata_dashboard_rows))

        dallaDashboard(SerataDashboard.Pronta(giovedi, Traduzione(emptyList())))
        val senzaPresenti = apri().get()
        idle()
        assertEquals("Serata di giovedì 15 ottobre. Nessun presente confermato.", senzaPresenti.testo(R.id.serata_dashboard_status))
        assertEquals(0, senzaPresenti.righe(R.id.serata_dashboard_rows))
    }

    @Test
    fun `i gironi di un'altra serata si ignorano e lo dice`() {
        val (a) = giocatori("A")
        dallaDashboard(SerataDashboard.Pronta(giovedi, Traduzione(listOf(Collegato(1, "A", a))), gironiDiUnAltraSerata = true))
        val attivita = apri().get()
        aspetta { attivita.righe(R.id.serata_dashboard_rows) == 1 }

        assertTrue(attivita.testo(R.id.serata_dashboard_status).endsWith("I gironi salvati sono di una serata diversa e non si usano."))
        assertEquals("solo Usa i presenti", 1, attivita.righe(R.id.serata_dashboard_rows))
    }

    @Test
    fun `un errore di rete offre Riprova, che rilegge`() {
        dallaDashboard(SerataDashboard.Errore)
        val attivita = apri().get()
        idle()
        val prima = letture

        assertEquals("La dashboard non risponde. Controlla la connessione.", attivita.testo(R.id.serata_dashboard_status))
        val comando = attivita.findViewById<MaterialButton>(R.id.serata_dashboard_action)
        assertEquals(View.VISIBLE, comando.visibility)
        assertEquals("Riprova", comando.text.toString())

        comando.performClick()
        idle()
        assertEquals(prima + 1, letture)
    }

    @Test
    fun `la sessione scaduta offre Accedi, che apre Padel Elite`() {
        dallaDashboard(SerataDashboard.AccessoScaduto)
        val attivita = apri().get()
        idle()

        assertTrue(attivita.testo(R.id.serata_dashboard_status).startsWith("Accesso a Padel Elite scaduto."))
        val comando = attivita.findViewById<MaterialButton>(R.id.serata_dashboard_action)
        assertEquals("Accedi", comando.text.toString())
        comando.performClick()
        assertEquals(PadelEliteActivity::class.java.name, shadowOf(attivita).nextStartedActivity.component?.className)
    }

    @Test
    fun `durante una partita le proposte ci sono ma sono spente`() {
        val ids = giocatori("A", "B", "C", "D")
        SerataPrefsStore(contesto.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)).save(Serata.nuova(ids))
        dallaDashboard(SerataDashboard.Pronta(giovedi, Traduzione(ids.map { Collegato(it, "x", it) })))
        val attivita = apri(inCorso = true).get()
        aspetta { attivita.righe(R.id.serata_dashboard_rows) == 1 }

        assertFalse(attivita.riga(R.id.serata_dashboard_rows, 0)!!.isEnabled)
    }
}
