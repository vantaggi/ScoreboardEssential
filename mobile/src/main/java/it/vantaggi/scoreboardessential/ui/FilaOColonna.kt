package it.vantaggi.scoreboardessential.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout

/**
 * Una fila di comandi che col testo grande diventa una colonna, invece di spezzare le parole. Gli stacchi fra i comandi
 * sono quelli della fila (`marginStart`): in colonna diventano sopra.
 */
class FilaOColonna
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : LinearLayout(context, attrs) {
        override fun onFinishInflate() {
            super.onFinishInflate()
            if (!inColonna(this)) return
            orientation = VERTICAL
            for (i in 0 until childCount) {
                val vista = getChildAt(i)
                vista.layoutParams =
                    (vista.layoutParams as LayoutParams).apply {
                        topMargin = marginStart
                        marginStart = 0
                        width = LayoutParams.MATCH_PARENT
                        height = LayoutParams.WRAP_CONTENT
                        weight = 0f
                    }
            }
        }

        companion object {
            /** Dal 150% in su, o prima su uno schermo stretto, due o tre parole affiancate non ci stanno piu'. */
            private const val SCALA_IN_COLONNA = 1.5f
            private const val LARGHEZZA_PER_AFFIANCARE = 260f

            fun inColonna(vista: View): Boolean =
                vista.resources.configuration.run {
                    fontScale >= SCALA_IN_COLONNA || screenWidthDp / fontScale < LARGHEZZA_PER_AFFIANCARE
                }
        }
    }
