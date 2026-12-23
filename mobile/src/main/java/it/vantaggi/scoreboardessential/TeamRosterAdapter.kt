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
        holder.bind(getItem(position), mostraIRuoli)
    }

    class PlayerViewHolder(
        itemView: View,
        private val onPlayerClick: (PlayerWithRoles) -> Unit,
    ) : RecyclerView.ViewHolder(itemView) {
        private val playerNameTextView: TextView = itemView.findViewById(R.id.player_name)
        private val playerRolesGroup: ChipGroup = itemView.findViewById(R.id.player_roles)

        fun bind(
            playerWithRoles: PlayerWithRoles,
            conIRuoli: Boolean,
        ) {
            val player = playerWithRoles.player
            playerNameTextView.text = player.playerName

            playerRolesGroup.setRoles(if (conIRuoli) playerWithRoles.roles else emptyList())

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
