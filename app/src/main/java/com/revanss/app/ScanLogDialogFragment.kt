package com.revanss.app

import android.app.AlertDialog
import android.app.Dialog
import android.content.DialogInterface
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
        dialogText?.text = pendingContent.orEmpty()
        return AlertDialog.Builder(requireContext())
            .setTitle(R.string.scan_log_title)
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .create()
    }

    fun updateLog(content: String) {
        pendingContent = content
        dialogText?.text = content
        scrollView?.let { scroll ->
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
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
