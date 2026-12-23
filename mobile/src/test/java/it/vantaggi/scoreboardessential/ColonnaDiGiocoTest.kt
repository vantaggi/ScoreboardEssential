package it.vantaggi.scoreboardessential

import android.content.Context
import android.content.res.Configuration
import android.graphics.Rect
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import it.vantaggi.scoreboardessential.cartelli.Cartelli
import it.vantaggi.scoreboardessential.core.TeamInk
import it.vantaggi.scoreboardessential.core.dettaglioDelLato
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * La colonna di gioco misurata in JVM, con le metriche vere del carattere.
 *
 * **Perche' qui e non solo in androidTest.** `MainActivity` sotto Robolectric non si monta, ma il
 * layout da solo si': gonfiato con il tema dell'app e misurato alla larghezza e all'altezza di un
 * Pixel 9a (411x923dp), con `GraphicsMode.NATIVE` le larghezze dei testi sono quelle reali e non
 * zero. Cosi' la prova gira a ogni build e non aspetta un emulatore.
 *
 * **Cosa protegge.** La barra ha in fila il tempo, il portiere, l'orologio e PARTITA. Con i
 * caratteri ingranditi dall'accessibilita' la riga non basta piu': il tempo e' l'informazione che
 * si legge a bordo campo e non deve perdere una cifra, e nessun comando deve uscire dalla barra.
 * Poi il colore della squadra sulla zona +: glifo TeamInk e stroke quando il colore sul nero e' scuro.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w411dp-h923dp-xxhdpi")
class ColonnaDiGiocoTest {
    private fun gonfia(scalaCaratteri: Float): View {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val configurazione = Configuration(app.resources.configuration).apply { fontScale = scalaCaratteri }
        val contesto = ContextThemeWrapper(app.createConfigurationContext(configurazione), R.style.Theme_ScoreboardEssential)
        val radice = LayoutInflater.from(contesto).inflate(R.layout.content_scoreboard_live, null)
        // Senza finestra la direzione non e' risolta e le icone dei pulsanti (compound drawable
        // relativi) non contano ne' nella larghezza ne' nel padding: il tempo con la sua icona
        // sembrava piu' stretto di 26dp e ANNULLA piu' largo di quanto e' davvero.
        radice.layoutDirection = View.LAYOUT_DIRECTION_LTR
        return radice
    }

    private fun misura(
        radice: View,
        larghezzaDp: Int = 411,
    ) {
        val densita = radice.resources.displayMetrics.density
        radice.measure(
            View.MeasureSpec.makeMeasureSpec((larghezzaDp * densita).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((923 * densita).toInt(), View.MeasureSpec.EXACTLY),
        )
        radice.layout(0, 0, radice.measuredWidth, radice.measuredHeight)
    }

    /**
     * La larghezza che resta al testo: la vista meno i padding e, in un MaterialButton con l'icona,
     * meno l'icona e la sua distanza dal testo. Si conta a mano perche' non si deve dipendere da
     * come il pulsante distribuisce l'icona: e' il conto che decide se "ANNULLA" entra.
     */
    private fun spazioPerIlTesto(vista: TextView): Int {
        val dopoIPadding = vista.width - vista.totalPaddingLeft - vista.totalPaddingRight
        if (vista !is MaterialButton || vista.icon == null) return dopoIPadding
        val conIcona = vista.width - vista.paddingLeft - vista.paddingRight - vista.iconSize - vista.iconPadding
        return minOf(dopoIPadding, conIcona)
    }

    /** Il testo e' tutto su una riga, senza puntini, e la riga (larga e alta) sta dentro la vista. */
    private fun assertIntero(
        cosa: String,
        vista: TextView,
    ) {
        val layout = vista.layout
        val spazio = spazioPerIlTesto(vista)
        assertEquals("$cosa va a capo: '${vista.text}' in ${vista.width}px", 1, vista.lineCount)
        assertEquals("$cosa perde caratteri: '${vista.text}'", vista.text.length, layout.getLineEnd(0))
        assertEquals("$cosa ha i puntini: '${vista.text}'", 0, layout.getEllipsisCount(0))
        assertTrue(
            "$cosa e' largo ${layout.getLineWidth(0)}px ma ha solo ${spazio}px",
            layout.getLineWidth(0) <= spazio + 1f,
        )
        // L'altezza si misura sull'inchiostro dei glifi e non sulla riga: la riga di un 32sp
        // ha un'aria sopra e sotto che il pulsante da 48dp puo' tagliare senza toccare le cifre.
        val testo = layout.text.toString()
        val inchiostro = Rect().also { vista.paint.getTextBounds(testo, 0, testo.length, it) }
        val altezzaUtile = vista.height - vista.totalPaddingTop - vista.totalPaddingBottom
        assertTrue(
            "$cosa e' alto ${inchiostro.height()}px ma ha solo ${altezzaUtile}px",
            inchiostro.height() <= altezzaUtile,
        )
    }

    @Test
    fun nelCalcio_la_barra_tiene_tutto_anche_con_i_caratteri_ingranditi() {
        // 1.3 e' "grande" nelle impostazioni. Tempo a due cifre di minuti e portiere: il caso
        // normale di una partita. Piu' su (2.0, il massimo) la barra non basta e non e' un
        // obiettivo di questo passo: il tempo resta comunque intero, che e' cio' che conta.
        for (scala in listOf(1f, 1.3f)) {
            val radice = gonfia(scala)
            radice.findViewById<TextView>(R.id.timer_start_button).text = "34:12"
            radice.findViewById<TextView>(R.id.keeper_timer_textview).text = "05:00"
            misura(radice)

            val barra = radice.findViewById<ViewGroup>(R.id.game_bar)
            val tempo = radice.findViewById<TextView>(R.id.timer_start_button)
            assertIntero("il tempo a scala $scala", tempo)
            assertIntero("il valore del portiere a scala $scala", radice.findViewById(R.id.keeper_timer_textview))
            for (id in listOf(R.id.timer_start_button, R.id.keeper_slot, R.id.wear_status_icon, R.id.match_sheet_button)) {
                val vista = radice.findViewById<View>(id)
                val nome = radice.resources.getResourceEntryName(id)
                assertTrue("$nome a scala $scala comincia fuori dalla barra: ${vista.left}px", vista.left >= 0)
                val fine = vista.right
                assertTrue("$nome a scala $scala finisce a ${fine}px, oltre la barra di ${barra.width}px", fine <= barra.width)
            }
            val minimo = 48 * radice.resources.displayMetrics.density
            assertTrue("il tempo a scala $scala e' alto ${tempo.height}px, sotto i 48dp", tempo.height >= minimo)
        }
    }

    /**
     * La barra del calcio a 360dp, il telefono stretto piu' diffuso: 328dp utili. Il tempo e il
     * portiere sono fissi, la molla e' il testo del periodo, ed e' l'unico che puo' restringersi:
     * il pulsante del foglio (icona menu) e' l'unico modo di aprirlo e non deve mai uscire dal bordo. Il tempo
     * e' quello piu' largo, 100:00, perche' oltre i 99 minuti il pulsante prende una cifra in piu'.
     */
    @Test
    fun nelCalcio_a_360dp_il_pulsante_del_foglio_resta_intero_e_dentro_lo_schermo() {
        for (scala in listOf(1f, 1.3f)) {
            val radice = gonfia(scala)
            radice.findViewById<TextView>(R.id.timer_start_button).text = "100:00"
            radice.findViewById<TextView>(R.id.keeper_timer_textview).text = "05:00"
            // Il caso peggiore per la molla: il periodo ha un testo lungo da contendere.
            radice.findViewById<TextView>(R.id.match_period_textview).text = "SECONDO TEMPO"
            misura(radice, larghezzaDp = 360)

            val densita = radice.resources.displayMetrics.density
            val barra = radice.findViewById<ViewGroup>(R.id.game_bar)
            val foglio = radice.findViewById<TextView>(R.id.match_sheet_button)
            assertIntero("il pulsante del foglio a 360dp e scala $scala", foglio)
            assertIntero("il tempo a 360dp e scala $scala", radice.findViewById(R.id.timer_start_button))
            assertIntero("il valore del portiere a 360dp e scala $scala", radice.findViewById(R.id.keeper_timer_textview))
            assertTrue("il pulsante del foglio a scala $scala e' largo ${foglio.width}px, sotto i 48dp", foglio.width >= 48 * densita)
            // Ridotto all'icona, a voce dice comunque cosa apre: e' il suo unico nome.
            assertEquals(
                "il pulsante del foglio ridotto all'icona non ha la descrizione",
                radice.context.getString(R.string.cd_open_match_sheet),
                foglio.contentDescription?.toString(),
            )
            assertTrue("il pulsante del foglio a scala $scala e' alto ${foglio.height}px, sotto i 48dp", foglio.height >= 48 * densita)
            val comandi = listOf(R.id.timer_start_button, R.id.keeper_slot, R.id.wear_status_icon, R.id.match_sheet_button)
            for (id in comandi) {
                val vista = radice.findViewById<View>(id)
                val nome = radice.resources.getResourceEntryName(id)
                assertTrue(
                    "$nome a 360dp e scala $scala finisce a ${vista.right}px, oltre la barra di ${barra.width}px",
                    vista.right <= barra.width,
                )
            }
            // In fila e senza sovrapporsi: se manca lo spazio a cedere e' il testo del periodo.
            comandi.zipWithNext().forEach { (prima, dopo) ->
                val a = radice.findViewById<View>(prima)
                val b = radice.findViewById<View>(dopo)
                assertTrue(
                    "${radice.resources.getResourceEntryName(
                        prima,
                    )} (fino a ${a.right}px) tocca ${radice.resources.getResourceEntryName(dopo)} (da ${b.left}px) a scala $scala",
                    a.right <= b.left,
                )
            }
            assertTrue("la barra a scala $scala esce dallo schermo: ${barra.right}px", barra.right <= radice.width)
        }
    }

    /**
     * Il tutorial indicava il pulsante con la sua parola ("≡ PARTITA"): ridotto all'icona menu (G-9,
     * prima era il glifo di testo «≡», fuori dalla famiglia Material Symbols) la parola non c'e' piu'
     * e il testo non deve mandare a cercarla.
     */
    @Test
    fun ilTutorial_non_nomina_la_parola_che_il_pulsante_non_ha_piu() {
        val radice = gonfia(1f)
        val contesto = radice.context
        val bottone = radice.findViewById<com.google.android.material.button.MaterialButton>(R.id.match_sheet_button)
        assertEquals("il pulsante del foglio e' solo l'icona, senza testo", "", bottone.text.toString())
        assertNotNull("il pulsante del foglio non ha l'icona menu", bottone.icon)
        val parola = contesto.getString(R.string.label_match_sheet)
        for (id in listOf(R.string.onboarding_score_description, R.string.onboarding_timers_description)) {
            val testo = contesto.getString(id)
            assertFalse("il tutorial nomina ancora '≡ $parola': $testo", testo.contains("≡ $parola"))
        }
    }

    /**
     * Il pulsante del tempo ha la larghezza che gli serve per 100:00 anche quando mostra 34:12:
     * passare i 99 minuti non deve allargarlo e spostare il portiere. La misura e' a 360dp, il
     * caso in cui ogni dp e' contato, e il tempo e' quello nuovo sulla stessa vista.
     */
    @Test
    fun ilPulsanteDelTempo_non_cambia_larghezza_fra_34_12_e_100_00() {
        for (scala in listOf(1f, 1.3f)) {
            val radice = gonfia(scala)
            val tempo = radice.findViewById<MaterialButton>(R.id.timer_start_button)
            tempo.minWidth = larghezzaMinimaDelTempo(tempo)
            tempo.text = "100:00"
            misura(radice, larghezzaDp = 360)
            val conCentoMinuti = tempo.width
            tempo.text = "34:12"
            misura(radice, larghezzaDp = 360)
            assertEquals("il tempo a scala $scala cambia larghezza passando da 100:00 a 34:12", conCentoMinuti, tempo.width)
            assertEquals("il tempo a scala $scala ha i puntini", 0, tempo.layout.getEllipsisCount(0))
        }
    }

    /**
     * I testi del gioco sono a misura fissa (dp, come il tempo e il portiere): il tabellone ha slot
     * fissi e si legge a due metri, e a 360dp col testo al 200% nomi, striscia e intestazione
     * finivano ellissati ("Te..."). Rosso se uno di questi torna in sp e cresce con la scala.
     */
    @Test
    fun itestiDelGioco_non_crescono_con_la_scala_dei_caratteri() {
        val ids =
            listOf(
                R.id.timer_start_button,
                R.id.match_period_textview,
                R.id.team1_name_textview,
                R.id.team2_name_textview,
                R.id.team1_subtract_button_card,
                R.id.team2_subtract_button_card,
                R.id.last_action_text,
                R.id.undo_goal_button,
                R.id.team1_detail_textview,
                R.id.team2_detail_textview,
                R.id.esito_titolo,
            )
        val normale = gonfia(1f)
        val enorme = gonfia(2f)
        for (id in ids) {
            val nome = normale.resources.getResourceEntryName(id)
            assertEquals(
                "$nome cresce con la scala dei caratteri",
                normale.findViewById<TextView>(id).textSize,
                enorme.findViewById<TextView>(id).textSize,
                0.01f,
            )
        }
    }

    @Test
    fun il_dettaglio_di_un_lato_dice_set_e_game_e_a_partita_finita_i_set_giocati() {
        val vista = gonfia(1f).findViewById<TextView>(R.id.team1_detail_textview)

        fun scritto(
            secondario: String?,
            finita: Boolean,
            aPiuSet: Boolean,
        ) = testoDelDettaglio(vista, dettaglioDelLato(secondario, finita, aPiuSet), aPiuSet).toString().replace(Regex("[\\s\u2002]+"), " ")
        assertEquals("Game 3", scritto("3-2", finita = false, aPiuSet = false))
        assertEquals("Set 1 Game 3", scritto("6-4 · 3-2", finita = false, aPiuSet = true))
        assertEquals("Set 6 3 7", scritto("6-4 · 3-6 · 7-5", finita = true, aPiuSet = true))
        // A set unico finito il numero grande e' gia' il risultato; nel calcio non c'e' niente.
        assertEquals("", scritto("6-4", finita = true, aPiuSet = false))
        assertEquals("", scritto(null, finita = false, aPiuSet = false))
    }

    @Test
    fun nelCalcio_ANNULLA_entra_intero_nel_suo_pulsante_in_italiano() {
        for (scala in listOf(1f, 1.3f)) {
            val radice = gonfia(scala)
            misura(radice)
            val densita = radice.resources.displayMetrics.density
            val annulla = radice.findViewById<TextView>(R.id.undo_goal_button)
            assertEquals("il testo del pulsante non e' quello atteso", "Annulla", annulla.text.toString())
            assertIntero("ANNULLA a scala $scala", annulla)
            assertEquals(
                "la striscia resta alta 56dp",
                56 * densita,
                radice.findViewById<View>(R.id.last_action_strip).height.toFloat(),
                1f,
            )
            assertTrue("ANNULLA a scala $scala e' largo ${annulla.width}px, sotto i 96dp", annulla.width >= 96 * densita - 1f)
            val striscia = radice.findViewById<ViewGroup>(R.id.last_action_strip)
            assertTrue("ANNULLA a scala $scala esce dalla striscia", annulla.right <= striscia.width)
        }
    }

    /**
     * Bozza A1 di Cioti: nel calcio il gol senza marcatore sta su due righe, «Gol Squadra 1» sopra e
     * «Chi ha segnato? ›» sotto. Su una riga a 360dp diventava «Gol Squadra 1 · chi ha segn…». Rosso
     * se la frase torna su una riga sola (va a capo da sola o perde caratteri), se una delle due
     * righe ha i puntini o se le due righe non stanno nella striscia da 56dp.
     */
    @Test
    fun nelCalcio_il_gol_senza_marcatore_sta_intero_su_due_righe_a_360dp() {
        for (scala in listOf(1f, 2f)) {
            val radice = gonfia(scala)
            val testo = radice.findViewById<TextView>(R.id.last_action_text)
            val stato = StatoStriscia(radice.context.getString(R.string.strip_goal_unattributed, "Squadra 1"))
            assertEquals("la frase non e' su due righe: '${stato.testo}'", 2, stato.righe)
            testo.maxLines = stato.righe
            testo.text = stato.testo
            misura(radice, larghezzaDp = 360)
            val densita = radice.resources.displayMetrics.density
            val layout = testo.layout
            assertEquals("a scala $scala: '${testo.text}' non sta in due righe", 2, layout.lineCount)
            for (riga in 0 until 2) {
                assertEquals("a scala $scala la riga $riga ha i puntini", 0, layout.getEllipsisCount(riga))
            }
            assertEquals("a scala $scala la frase perde caratteri", testo.text.length, layout.getLineEnd(1))
            assertTrue(
                "a scala $scala le due righe sono alte ${layout.height}px, la striscia ${56 * densita}px",
                layout.height <= 56 * densita,
            )
            assertEquals(
                "la striscia resta alta 56dp",
                56 * densita,
                radice.findViewById<View>(R.id.last_action_strip).height.toFloat(),
                1f,
            )
        }
        // Le altre frasi restano su una riga.
        assertEquals(1, StatoStriscia("Gol Squadra 1 · Marco B.").righe)
    }

    /** Tutto il testo e' disegnato, senza puntini, e ogni a capo cade fra due parole. */
    private fun assertTuttoIlTesto(
        cosa: String,
        vista: TextView,
        righeMassime: Int,
    ) {
        val layout = vista.layout
        val testo = vista.text.toString()
        val ultima = layout.lineCount - 1
        assertTrue("$cosa: '$testo' sta in ${layout.lineCount} righe, ne ha $righeMassime", layout.lineCount <= righeMassime)
        for (riga in 0..ultima) {
            assertEquals("$cosa: la riga $riga di '$testo' ha i puntini", 0, layout.getEllipsisCount(riga))
        }
        assertEquals("$cosa perde caratteri: '$testo'", testo.length, layout.getLineEnd(ultima))
        for (riga in 0 until ultima) {
            assertTrue(
                "$cosa: '$testo' va a capo dentro una parola",
                testo[layout.getLineEnd(riga) - 1].isWhitespace(),
            )
        }
    }

    /**
     * Dal giro di prove del 28 ottobre 2026: nel calcio a 360dp col testo al 200% il nome lungo
     * «Polisportiva Sangiorgese» diventava «Polisporti…» in alto e «Gol Polisportiva Sangiorge…»
     * nella striscia. Il nome si stringe fino a 14dp e poi va su due righe fra le parole, sempre
     * dentro la testata del foglio; la frase della striscia si stringe fino a 13dp.
     * Rosso se torna un puntino, se si perde una lettera o se un nome va a capo dentro una parola.
     */
    @Test
    fun nelCalcio_un_nome_lungo_resta_intero_in_alto_e_nella_striscia_a_360dp() {
        val nome = "Polisportiva Sangiorgese"
        val altezzeDelNome = mutableListOf<Int>()
        for (scala in listOf(1f, 2f)) {
            val radice = gonfia(scala)
            mostraGliSlotDelServizio(radice.findViewById(R.id.score_row), sportConServizio = false)
            val nome1 = radice.findViewById<TextView>(R.id.team1_name_textview)
            val nome2 = radice.findViewById<TextView>(R.id.team2_name_textview)
            nome1.text = nome
            nome2.text = "Rossi"
            val striscia = radice.findViewById<TextView>(R.id.last_action_text)
            val stato = StatoStriscia(radice.context.getString(R.string.strip_goal_unattributed, nome))
            striscia.maxLines = stato.righe
            striscia.text = stato.testo
            misura(radice, larghezzaDp = 360)
            val densita = radice.resources.displayMetrics.density

            assertTuttoIlTesto("il nome a scala $scala", nome1, righeMassime = 2)
            assertTuttoIlTesto("il nome corto a scala $scala", nome2, righeMassime = 1)
            assertEquals("il nome corto resta a 20dp", 20 * densita, nome2.textSize, 0.5f)
            assertTrue("il nome lungo scende sotto i 14dp: ${nome1.textSize / densita}dp", nome1.textSize >= 14 * densita - 0.5f)
            // Il nome sta nella testata del foglio, sopra il numero.
            assertNomeIntero("a scala $scala", nome1, radice.findViewById(R.id.team1_score_box))
            altezzeDelNome += nome1.layout.height

            assertTuttoIlTesto("la striscia a scala $scala", striscia, righeMassime = 2)
            assertTrue("la striscia scende sotto i 13dp: ${striscia.textSize / densita}dp", striscia.textSize >= 13 * densita - 0.5f)
            assertTrue(
                "a scala $scala la striscia e' alta ${striscia.layout.height}px, ne ha ${56 * densita}px",
                striscia.layout.height <= 56 * densita,
            )
        }
        // I testi del gioco sono in dp: l'interlinea non cresce con la scala dei caratteri.
        assertEquals("il nome su due righe cresce col testo grande", altezzeDelNome[0], altezzeDelNome[1])
    }

    /**
     * La cima della vista nella radice gonfiata. Non getLocationInWindow: senza finestra da' sempre
     * 0, e il confronto fra nome e numero passava comunque.
     */
    private fun cimaNellaRadice(vista: View): Int {
        var cima = 0
        var corrente: View? = vista
        while (corrente != null) {
            cima += corrente.top
            corrente = corrente.parent as? View
        }
        return cima
    }

    /**
     * Il nome si legge intero: la vista e' alta quanto le sue righe (la «g» di «Sangiorgese» non e'
     * tagliata in fondo) e finisce prima della scatola del numero.
     */
    private fun assertNomeIntero(
        quando: String,
        nome: TextView,
        numero: View,
    ) {
        val righe = nome.layout.height + nome.totalPaddingTop + nome.totalPaddingBottom
        assertTrue("$quando il nome ha righe alte ${righe}px in una vista di ${nome.height}px", righe <= nome.height)
        val fondoDelNome = cimaNellaRadice(nome) + nome.height
        val cimaDelNumero = cimaNellaRadice(numero)
        assertTrue(
            "$quando il nome finisce a ${fondoDelNome}px e il numero comincia a ${cimaDelNumero}px",
            fondoDelNome <= cimaDelNumero,
        )
    }

    /**
     * Dal secondo giro di prove (28 ottobre 2026): nel padel a 360dp la striscia a una riga si
     * tagliava coi puntini, «Point Polisportiva Sangiorgese · 0-…», e il punteggio si perdeva. Ora,
     * se non entra a 13dp, va su due righe fra le parole dentro i 56dp; anche il nome col pallino del
     * servizio resta intero. Rosso se la frase perde il punteggio o esce dalla striscia.
     */
    @Test
    fun nelPadel_la_striscia_con_un_nome_lungo_tiene_il_punteggio() {
        val nome = "Polisportiva Sangiorgese"
        for (scala in listOf(1f, 2f)) {
            val radice = gonfia(scala)
            mostraGliSlotDelServizio(radice.findViewById(R.id.score_row), sportConServizio = true)
            // Negli sport a set il -1 non c'e'.
            for (id in listOf(R.id.team1_subtract_button_card, R.id.team2_subtract_button_card)) {
                radice.findViewById<View>(id).visibility = View.GONE
            }
            val nome1 = radice.findViewById<TextView>(R.id.team1_name_textview)
            nome1.text = nome
            val striscia = radice.findViewById<TextView>(R.id.last_action_text)
            striscia.maxLines = 1
            striscia.text = radice.context.getString(R.string.strip_point, nome, "0-30")
            misura(radice, larghezzaDp = 360)
            val densita = radice.resources.displayMetrics.density

            assertTuttoIlTesto("il nome col servizio a scala $scala", nome1, righeMassime = 2)
            assertNomeIntero("col servizio a scala $scala", nome1, radice.findViewById(R.id.team1_score_box))
            assertTuttoIlTesto("la striscia del padel a scala $scala", striscia, righeMassime = 2)
            assertTrue("la striscia scende sotto i 13dp: ${striscia.textSize / densita}dp", striscia.textSize >= 13 * densita - 0.5f)
            assertTrue(
                "a scala $scala la striscia e' alta ${striscia.layout.height}px, ne ha ${56 * densita}px",
                striscia.layout.height <= 56 * densita,
            )
        }
    }

    /** Rosso se il dettaglio in fondo al foglio esce dai suoi 60dp, su uno schermo stretto e col testo grande. */
    @Test
    fun ilDettaglio_resta_intero_dentro_il_foglio_anche_a_testo_grande() {
        for (scala in listOf(1f, 2f)) {
            val radice = gonfia(scala)
            val dettaglio = radice.findViewById<TextView>(R.id.team1_detail_textview)
            dettaglio.visibility = View.VISIBLE
            for (secondario in listOf("6-4 · 5-4", "6-4 · 6-7 · 7-6")) {
                val finita = secondario.count { it == '·' } == 2
                dettaglio.text = testoDelDettaglio(dettaglio, dettaglioDelLato(secondario, finita, aPiuSet = true), aPiuSet = true)
                misura(radice, larghezzaDp = 320)
                assertEquals("a scala $scala '${dettaglio.text}' va a capo", 1, dettaglio.layout.lineCount)
                assertEquals("a scala $scala '${dettaglio.text}' ha i puntini", 0, dettaglio.layout.getEllipsisCount(0))
                assertTrue("a scala $scala esce in altezza", dettaglio.layout.height <= dettaglio.height)
            }
        }
    }

    @Test
    fun laColonna_riempie_lo_schermo_e_le_zone_sono_bersagli_da_48dp() {
        val radice = gonfia(1f)
        misura(radice)
        val densita = radice.resources.displayMetrics.density
        assertEquals("la colonna riempie l'altezza", (923 * densita).toInt(), radice.height)
        for (id in listOf(R.id.team1_add_button_card, R.id.team2_add_button_card)) {
            val zona = radice.findViewById<View>(id)
            assertTrue("la zona e' larga ${zona.width}px, sotto i 48dp", zona.width >= 48 * densita)
            assertEquals("la zona e' alta 120dp", 120 * densita, zona.height.toFloat(), 1f)
        }
    }

    private fun applica(colore: Int): Pair<MaterialCardView, ImageView> {
        val radice = gonfia(1f)
        val zona = radice.findViewById<MaterialCardView>(R.id.team2_add_button_card)
        val glifo = radice.findViewById<ImageView>(R.id.team2_plus_icon)
        applicaColoreDiSquadra(Cartelli(zona.context), zona, glifo, colore)
        return zona to glifo
    }

    @Test
    fun unColoreScuroSulNero_prende_il_filo_di_ferro_e_il_glifo_bianco() {
        // #1A237E sul nero fa 1,59:1: senza contorno la zona quasi non si vede.
        val (zona, glifo) = applica(0xFF1A237E.toInt())
        assertTrue("manca il filo sulla zona scura", zona.strokeWidth > 0)
        assertEquals("il filo e' il ferro", zona.context.getColor(R.color.ferro), zona.strokeColor)
        assertTrue("il ferro si vede sul nero", TeamInk.contrast(zona.strokeColor, TeamInk.NERO) >= 3.0)
        assertEquals("il glifo e' bianco su un blu notte", TeamInk.BIANCO, glifo.imageTintList?.defaultColor)
        assertEquals("la zona ha il colore vero", 0xFF1A237E.toInt(), zona.cardBackgroundColor.defaultColor)
    }

    @Test
    fun unColoreChiaro_non_ha_filo_e_il_glifo_e_nero() {
        val (zona, glifo) = applica(0xFFFFD600.toInt())
        assertEquals("un giallo sul nero non ha bisogno del filo", 0, zona.strokeWidth)
        assertEquals("il glifo e' nero sul giallo", TeamInk.NERO, glifo.imageTintList?.defaultColor)
    }

    /** Rosso se a partita finita le zone si toccano ancora, se le due viste si vedono insieme o se la riga cambia misura. */
    @Test
    fun aPartitaFinita_chi_ha_vinto_prende_il_posto_delle_zone_e_annullando_tornano() {
        val radice = gonfia(1f)
        misura(radice)
        val zone = radice.findViewById<View>(R.id.zones_row)
        val esito = radice.findViewById<View>(R.id.esito)
        val prima = zone.height to radice.findViewById<View>(R.id.team1_foglio).height
        assertEquals("in gioco l'esito non c'e'", View.INVISIBLE, esito.visibility)

        scambiaZoneEdEsito(zone, esito, finita = true)
        misura(radice)
        assertEquals(View.INVISIBLE, zone.visibility)
        assertEquals(View.VISIBLE, esito.visibility)
        assertEquals("niente cambia misura", prima, zone.height to radice.findViewById<View>(R.id.team1_foglio).height)
        assertEquals("l'esito occupa lo stesso spazio", zone.height, esito.height)

        scambiaZoneEdEsito(zone, esito, finita = false)
        assertEquals(View.VISIBLE, zone.visibility)
        assertEquals(View.INVISIBLE, esito.visibility)
    }

    /**
     * L'inchiostro di ogni scritta del foglio sul fondo su cui cade, coi colori della tavolozza e i casi peggiori:
     * 4,5:1 i testi, 3:1 la cifra gigante. Rosso se un colore di squadra rende illeggibile qualcosa.
     */
    @Test
    fun ogni_scritta_del_foglio_si_legge_su_ogni_colore() {
        val radice = gonfia(1f)
        val contesto = radice.context
        val casi =
            listOf(
                0xFFFF8A1F,
                0xFF86CDF2,
                0xFFE5383B,
                0xFFFFC21A,
                0xFF3FBF6B,
                0xFF3D6FE0,
                0xFFF07ABF,
                0xFFFFFFFF,
                0xFF000000,
                0xFF1A237E,
                0xFF808080,
            ).map { it.toInt() }
        for (tema in listOf(0, R.style.ThemeOverlay_App_Chiaro)) {
            val cartelli = Cartelli(android.view.ContextThemeWrapper(contesto, tema))
            val foglio = cartelli.foglioDiGioco(casi[0], 1, perso = true).corpo
            for (colore in casi) {
                val nome = "#%08X tema $tema".format(colore)
                val corpo = if (cartelli.pieni) colore else foglio
                assertTrue("cifra $nome", TeamInk.contrast(cartelli.inchiostroDellaCifra(colore), corpo) >= 3.0)
                assertTrue("dettaglio $nome", TeamInk.contrast(cartelli.inchiostroDelTesto(colore), corpo) >= 4.5)
                assertTrue("testata 1 $nome", TeamInk.contrast(cartelli.inchiostroDellaTestata(colore, 1), colore) >= 4.5)
                val fondo2 = if (cartelli.pieni) contesto.getColor(R.color.fascia) else colore
                assertTrue("testata 2 $nome", TeamInk.contrast(cartelli.inchiostroDellaTestata(colore, 2), fondo2) >= 4.5)
                assertTrue("chi ha perso $nome", TeamInk.contrast(cartelli.inchiostroDellaCifra(colore, perso = true), foglio) >= 4.5)
            }
        }
    }
}
