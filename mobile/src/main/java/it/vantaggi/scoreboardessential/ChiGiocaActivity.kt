package it.vantaggi.scoreboardessential

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputLayout
import it.vantaggi.scoreboardessential.cartelli.Cartelli
import it.vantaggi.scoreboardessential.cartelli.conLaBarra
import it.vantaggi.scoreboardessential.core.EtichettaSquadra
import kotlinx.coroutines.launch

/**
 * "Chi gioca?": i nomi delle due squadre scritti di fila, senza passare da Giocatori. Negli sport a coppie due campi per
 * squadra; nel calcio chi c'e' gia' e sempre un campo vuoto in fondo. Il tasto Avanti della tastiera va al posto dopo,
 * l'ultimo salva. A punti segnati chi e' in campo non si tocca: si aggiungono solo nomi.
 */
class ChiGiocaActivity : AppCompatActivity() {
    private class Campo(
        val squadra: Int,
        val originale: Int?,
        val vista: TextInputLayout,
        val testo: MaterialAutoCompleteTextView,
    ) {
        fun scritto() = NomeScritto(testo.text.toString(), originale)
    }

    // Il motore del processo, lo stesso della partita (vedi MainActivity).
    private val viewModel by lazy { (application as ScoreboardEssentialApplication).motore() }

    /** I campi delle due squadre, nell'ordine in cui la tastiera li percorre. */
    private val campi = listOf(mutableListOf<Campo>(), mutableListOf())
    private val gruppi = mutableListOf<ViewGroup>()
    private val inFila get() = campi.flatten()

    /** I nomi com'erano all'apertura: uscire chiede conferma solo se qualcosa e' cambiato. */
    private var allApertura: List<String> = emptyList()

    /** Nel padel e nel tennis i posti sono due; nel calcio la rosa cresce. */
    private val aCoppie get() = viewModel.regolaDel40() != null

    private val chiediPrimaDiUscire =
        object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() = chiediDiUscire()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chi_gioca)
        setSupportActionBar(findViewById(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        onBackPressedDispatcher.addCallback(this, chiediPrimaDiUscire)

        val contenitore = findViewById<ViewGroup>(R.id.names_fields)
        for (squadra in 0..1) {
            val rosa = (if (squadra == 0) viewModel.team1Players else viewModel.team2Players).value.orEmpty()
            val gruppo = LayoutInflater.from(this).inflate(R.layout.gruppo_dei_nomi, contenitore, false) as ViewGroup
            val colore = (if (squadra == 0) viewModel.team1Color else viewModel.team2Color).value ?: 0
            gruppo.findViewById<TextView>(R.id.names_team).apply {
                text = nomeSquadra(squadra)
                conLaBarra(Cartelli(this@ChiGiocaActivity).barra(colore, squadra + 1))
            }
            contenitore.addView(gruppo)
            gruppi += gruppo
            val testi = savedInstanceState?.getStringArrayList(STATO_TESTI + squadra)
            val originali = savedInstanceState?.getIntArray(STATO_ORIGINALI + squadra)
            if (testi != null && originali != null) {
                testi.forEachIndexed { indice, testo -> aggiungiCampo(squadra, originali[indice].takeIf { it != NESSUNO }, testo) }
            } else {
                rosa.forEach { aggiungiCampo(squadra, it.player.playerId, it.player.playerName) }
                completa(squadra)
            }
        }
        allApertura = savedInstanceState?.getStringArrayList(STATO_APERTURA) ?: testi()
        aggiornaIlTastoDellaTastiera()
        aggiornaLUscita()

        findViewById<MaterialButton>(R.id.names_save_button).setOnClickListener { salva() }
        val fuoco =
            savedInstanceState?.getInt(STATO_FUOCO)
                ?: posizioneDi(intent.getIntExtra(EXTRA_SQUADRA, 1) - 1, intent.getIntExtra(EXTRA_POSTO, 1) - 1)
        inFila.getOrNull(fuoco)?.testo?.requestFocus()
    }

    private fun nomeSquadra(squadra: Int): String =
        if (squadra == 0) {
            EtichettaSquadra.mostrato(viewModel.team1ChosenName.value, getString(R.string.label_team_1))
        } else {
            EtichettaSquadra.mostrato(viewModel.team2ChosenName.value, getString(R.string.label_team_2))
        }

    private fun testi(): List<String> = inFila.map { it.testo.text.toString() }.filter { it.isNotBlank() }

    private fun posizioneDi(
        squadra: Int,
        posto: Int,
    ): Int = (if (squadra == 1) campi[0].size else 0) + posto.coerceIn(0, campi[squadra.coerceIn(0, 1)].lastIndex)

    /** Due posti per squadra dove si gioca a coppie; nel calcio, e dove sono gia' di piu', un campo vuoto in fondo. */
    private fun completa(squadra: Int) {
        val lista = campi[squadra]
        if (aCoppie) {
            while (lista.size < POSTI) aggiungiCampo(squadra, null, "")
        } else if (lista
                .lastOrNull()
                ?.testo
                ?.text
                ?.isNotBlank() != false
        ) {
            aggiungiCampo(squadra, null, "")
        }
    }

    private fun aggiungiCampo(
        squadra: Int,
        originale: Int?,
        testo: String,
    ) {
        val vista = LayoutInflater.from(this).inflate(R.layout.item_nome_giocatore, gruppi[squadra], false) as TextInputLayout
        val campo = Campo(squadra, originale, vista, vista.findViewById(R.id.nome_testo))
        val numero = campi[squadra].size + 1
        vista.hint = getString(R.string.names_place, numero)
        // "Giocatore 1" c'e' in tutte e due le squadre: a TalkBack si dice anche quale.
        vista.setTextInputAccessibilityDelegate(
            object : TextInputLayout.AccessibilityDelegate(vista) {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfoCompat,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.hintText = getString(R.string.names_place_description, nomeSquadra(squadra), numero)
                }
            },
        )
        campo.testo.setText(testo)
        vista.isEnabled = originale == null || !viewModel.puntiSegnati()
        campo.testo.doAfterTextChanged {
            vista.error = null
            completa(squadra)
            aggiornaIlTastoDellaTastiera()
            aggiornaLUscita()
        }
        campo.testo.setOnItemClickListener { _, _, _, _ -> vaiAlProssimo(campo) }
        campo.testo.setOnEditorActionListener { _, azione, _ ->
            val dellaTastiera = azione == EditorInfo.IME_ACTION_NEXT || azione == EditorInfo.IME_ACTION_DONE
            if (dellaTastiera) vaiAlProssimo(campo, salvaInFondo = true)
            dellaTastiera
        }
        campo.testo.setOnFocusChangeListener { _, haIlFuoco -> if (haIlFuoco) suggerisci(campo) }
        campi[squadra] += campo
        gruppi[squadra].addView(vista)
    }

    /** Sotto il campo chi c'e' gia' nell'app e non e' in un altro campo; se il campo e' vuoto si vede subito. */
    private fun suggerisci(campo: Campo) {
        val altrove =
            inFila.filter { it !== campo }.map { NomeGiocatore.pulito(it.testo.text.toString()).lowercase() }.toSet()
        val nomi =
            viewModel.allPlayers.value
                .orEmpty()
                .map { it.player.playerName }
                .filter { it.lowercase() !in altrove }
        campo.testo.setAdapter(ArrayAdapter(this, R.layout.item_suggerimento, nomi))
        campo.testo.post {
            val vuoto = campo.testo.text.isEmpty()
            if (vuoto && nomi.isNotEmpty() && campo.testo.hasFocus() && campo.testo.windowToken != null) campo.testo.showDropDown()
        }
    }

    private fun vaiAlProssimo(
        campo: Campo,
        salvaInFondo: Boolean = false,
    ) {
        val dopo = inFila.drop(inFila.indexOf(campo) + 1).firstOrNull { it.vista.isEnabled }
        if (dopo != null) {
            campo.testo.dismissDropDown()
            dopo.testo.requestFocus()
        } else if (salvaInFondo) {
            salva()
        }
    }

    /** Avanti su tutti i campi, Fatto sull'ultimo: nel calcio l'ultimo cambia mentre si scrive. */
    private fun aggiornaIlTastoDellaTastiera() {
        val fila = inFila
        fila.forEachIndexed { indice, campo ->
            val azione = if (indice == fila.lastIndex) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT
            if (campo.testo.imeOptions == azione) return@forEachIndexed
            campo.testo.imeOptions = azione
            if (campo.testo.hasFocus()) getSystemService(InputMethodManager::class.java)?.restartInput(campo.testo)
        }
    }

    private fun aggiornaLUscita() {
        chiediPrimaDiUscire.isEnabled = testi() != allApertura
    }

    private fun salva() {
        val squadre = campi.map { lista -> lista.map { it.scritto() } }
        inFila.forEach { it.vista.error = null }
        val lunghi = inFila.filter { NomeGiocatore.pulito(it.testo.text.toString()).length > NomeGiocatore.LUNGHEZZA_MASSIMA }
        lunghi.forEach { it.vista.error = NomeGiocatore.errore(this, NomeGiocatore.pulito(it.testo.text.toString())) }
        val ripetuti = nomiRipetuti(squadre, viewModel.allPlayers.value.orEmpty()).map { (squadra, campo) -> campi[squadra][campo] }
        ripetuti.forEach { it.vista.error = getString(R.string.names_repeated) }
        val primo = inFila.firstOrNull { it in lunghi || it in ripetuti }
        if (primo != null) {
            primo.testo.requestFocus()
            return
        }
        // Un secondo tocco mentre si scrive nel database creerebbe i giocatori due volte.
        findViewById<View>(R.id.names_save_button).isEnabled = false
        lifecycleScope.launch {
            viewModel.mettiLeSquadre(squadre).join()
            finish()
        }
    }

    /** La tastiera scende con la pagina, non dopo: se no resta un attimo sopra il foglio a cui si torna. */
    override fun finish() {
        // Dalla finestra e non dal campo: salvando, il fuoco puo' non esserci gia' piu'.
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(window.decorView.windowToken, 0)
        super.finish()
    }

    private fun chiediDiUscire() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.names_leave_title)
            .setPositiveButton(R.string.names_leave_confirm) { _, _ -> finish() }
            .setNegativeButton(R.string.names_leave_keep, null)
            .show()
    }

    /** La X fa come indietro, senza ricreare la partita (parentActivityName ci passerebbe). */
    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        campi.forEachIndexed { squadra, lista ->
            outState.putStringArrayList(STATO_TESTI + squadra, ArrayList(lista.map { it.testo.text.toString() }))
            outState.putIntArray(STATO_ORIGINALI + squadra, lista.map { it.originale ?: NESSUNO }.toIntArray())
        }
        outState.putStringArrayList(STATO_APERTURA, ArrayList(allApertura))
        outState.putInt(STATO_FUOCO, inFila.indexOfFirst { it.testo.hasFocus() })
    }

    companion object {
        private const val EXTRA_SQUADRA = "squadra"
        private const val EXTRA_POSTO = "posto"
        private const val STATO_TESTI = "testi_"
        private const val STATO_ORIGINALI = "originali_"
        private const val STATO_APERTURA = "all_apertura"
        private const val STATO_FUOCO = "fuoco"
        private const val NESSUNO = -1
        private const val POSTI = 2

        /** [squadra] e [posto] da 1: il campo da cui si comincia a scrivere. */
        fun intent(
            context: Context,
            squadra: Int,
            posto: Int,
        ): Intent =
            Intent(context, ChiGiocaActivity::class.java)
                .putExtra(EXTRA_SQUADRA, squadra)
                .putExtra(EXTRA_POSTO, posto)
    }
}
