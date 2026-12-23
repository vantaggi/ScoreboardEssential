package it.vantaggi.scoreboardessential.ui.statistics

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.domain.model.PlayerStatsDTO

/** [onPlayerClick] apre la scheda del giocatore: la riga si tocca e la freccia lo dice. */
class StatisticsAdapter(
    private val onPlayerClick: (Int) -> Unit = {},
) : ListAdapter<PlayerStatsDTO, StatisticsAdapter.ViewHolder>(DiffCallback()) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): ViewHolder {
        val view =
            LayoutInflater
                .from(parent.context)
                .inflate(R.layout.item_player_stat, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(
        holder: ViewHolder,
        position: Int,
    ) {
        val item = getItem(position)
        holder.bind(item, position)
        holder.itemView.setOnClickListener { onPlayerClick(item.playerId) }
    }

    /**
     * Una riga e' i gol, grandi in testa, il nome e le presenze. Il primo si riconosce dal posto e dal numero:
     * nessun colore. Il rango non e' a vista ma TalkBack lo sente nella descrizione della riga.
     */
    class ViewHolder(
        itemView: View,
    ) : RecyclerView.ViewHolder(itemView) {
        private val nameTextView: TextView = itemView.findViewById(R.id.text_player_name)
        private val suQuanteTextView: TextView = itemView.findViewById(R.id.text_su_quante)
        private val goalsTextView: TextView = itemView.findViewById(R.id.text_goals)

        fun bind(
            item: PlayerStatsDTO,
            position: Int,
        ) {
            val rank = position + 1
            val resources = itemView.resources
            nameTextView.text = item.playerName
            val gol = resources.getQuantityString(R.plurals.stats_goals, item.goals, item.goals)
            goalsTextView.text = item.goals.toString()
            val presenze = resources.getQuantityString(R.plurals.stats_appearances, item.appearances, item.appearances)
            suQuanteTextView.text = presenze
            itemView.contentDescription = resources.getString(R.string.stats_row_description, rank, item.playerName, gol, presenze)
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<PlayerStatsDTO>() {
        override fun areItemsTheSame(
            oldItem: PlayerStatsDTO,
            newItem: PlayerStatsDTO,
        ): Boolean = oldItem.playerId == newItem.playerId

        override fun areContentsTheSame(
            oldItem: PlayerStatsDTO,
            newItem: PlayerStatsDTO,
        ): Boolean = oldItem == newItem
    }
}
