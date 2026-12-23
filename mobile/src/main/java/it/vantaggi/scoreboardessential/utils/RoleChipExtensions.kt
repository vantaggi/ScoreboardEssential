package it.vantaggi.scoreboardessential.utils

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import androidx.annotation.ColorInt
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import it.vantaggi.scoreboardessential.R
import it.vantaggi.scoreboardessential.database.Role

/**
 * I chip dei ruoli di un giocatore: la sigla (POR, DC...) con il nome intero per TalkBack, solo bordo
 * e testo come ogni badge. Un giocatore senza ruoli non ha chip: e' il nome e basta.
 */
/** [inchiostro]: su un foglio colorato il ruolo e' solo testo e contorno, nell'inchiostro del foglio. */
fun ChipGroup.setRoles(
    roles: List<Role>,
    @ColorInt inchiostro: Int? = null,
) {
    removeAllViews()

    val inflater = LayoutInflater.from(context)
    roles.forEach { role ->
        val chip = inflater.inflate(R.layout.view_role_chip, this, false) as Chip
        chip.text = RoleUtils.getRoleAbbreviation(context, role.name)
        chip.contentDescription = RoleUtils.nome(context, role.name)
        if (inchiostro != null) {
            chip.setTextColor(inchiostro)
            chip.chipBackgroundColor = ColorStateList.valueOf(Color.TRANSPARENT)
            chip.chipStrokeColor = ColorStateList.valueOf(inchiostro)
        }
        addView(chip)
    }
}
