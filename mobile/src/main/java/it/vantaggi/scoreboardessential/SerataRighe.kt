package it.vantaggi.scoreboardessential

import android.content.Context
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import it.vantaggi.scoreboardessential.core.OrdineDiBattuta
import it.vantaggi.scoreboardessential.core.Serata
import it.vantaggi.scoreboardessential.padelelite.SerataDashboard
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Una riga della schermata Serata, come la vede l'adapter: tutto cio' che serve a disegnarla e niente
 * che serva a farla funzionare ([chiave] dice quale riga e' stata toccata, e basta).
 *
 * [selezionata] ha sempre un secondo segno oltre
 * al tono (spunta e peso). [attiva] false spegne la riga (testo disattivo, icona a 0,5) senza toglierla.
 * [titoloIntero] lascia andare a capo il titolo senza limite: un elenco di nomi tagliato non si legge.
 */
data class RigaSerata(
    val chiave: String,
    val titolo: String,
    val descrizione: String = titolo,
    val lead: String? = null,
    val nota: String? = null,
    @DrawableRes val icona: Int? = null,
    val selezionata: Boolean = false,
    val attiva: Boolean = true,
    val mostraLaSpunta: Boolean = false,
    val titoloIntero: Boolean = false,
)

/** Le righe di "Dalla dashboard": i presenti e i gironi da usare. */
class SerataRigheAdapter(
    private val alTocco: (String) -> Unit,
) : ListAdapter<RigaSerata, SerataRigheAdapter.RigaHolder>(Confronto) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RigaHolder = RigaHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_serata_row, parent, false), alTocco)

    override fun onBindViewHolder(
        holder: RigaHolder,
        position: Int,
    ) = holder.lega(getItem(position))

    class RigaHolder(
        vista: View,
        private val alTocco: (String) -> Unit,
    ) : RecyclerView.ViewHolder(vista) {
        private val icona = vista.findViewById<ImageView>(R.id.serata_row_icon)
        private val titolo = vista.findViewById<TextView>(R.id.serata_row_title)
        private val nota = vista.findViewById<TextView>(R.id.serata_row_note)
        private val spunta = vista.findViewById<ImageView>(R.id.serata_row_check)

        fun lega(riga: RigaSerata) {
            val contesto: Context = itemView.context
            icona.visibility = if (riga.icona != null) View.VISIBLE else View.GONE
            riga.icona?.let { icona.setImageResource(it) }
            icona.alpha = if (riga.attiva) 1f else ALPHA_DISATTIVO
            titolo.text = riga.titolo
            titolo.maxLines = if (riga.titoloIntero) Int.MAX_VALUE else RIGHE_DEL_TITOLO
            titolo.ellipsize = if (riga.titoloIntero) null else TextUtils.TruncateAt.END
            // Tre pesi in tutto: la selezione porta il titolo dal 500 al 600.
            titolo.setTextAppearance(
                if (riga.selezionata) R.style.TextAppearance_App_RowTitleSelected else R.style.TextAppearance_App_RowTitle,
            )
            titolo.setTextColor(
                ContextCompat.getColor(contesto, if (riga.attiva) R.color.text_primary else R.color.text_disabled),
            )
            nota.visibility = if (riga.nota != null) View.VISIBLE else View.GONE
            nota.text = riga.nota
            spunta.visibility = if (riga.mostraLaSpunta) View.VISIBLE else View.INVISIBLE
            spunta.alpha = if (riga.selezionata) 1f else 0f
            itemView.isSelected = riga.selezionata
            itemView.isEnabled = riga.attiva
            itemView.contentDescription = riga.descrizione
            ViewCompat.setStateDescription(itemView, if (riga.selezionata) contesto.getString(R.string.state_selected) else null)
            itemView.setOnClickListener { alTocco(riga.chiave) }
        }
    }

    private object Confronto : DiffUtil.ItemCallback<RigaSerata>() {
        override fun areItemsTheSame(
            vecchia: RigaSerata,
            nuova: RigaSerata,
        ): Boolean = vecchia.chiave == nuova.chiave

        override fun areContentsTheSame(
            vecchia: RigaSerata,
            nuova: RigaSerata,
        ): Boolean = vecchia == nuova
    }

    private companion object {
        const val ALPHA_DISATTIVO = 0.5f
        const val RIGHE_DEL_TITOLO = 2
    }
}

/**
 * Le righe come etichette che vanno a capo (panchina e presenti): piena chi e' scelto, col contorno chi no. Se le
 * persone sono le stesse le etichette restano e cambiano solo stato, cosi' TalkBack non perde il segno.
 */
internal fun ChipGroup.mostraLeRighe(
    righe: List<RigaSerata>,
    alTocco: (String) -> Unit,
) {
    if (children.map { it.tag }.toList() != righe.map { it.chiave }) {
        removeAllViews()
        righe.forEach { riga ->
            val etichetta = LayoutInflater.from(context).inflate(R.layout.item_serata_etichetta, this, false) as Chip
            etichetta.id = View.generateViewId()
            etichetta.tag = riga.chiave
            etichetta.setOnClickListener { alTocco(riga.chiave) }
            addView(etichetta)
        }
    }
    righe.forEachIndexed { indice, riga ->
        (getChildAt(indice) as Chip).apply {
            text = listOfNotNull(riga.titolo, riga.nota).joinToString(" · ")
            contentDescription = riga.descrizione
            // Prima via l'ascoltatore di ieri: conosce la riga vecchia e rimetterebbe subito la spunta di prima.
            setOnCheckedChangeListener(null)
            isCheckable = riga.icona == null
            isChecked = riga.selezionata
            isEnabled = riga.attiva
            chipIcon = riga.icona?.let { AppCompatResources.getDrawable(context, it) }
            // Il tocco lo decide lo stato della serata, non l'etichetta: se non cambia, torna com'era.
            setOnCheckedChangeListener { _, _ -> if (isChecked != riga.selezionata) isChecked = riga.selezionata }
            ViewCompat.setStateDescription(this, if (riga.selezionata) context.getString(R.string.state_selected) else null)
        }
    }
}

/** Le chiavi delle righe: la schermata le legge per sapere che cosa e' stato toccato. */
object ChiaviSerata {
    private const val POSTO = "posto:"
    private const val PANCHINA = "panchina:"
    private const val PRESENTE = "presente:"
    const val RUOTA = "ruota"
    const val STESSE_COPPIE = "stesse"
    const val SCAMBIA_LATI = "lati"
    const val OSPITE = "ospite"
    const val DASHBOARD_PRESENTI = "dashboard:presenti"
    private const val DASHBOARD_GIRONE = "dashboard:girone:"

    fun posto(i: Int) = "$POSTO$i"

    fun girone(indice: Int) = "$DASHBOARD_GIRONE$indice"

    fun gironeDa(chiave: String): Int? = chiave.takeIf { it.startsWith(DASHBOARD_GIRONE) }?.removePrefix(DASHBOARD_GIRONE)?.toIntOrNull()

    fun panchina(id: Int) = "$PANCHINA$id"

    fun presente(id: Int) = "$PRESENTE$id"

    fun postoDa(chiave: String): Int? = chiave.takeIf { it.startsWith(POSTO) }?.removePrefix(POSTO)?.toIntOrNull()

    fun panchinaDa(chiave: String): Int? = chiave.takeIf { it.startsWith(PANCHINA) }?.removePrefix(PANCHINA)?.toIntOrNull()

    fun presenteDa(chiave: String): Int? = chiave.takeIf { it.startsWith(PRESENTE) }?.removePrefix(PRESENTE)?.toIntOrNull()
}

/**
 * Le righe di ogni gruppo, ricavate dallo stato. Funzioni pure sul [StatoDellaSerata] e sul contesto
 * (per le stringhe): la schermata le prova senza disegnare niente.
 */
object RigheDellaSerata {
    /** I quattro posti: i due della coppia 1, poi i due della coppia 2. Vuoto se non c'e' una bozza. */
    fun posti(
        contesto: Context,
        stato: StatoDellaSerata,
    ): List<RigaSerata> {
        val bozza = stato.serata?.bozza ?: return emptyList()
        val selezionato = (stato.selezione as? SelezioneSerata.Posto)?.posto
        return buildList {
            for (coppia in 1..2) {
                for (posto in 1..2) {
                    val indice = (coppia - 1) * 2 + (posto - 1)
                    val nome = stato.nome(bozza.posti[indice])
                    // Il numero e' il turno di battuta: A1, B1, A2, B2 (1 e 3 la coppia 1, 2 e 4 la coppia 2).
                    val turno = OrdineDiBattuta.di(bozza).indexOf(bozza.posti[indice]) + 1
                    add(
                        RigaSerata(
                            chiave = ChiaviSerata.posto(indice),
                            titolo = nome,
                            descrizione = contesto.getString(R.string.serata_seat_description, coppia, turno, nome),
                            lead = turno.toString(),
                            selezionata = selezionato == indice,
                            mostraLaSpunta = true,
                            attiva = !stato.inCorso,
                        ),
                    )
                }
            }
        }
    }

    /** I tre comandi di rotazione. "Stesse coppie" si spegne se non c'e' una partita da rigiocare. */
    fun comandi(
        contesto: Context,
        stato: StatoDellaSerata,
    ): List<RigaSerata> {
        val serata = stato.serata
        if (serata?.bozza == null) return emptyList()
        val vivi = !stato.inCorso
        return listOf(
            RigaSerata(ChiaviSerata.RUOTA, contesto.getString(R.string.serata_rotate), icona = R.drawable.ic_autorenew, attiva = vivi),
            RigaSerata(
                ChiaviSerata.STESSE_COPPIE,
                contesto.getString(R.string.serata_same_pairs),
                icona = R.drawable.ic_repeat,
                attiva = vivi && serata.puoRigiocareLeStesseCoppie(),
            ),
            RigaSerata(
                ChiaviSerata.SCAMBIA_LATI,
                contesto.getString(R.string.serata_swap_sides),
                icona = R.drawable.ic_sync_alt,
                attiva = vivi,
            ),
        )
    }

    /** La panchina, nell'ordine di arrivo, con le partite giocate. */
    fun panchina(
        contesto: Context,
        stato: StatoDellaSerata,
    ): List<RigaSerata> {
        val serata = stato.serata ?: return emptyList()
        val selezionato = (stato.selezione as? SelezioneSerata.Panchina)?.id
        return serata.panchina.map { id ->
            RigaSerata(
                chiave = ChiaviSerata.panchina(id),
                titolo = stato.nome(id),
                descrizione = contesto.getString(R.string.serata_bench_description, stato.nome(id), serata.partiteDi(id)),
                nota = partite(contesto, serata, id),
                selezionata = selezionato == id,
                mostraLaSpunta = true,
                attiva = !stato.inCorso,
            )
        }
    }

    /** Tutta la rosa: chi e' presente ha la spunta; l'ultima riga e' "Aggiungi un ospite". */
    fun presenti(
        contesto: Context,
        stato: StatoDellaSerata,
    ): List<RigaSerata> {
        val serata = stato.serata
        val righe =
            stato.rosa.map { giocatore ->
                val presente = serata != null && giocatore.id in serata.presenti
                RigaSerata(
                    chiave = ChiaviSerata.presente(giocatore.id),
                    titolo = giocatore.nome,
                    descrizione =
                        contesto.getString(
                            if (presente) R.string.serata_present_description else R.string.serata_absent_description,
                            giocatore.nome,
                        ),
                    nota = if (presente && serata != null) partite(contesto, serata, giocatore.id) else null,
                    selezionata = presente,
                    mostraLaSpunta = true,
                    attiva = !stato.inCorso,
                )
            }
        return righe +
            RigaSerata(
                chiave = ChiaviSerata.OSPITE,
                titolo = contesto.getString(R.string.serata_add_guest),
                icona = R.drawable.ic_person_add,
                attiva = !stato.inCorso,
            )
    }

    /**
     * Le proposte della dashboard: "Usa i presenti" (se qualcuno ha confermato) e un girone per riga. Ogni riga
     * e' un comando che cambia i presenti; la spunta dice quale e' in uso. Vuoto finche' la serata non e' letta.
     */
    fun dashboard(
        contesto: Context,
        stato: StatoDellaSerata,
    ): List<RigaSerata> {
        val pronta = stato.dashboard as? SerataDashboard.Pronta ?: return emptyList()
        val vivi = !stato.inCorso
        val presenti = pronta.presenti.voci.size
        val righe = mutableListOf<RigaSerata>()
        if (presenti > 0) {
            righe +=
                RigaSerata(
                    chiave = ChiaviSerata.DASHBOARD_PRESENTI,
                    titolo = contesto.getString(R.string.serata_dashboard_use_present),
                    descrizione = contesto.getString(R.string.serata_dashboard_use_present_description, presenti),
                    nota = presenti.toString(),
                    icona = R.drawable.ic_event_available,
                    selezionata = stato.inUso(PropostaDashboard.Presenti),
                    mostraLaSpunta = true,
                    attiva = vivi,
                )
        }
        pronta.gironi.forEachIndexed { indice, girone ->
            val lettera = letteraDelGirone(indice)
            val nomi = girone.traduzione.voci.joinToString(", ") { it.nome }
            righe +=
                RigaSerata(
                    chiave = ChiaviSerata.girone(indice),
                    titolo = contesto.getString(R.string.serata_dashboard_pool, lettera, nomi),
                    descrizione = contesto.getString(R.string.serata_dashboard_pool_description, lettera, nomi),
                    icona = R.drawable.ic_group,
                    selezionata = stato.inUso(PropostaDashboard.Girone(indice)),
                    mostraLaSpunta = true,
                    attiva = vivi,
                    titoloIntero = true,
                )
        }
        return righe
    }

    /**
     * La riga di stato del gruppo della dashboard, in frase: la serata e quanti presenti, poi cosa succede a chi
     * non e' collegato o non e' nella rosa, e i gironi di un'altra serata. Null quando il gruppo non c'e'.
     */
    fun statoDashboard(
        contesto: Context,
        stato: StatoDellaSerata,
    ): String? {
        val risorse = contesto.resources
        return when (val dashboard = stato.dashboard) {
            SerataDashboard.Spenta -> {
                null
            }

            SerataDashboard.InLettura -> {
                contesto.getString(R.string.serata_dashboard_loading)
            }

            SerataDashboard.NonConfigurata -> {
                contesto.getString(R.string.serata_dashboard_not_configured)
            }

            SerataDashboard.Errore -> {
                contesto.getString(R.string.serata_dashboard_error)
            }

            SerataDashboard.AccessoScaduto -> {
                contesto.getString(R.string.serata_dashboard_login)
            }

            SerataDashboard.FuoriDalGruppo -> {
                contesto.getString(R.string.serata_dashboard_not_member)
            }

            is SerataDashboard.Pronta -> {
                val giorno = giornoDellaSerata(contesto, dashboard.giorno)
                val traduzione = dashboard.presenti
                val n = traduzione.voci.size
                buildList {
                    add(
                        if (n == 0) {
                            contesto.getString(R.string.serata_dashboard_nobody, giorno)
                        } else {
                            risorse.getQuantityString(R.plurals.serata_dashboard_ready, n, giorno, n)
                        },
                    )
                    if (traduzione.ospiti > 0) {
                        add(risorse.getQuantityString(R.plurals.serata_dashboard_guests, traduzione.ospiti, traduzione.ospiti))
                    }
                    if (traduzione.nonTrovati > 0) {
                        add(risorse.getQuantityString(R.plurals.serata_dashboard_missing, traduzione.nonTrovati, traduzione.nonTrovati))
                    }
                    if (dashboard.gironiDiUnAltraSerata) add(contesto.getString(R.string.serata_dashboard_other_evening))
                }.joinToString(" ")
            }
        }
    }

    /** "martedi' 20 ottobre", nella lingua dell'app. */
    fun giornoDellaSerata(
        contesto: Context,
        giorno: LocalDate,
    ): String {
        val lingua = contesto.resources.configuration.locales[0]
        return DateTimeFormatter.ofPattern("EEEE d MMMM", lingua).format(giorno)
    }

    /** A, B, C... come i gironi della dashboard; dopo la Z il numero. */
    private fun letteraDelGirone(indice: Int): String = if (indice < LETTERE) ('A' + indice).toString() else (indice + 1).toString()

    private const val LETTERE = 26

    /** "2 partite", o niente prima della prima. */
    private fun partite(
        contesto: Context,
        serata: Serata,
        id: Int,
    ): String? =
        serata.partiteDi(id).takeIf { it > 0 }?.let {
            contesto.resources.getQuantityString(R.plurals.serata_games_played, it, it)
        }
}
