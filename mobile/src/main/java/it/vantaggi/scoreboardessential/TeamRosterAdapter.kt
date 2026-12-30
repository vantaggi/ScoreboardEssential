package it.vantaggi.scoreboardessential

import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.TextAppearanceSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.utils.RoleUtils

class TeamRosterAdapter(
    private val onPlayerClick: (PlayerWithRoles) -> Unit,
) : ListAdapter<PlayerWithRoles, TeamRosterAdapter.PlayerViewHolder>(PlayerDiffCallback()) {
    /** I ruoli sono del calcio, e solo col portiere fisso: chi gira in porta non ha un posto suo (scelta di Cioti). */
    var mostraIRuoli: Boolean = true
        set(valore) {
            if (field == valore) return
            field = valore
            notifyItemRangeChanged(0, itemCount)
        }

    /** L'inchiostro del foglio della squadra: nome, ruoli e gol si scrivono con quello. */
    var inchiostro: Int? = null
        set(valore) {
            if (field == valore) return
            field = valore
            notifyItemRangeChanged(0, itemCount)
        }

    /** I gol di questa partita per giocatore, solo nel calcio. */
    var gol: Map<Int, Int> = emptyMap()
        set(valore) {
            if (field == valore) return
            field = valore
            notifyItemRangeChanged(0, itemCount)
        }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): PlayerViewHolder {
        val view =
            LayoutInflater
                .from(parent.context)
                .inflate(R.layout.team_player_item, parent, false)
        return PlayerViewHolder(view, onPlayerClick)
    }

    override fun onBindViewHolder(
        holder: PlayerViewHolder,
        position: Int,
    ) {
        val giocatore = getItem(position)
        holder.bind(giocatore, mostraIRuoli, inchiostro, gol[giocatore.player.playerId] ?: 0)
    }

    class PlayerViewHolder(
        itemView: View,
        private val onPlayerClick: (PlayerWithRoles) -> Unit,
    ) : RecyclerView.ViewHolder(itemView) {
        private val playerNameTextView: TextView = itemView.findViewById(R.id.player_name)
        private val golTextView: TextView = itemView.findViewById(R.id.player_goals)

        fun bind(
            playerWithRoles: PlayerWithRoles,
            conIRuoli: Boolean,
            inchiostro: Int?,
            gol: Int,
        ) {
            val player = playerWithRoles.player
            // Il primo ruolo e' il principale, come nel modulo; gli altri stanno nella pagina Giocatori.
            val ruolo = if (conIRuoli) playerWithRoles.roles.firstOrNull()?.name else null
            playerNameTextView.text = if (ruolo == null) player.playerName else colRuolo(player.playerName, ruolo, inchiostro)
            playerNameTextView.contentDescription =
                ruolo?.let {
                    itemView.context.getString(
                        R.string.player_with_role,
                        player.playerName,
                        RoleUtils.nome(itemView.context, it),
                    )
                }
            golTextView.visibility = if (gol > 0) View.VISIBLE else View.GONE
            golTextView.text = gol.toString()
            golTextView.contentDescription = itemView.resources.getQuantityString(R.plurals.player_goals_in_match, gol, gol)
            inchiostro?.let {
                playerNameTextView.setTextColor(it)
                golTextView.setTextColor(it)
            }

            itemView.setOnClickListener {
                onPlayerClick(playerWithRoles)
            }
        }

        /** "Anna · POR", la sigla piu' piccola: nello stesso testo va a capo col nome e non gli toglie larghezza. */
        private fun colRuolo(
            nome: String,
            ruolo: String,
            inchiostro: Int?,
        ): CharSequence {
            val contesto = itemView.context
            val testo = SpannableString(contesto.getString(R.string.player_with_role, nome, RoleUtils.getRoleAbbreviation(contesto, ruolo)))
            testo.setSpan(TextAppearanceSpan(contesto, R.style.TextAppearance_App_Caption), nome.length, testo.length, 0)
            inchiostro?.let { testo.setSpan(ForegroundColorSpan(it), nome.length, testo.length, 0) }
            return testo
        }
    }

    class PlayerDiffCallback : DiffUtil.ItemCallback<PlayerWithRoles>() {
        override fun areItemsTheSame(
            oldItem: PlayerWithRoles,
            newItem: PlayerWithRoles,
        ): Boolean = oldItem.player.playerId == newItem.player.playerId

        override fun areContentsTheSame(
            oldItem: PlayerWithRoles,
            newItem: PlayerWithRoles,
        ): Boolean = oldItem == newItem
    }
}
