package it.vantaggi.scoreboardessential

import android.content.Context
import android.text.SpannableString
import android.text.style.TextAppearanceSpan
import it.vantaggi.scoreboardessential.core.ClockMode
import it.vantaggi.scoreboardessential.core.DeuceRule
import it.vantaggi.scoreboardessential.core.RacketRules
import it.vantaggi.scoreboardessential.core.SetFormat
import it.vantaggi.scoreboardessential.core.SportRegistry

/**
 * Il nome leggibile di uno sport. Uno sport senza etichetta ripiega sul proprio id.
 *
 * Il registro delle regole vive in :core e puo' guadagnare uno sport prima che ne arrivi la
 * traduzione: in quel caso si legge "volley" invece di far crashare la schermata.
 *
 * Sta qui e non dentro una schermata perche' ora lo usano in due: le impostazioni, che lo mettono
 * nel menu a tendina, e [MainViewModel], che lo spedisce all'orologio -- il quale non puo'
 * tradurre niente, non conoscendo :core.
 */
fun sportLabel(
    context: Context,
    sportId: String,
): String =
    when (sportId) {
        SportRegistry.FOOTBALL -> context.getString(R.string.sport_football)
        SportRegistry.PADEL -> context.getString(R.string.sport_padel)
        SportRegistry.TENNIS -> context.getString(R.string.sport_tennis)
        else -> sportId
    }

/**
 * Il nome di una regola del 40-40 come lo legge chi sceglie: lo usano le impostazioni e [MainViewModel],
 * che lo spedisce all'orologio insieme agli sport.
 */
fun deuceLabel(
    context: Context,
    regola: DeuceRule,
): String =
    context.getString(
        when (regola) {
            DeuceRule.GOLDEN_POINT -> R.string.deuce_option_golden_point
            DeuceRule.KILLER_POINT -> R.string.deuce_option_killer_point
            DeuceRule.ADVANTAGE -> R.string.deuce_option_advantage
        },
    )

/** Il nome della regola e, sotto e piu' piccolo, cosa succede: chi non conosce il killer point sceglie lo stesso. */
fun deuceSpiegata(
    context: Context,
    regola: DeuceRule,
): CharSequence {
    val nome = deuceLabel(context, regola)
    val spiegazione =
        when (regola) {
            DeuceRule.GOLDEN_POINT -> R.string.deuce_about_golden_point
            DeuceRule.KILLER_POINT -> R.string.deuce_about_killer_point
            DeuceRule.ADVANTAGE -> R.string.deuce_about_advantage
        }
    return conSpiegazione(context, nome, context.getString(spiegazione))
}

/** Il nome di un formato dei set, come lo legge chi sceglie: sul telefono e, tradotto da qui, al polso. */
fun setFormatLabel(
    context: Context,
    formato: SetFormat,
): String =
    when (formato) {
        SetFormat.ONE -> context.getString(R.string.rules_single_set)
        SetFormat.BEST_OF_3, SetFormat.BEST_OF_5 -> context.getString(R.string.sets_option_best_of, formato.sets)
        SetFormat.BEST_OF_3_SUPER -> context.getString(R.string.sets_option_super)
    }

/** Il nome del formato e, sotto, quando finisce la partita: come [deuceSpiegata]. */
fun setSpiegati(
    context: Context,
    formato: SetFormat,
): CharSequence =
    conSpiegazione(
        context,
        setFormatLabel(context, formato),
        when (formato) {
            SetFormat.ONE -> {
                context.getString(R.string.sets_about_single)
            }

            SetFormat.BEST_OF_3, SetFormat.BEST_OF_5 -> {
                context.getString(R.string.sets_about_best_of, formato.sets / 2 + 1)
            }

            SetFormat.BEST_OF_3_SUPER -> {
                context.getString(R.string.sets_about_super, formato.finalTieBreakTo)
            }
        },
    )

private fun conSpiegazione(
    context: Context,
    nome: String,
    spiegazione: String,
): CharSequence {
    val testo = SpannableString(nome + "\n" + spiegazione)
    testo.setSpan(TextAppearanceSpan(context, R.style.TextAppearance_App_Caption), nome.length, testo.length, 0)
    return testo
}

/**
 * La riga delle regole che il motore applica, per sapere PRIMA del primo 40-40 cosa succede: «Set
 * unico · punto secco sul 40-40 · tie-break a 7», «Cronometro · cambio portiere».
 *
 * Si compone da [SportRegistry] e dalle capacita' dello sport, non da un testo per sport: la riga
 * non puo' dire una regola diversa da quella che il motore arbitra, e un quarto sport con
 * racchetta la ha gia' scritta. Le parole sono risorse, i numeri e i simboli no.
 */
fun sportRulesLine(
    context: Context,
    sportId: String,
    deuce: DeuceRule? = null,
    set: SetFormat? = null,
): String {
    val regole = SportRegistry.forMatch(sportId, deuce = deuce, setFormat = set)
    val pezzi = mutableListOf<String>()
    if (regole is RacketRules) {
        val config = regole.config
        pezzi.add(
            when {
                config.sets <= 1 -> context.getString(R.string.rules_single_set)
                config.finalTieBreakTo > 0 -> context.getString(R.string.rules_super_tiebreak, config.finalTieBreakTo)
                else -> context.resources.getQuantityString(R.plurals.rules_best_of, config.sets, config.sets)
            },
        )
        pezzi.add(
            context.getString(
                when (config.deuce) {
                    DeuceRule.GOLDEN_POINT -> R.string.rules_golden_point
                    DeuceRule.KILLER_POINT -> R.string.rules_killer_point
                    DeuceRule.ADVANTAGE -> R.string.rules_advantage
                },
            ),
        )
        if (config.tieBreak) pezzi.add(context.getString(R.string.rules_tiebreak_to, config.tieBreakTo))
    } else {
        if (regole.capabilities.clock == ClockMode.COUNT_UP) pezzi.add(context.getString(R.string.rules_stopwatch))
        if (regole.capabilities.hasAuxCountdown) pezzi.add(context.getString(R.string.rules_keeper_change))
    }
    return pezzi.joinToString(" · ")
}
