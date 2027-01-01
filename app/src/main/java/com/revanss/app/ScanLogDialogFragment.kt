package com.revanss.app

import android.app.AlertDialog
import android.app.Dialog
import android.content.DialogInterface
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.os.Bundle
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.DialogFragment

class ScanLogDialogFragment : DialogFragment() {
    private var pendingContent: String? = null
    private var dialogText: TextView? = null
    private var scrollView: ScrollView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (pendingContent == null) {
            pendingContent = savedInstanceState?.getString(STATE_CONTENT)
                ?: arguments?.getString(ARG_CONTENT).orEmpty()
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val view = layoutInflater.inflate(R.layout.dialog_scan_log, null)
        dialogText = view.findViewById(R.id.scanLogDialogText)
        scrollView = view.findViewById(R.id.scanLogScrollView)
        dialogText?.typeface = Typeface.MONOSPACE
        dialogText?.text = styled(pendingContent.orEmpty(), view.context)
        return AlertDialog.Builder(requireContext())
            .setTitle(R.string.scan_log_title)
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .create()
    }

    fun updateLog(content: String) {
        pendingContent = content
        dialogText?.let { text -> text.text = styled(content, text.context) }
        scrollView?.let { scroll ->
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    /**
     * Colours each step line by its state so the log can be scanned at a glance:
     * green = done, red = failed, amber = running, grey = waiting; detail lines are muted.
     */
    private fun styled(content: String, context: android.content.Context): CharSequence {
        val builder = SpannableStringBuilder(content)
        var offset = 0
        content.split('\n').forEach { line ->
            val colorRes = when {
                line.startsWith("✓") -> R.color.revanss_success
                line.startsWith("✗") -> R.color.revanss_error
                line.startsWith("▶") -> R.color.revanss_accent
                line.startsWith("○") -> R.color.revanss_pending
                line.startsWith("     ") -> R.color.revanss_text_secondary
                else -> null
            }
            if (colorRes != null && line.isNotEmpty()) {
                builder.setSpan(
                    ForegroundColorSpan(context.getColor(colorRes)),
                    offset,
                    offset + line.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            offset += line.length + 1
        }
        return builder
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_CONTENT, pendingContent.orEmpty())
        super.onSaveInstanceState(outState)
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        dialogText = null
        scrollView = null
    }

    override fun onDestroyView() {
        dialogText = null
        scrollView = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_CONTENT = "content"
        private const val STATE_CONTENT = "content"

        fun newInstance(content: String) = ScanLogDialogFragment().apply {
            arguments = Bundle().apply { putString(ARG_CONTENT, content) }
        }
    }
}
