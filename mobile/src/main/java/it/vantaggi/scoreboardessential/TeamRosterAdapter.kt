package it.vantaggi.scoreboardessential

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.ChipGroup
import it.vantaggi.scoreboardessential.database.PlayerWithRoles
import it.vantaggi.scoreboardessential.utils.setRoles

class TeamRosterAdapter(
    private val onPlayerClick: (PlayerWithRoles) -> Unit,
) : ListAdapter<PlayerWithRoles, TeamRosterAdapter.PlayerViewHolder>(PlayerDiffCallback()) {
    /** Portiere, terzino e gli altri sono ruoli del calcio: nel padel e nel tennis la rosa mostra solo i nomi. */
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
        private val playerRolesGroup: ChipGroup = itemView.findViewById(R.id.player_roles)

        fun bind(
            playerWithRoles: PlayerWithRoles,
            conIRuoli: Boolean,
            inchiostro: Int?,
            gol: Int,
        ) {
            val player = playerWithRoles.player
            playerNameTextView.text = player.playerName

            playerRolesGroup.setRoles(if (conIRuoli) playerWithRoles.roles else emptyList(), inchiostro)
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
