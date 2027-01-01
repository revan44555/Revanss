package com.revanss.app.log

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import com.revanss.app.R
import com.revanss.app.analysis.Diagnostics
import com.revanss.app.analysis.LogLevel
import com.revanss.app.analysis.LogRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Live, filterable view of [AppLog]. New records glide in, the feed follows them while "Canlı" is on,
 * and each entry expands in place to show its details.
 */
class LogActivity : FragmentActivity() {
    private lateinit var logScroll: ScrollView
    private lateinit var logList: LinearLayout
    private lateinit var countText: TextView
    private lateinit var statusText: TextView
    private lateinit var liveButton: Button
    private lateinit var filterButtons: Map<LogLevel?, Button>

    private var minLevel: LogLevel? = null
    private var live = true
    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())

    private val listener: (LogRecord) -> Unit = { record ->
        mainHandler.post { onLiveRecord(record) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_log)
        logScroll = findViewById(R.id.logScroll)
        logList = findViewById(R.id.logList)
        countText = findViewById(R.id.logCountText)
        statusText = findViewById(R.id.logStatusText)
        liveButton = findViewById(R.id.liveToggleButton)
        filterButtons = mapOf(
            null to findViewById(R.id.filterAllButton),
            LogLevel.INFO to findViewById(R.id.filterInfoButton),
            LogLevel.WARN to findViewById(R.id.filterWarnButton),
            LogLevel.ERROR to findViewById(R.id.filterErrorButton)
        )

        findViewById<Button>(R.id.logBackButton).setOnClickListener { finish() }
        filterButtons.forEach { (level, button) ->
            button.setOnClickListener {
                Diagnostics.debug("ui", "Günlük filtresi: ${level?.name ?: "TÜMÜ"}")
                minLevel = level
                renderAll()
            }
        }
        liveButton.setOnClickListener {
            live = !live
            Diagnostics.debug("ui", "Günlük canlı akış: ${if (live) "açık" else "kapalı"}")
            updateLiveUi()
            if (live) scrollToEnd()
        }
        findViewById<Button>(R.id.logCopyButton).setOnClickListener { copyLog() }
        findViewById<Button>(R.id.logShareButton).setOnClickListener { shareLog() }
        findViewById<Button>(R.id.logClearButton).setOnClickListener { confirmClear() }

        renderAll()
        updateLiveUi()
        Diagnostics.debug("ui", "Günlük ekranı açıldı")
    }

    override fun onStart() {
        super.onStart()
        AppLog.addListener(listener)
    }

    override fun onStop() {
        AppLog.removeListener(listener)
        super.onStop()
    }

    private fun visibleRecords(): List<LogRecord> = AppLog.snapshot().filter { record ->
        minLevel == null || record.level.ordinal >= minLevel!!.ordinal
    }

    /** Full redraw without animation: used on open and when the filter changes. */
    private fun renderAll() {
        val records = visibleRecords()
        logList.removeAllViews()
        if (records.isEmpty()) {
            logList.addView(emptyView())
        } else {
            records.forEach { logList.addView(entryView(it)) }
        }
        updateFilterUi()
        updateCount()
        scrollToEnd()
    }

    private fun onLiveRecord(record: LogRecord) {
        if (!live) {
            updateCount()
            return
        }
        val matches = minLevel == null || record.level.ordinal >= minLevel!!.ordinal
        if (matches) {
            if (logList.childCount == 1 && logList.getChildAt(0).tag == EMPTY_TAG) logList.removeAllViews()
            val view = entryView(record)
            logList.addView(view)
            animateIn(view)
            while (logList.childCount > AppLog.MAX_MEMORY_RECORDS) logList.removeViewAt(0)
            scrollToEnd()
        }
        updateCount()
    }

    private fun updateCount() {
        countText.text = getString(R.string.log_count, visibleRecords().size, AppLog.snapshot().size)
    }

    private fun updateFilterUi() {
        filterButtons.forEach { (level, button) ->
            val selected = level == minLevel
            button.setTextColor(getColor(if (selected) R.color.revanss_on_accent else R.color.revanss_primary))
            button.backgroundTintList = android.content.res.ColorStateList.valueOf(
                getColor(if (selected) R.color.revanss_accent else R.color.revanss_surface_high)
            )
        }
    }

    private fun updateLiveUi() {
        liveButton.setText(if (live) R.string.log_live_on else R.string.log_live_off)
        liveButton.setTextColor(getColor(if (live) R.color.revanss_success else R.color.revanss_text_secondary))
        statusText.setText(if (live) R.string.log_live_status_on else R.string.log_live_status_off)
    }

    private fun scrollToEnd() {
        if (!live) return
        logScroll.post { logScroll.smoothScrollTo(0, logList.height) }
    }

    private fun animateIn(view: View) {
        view.alpha = 0f
        view.translationY = dp(18).toFloat()
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(260L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun emptyView(): TextView = TextView(this).apply {
        tag = EMPTY_TAG
        text = getString(R.string.log_empty)
        setTextColor(getColor(R.color.revanss_text_secondary))
        gravity = Gravity.CENTER
        setPadding(0, dp(40), 0, dp(40))
    }

    /** One record as a card: time, level pill, category, message; details expand on tap. */
    private fun entryView(record: LogRecord): LinearLayout {
        val levelColor = colorFor(record.level)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(getColor(R.color.revanss_surface_high))
                setStroke(dp(1), withAlpha(levelColor, 0x66))
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(8)) }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = timeFormat.format(Date(record.epochMillis))
            setTextColor(getColor(R.color.revanss_text_secondary))
            textSize = 11f
            typeface = Typeface.MONOSPACE
        })
        header.addView(TextView(this).apply {
            text = levelLabel(record.level)
            setTextColor(levelColor)
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(withAlpha(levelColor, 0x33))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(10), 0, 0, 0) }
        })
        header.addView(TextView(this).apply {
            text = record.category
            setTextColor(getColor(R.color.revanss_text_secondary))
            textSize = 11f
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        card.addView(header)

        card.addView(TextView(this).apply {
            text = record.message
            setTextColor(getColor(R.color.revanss_primary))
            textSize = 14f
            setPadding(0, dp(6), 0, 0)
        })

        val details = record.details
        if (!details.isNullOrBlank()) {
            val detailView = TextView(this).apply {
                text = details
                setTextColor(getColor(R.color.revanss_text_secondary))
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTextIsSelectable(true)
                setPadding(0, dp(8), 0, 0)
                visibility = View.GONE
            }
            card.addView(detailView)
            card.addView(TextView(this).apply {
                text = getString(R.string.log_details_hint)
                setTextColor(levelColor)
                textSize = 11f
                setPadding(0, dp(6), 0, 0)
            })
            card.setOnClickListener {
                val expanding = detailView.visibility != View.VISIBLE
                detailView.visibility = if (expanding) View.VISIBLE else View.GONE
                (card.getChildAt(card.childCount - 1) as TextView).text =
                    getString(if (expanding) R.string.log_details_collapse else R.string.log_details_hint)
            }
        }
        return card
    }

    private fun levelLabel(level: LogLevel): String = getString(
        when (level) {
            LogLevel.DEBUG -> R.string.log_level_debug
            LogLevel.INFO -> R.string.log_level_info
            LogLevel.WARN -> R.string.log_level_warn
            LogLevel.ERROR -> R.string.log_level_error
        }
    )

    private fun colorFor(level: LogLevel): Int = getColor(
        when (level) {
            LogLevel.DEBUG -> R.color.revanss_pending
            LogLevel.INFO -> R.color.revanss_teal
            LogLevel.WARN -> R.color.revanss_accent
            LogLevel.ERROR -> R.color.revanss_error
        }
    )

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    private fun copyLog() {
        val text = AppLog.exportText(300)
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Revanss log", text))
        Diagnostics.debug("ui", "Günlük panoya kopyalandı")
        Toast.makeText(this, R.string.log_copied, Toast.LENGTH_SHORT).show()
    }

    private fun shareLog() {
        Diagnostics.debug("ui", "Günlük paylaşıldı")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.log_title))
            putExtra(Intent.EXTRA_TEXT, AppLog.exportText(200))
        }
        startActivity(Intent.createChooser(intent, getString(R.string.log_share_title)))
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setTitle(R.string.log_clear_title)
            .setMessage(R.string.log_clear_message)
            .setNegativeButton(R.string.log_cancel, null)
            .setPositiveButton(R.string.log_clear) { _, _ ->
                AppLog.clear()
                Diagnostics.info("ui", "Günlük kullanıcı tarafından temizlendi")
                renderAll()
                Toast.makeText(this, R.string.log_cleared, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val EMPTY_TAG = "log_empty"
    }
}
