package com.revanss.app

import android.content.Context
import android.widget.LinearLayout

/** Shared view styling helpers keeping programmatic screens aligned with the XML design system. */
object UiTheme {
    fun dp(context: Context, value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    /** Standard rounded card container used by programmatic list screens. */
    fun card(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
        setBackgroundResource(R.drawable.bg_card)
    }
}
