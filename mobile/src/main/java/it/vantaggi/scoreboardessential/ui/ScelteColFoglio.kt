package it.vantaggi.scoreboardessential.ui

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.cartelli.Cartelli
import it.vantaggi.scoreboardessential.cartelli.FogliInMostra
import it.vantaggi.scoreboardessential.core.DeuceRule
import it.vantaggi.scoreboardessential.core.SetFormat
import it.vantaggi.scoreboardessential.core.SportRegistry
import it.vantaggi.scoreboardessential.sportLabel
import it.vantaggi.scoreboardessential.sportRulesLine
import it.vantaggi.scoreboardessential.utils.ScelteAspetto

/** Una fra piu' scelte disegnate: per TalkBack e' un pulsante d'opzione, selezionato o no. */
fun View.comeOpzione(scelta: Boolean) {
    isSelected = scelta
    accessibilityDelegate =
        object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(
                host: View,
                info: AccessibilityNodeInfo,
            ) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = RadioButton::class.java.name
                info.isCheckable = true
                info.isChecked = host.isSelected
            }
        }
}

/** Il punteggio che fa riconoscere uno sport a colpo d'occhio. */
internal fun punteggioDi(sportId: String): Pair<String, String> =
    when (sportId) {
        SportRegistry.PADEL -> "40" to "15"
        SportRegistry.TENNIS -> "AV" to "40"
        else -> "3" to "2"
    }

/**
 * Una riga per sport, col suo punteggio sui fogli e le regole che si giocherebbero: [regolaDi] e' il 40-40 scelto per
 * quello sport, null se non e' mai stato scelto, e allora vale [SportRegistry.defaultDeuce]; [setDi] sono i set,
 * con la stessa regola.
 */
fun LinearLayout.elencaGliSport(
    sportIds: List<String>,
    corrente: String?,
    regolaDi: (String) -> DeuceRule?,
    setDi: (String) -> SetFormat?,
    allaScelta: (String) -> Unit,
) {
    sportIds.forEach { id ->
        val riga = LayoutInflater.from(context).inflate(R.layout.item_scelta_sport, this, false)
        riga.tag = id
        riga.findViewById<FogliInMostra>(R.id.scelta_disegno).mostra(punteggioDi(id))
        val inUso = id == corrente
        riga.findViewById<TextView>(R.id.scelta_nome).text = sportLabel(context, id)
        val regole = sportRulesLine(context, id, regolaDi(id) ?: SportRegistry.defaultDeuce(id), setDi(id))
        riga.findViewById<TextView>(R.id.scelta_descrizione).text =
            if (inUso) "${context.getString(R.string.choice_in_use)} · $regole" else regole
        riga.comeOpzione(inUso)
        riga.setOnClickListener { allaScelta(id) }
        addView(riga)
    }
}

/** La scelta dello sport in un dialogo. Toccarne uno lo sceglie e chiude. */
fun Context.scegliLoSport(
    sportIds: List<String>,
    corrente: String?,
    regolaDi: (String) -> DeuceRule?,
    setDi: (String) -> SetFormat?,
    allaScelta: (String) -> Unit,
) {
    val elenco = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val margine = resources.getDimensionPixelSize(R.dimen.space_16)
    elenco.setPadding(margine, resources.getDimensionPixelSize(R.dimen.space_16), margine, 0)
    val dialogo =
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_sport_title)
            .setView(ScrollView(this).apply { addView(elenco) })
            .setNegativeButton(R.string.cancel, null)
            .create()
    elenco.elencaGliSport(sportIds, corrente, regolaDi, setDi) { id ->
        dialogo.dismiss()
        allaScelta(id)
    }
    dialogo.show()
}

/** I fogli di un aspetto, disegnati col suo tema qualunque sia quello in uso; «Come il telefono» ne mostra uno per tema. */
fun FogliInMostra.mostraLAspetto(aspetto: ScelteAspetto) {
    val scuro = Cartelli(ContextThemeWrapper(context.applicationContext, R.style.Theme_ScoreboardEssential))
    val temaChiaro = ContextThemeWrapper(context.applicationContext, R.style.Theme_ScoreboardEssential)
    temaChiaro.theme.applyStyle(R.style.ThemeOverlay_App_Chiaro, true)
    val chiaro = Cartelli(temaChiaro)
    val (primo, secondo) =
        when (aspetto) {
            ScelteAspetto.CHIARO -> chiaro to chiaro
            ScelteAspetto.SCURO -> scuro to scuro
            ScelteAspetto.COME_IL_TELEFONO -> chiaro to scuro
        }
    mostra(faccia(1, "3", primo), faccia(2, "2", secondo))
}
