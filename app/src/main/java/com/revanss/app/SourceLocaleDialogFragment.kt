package com.revanss.app

import android.app.AlertDialog
import android.app.Dialog
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import androidx.fragment.app.DialogFragment
import com.revanss.app.analysis.ProjectMetadataRepository

enum class SourceLocaleAction {
    PREPARE_PATCH,
    IMPORT_TM
}

class SourceLocaleDialogFragment : DialogFragment() {
    private lateinit var localeInput: EditText
    private var pendingLocale: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingLocale = savedInstanceState?.getString(STATE_LOCALE)
            ?: arguments?.getString(ARG_CURRENT_LOCALE)
            ?: "en"
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        localeInput = EditText(requireContext()).apply {
            hint = getString(R.string.patch_source_locale_hint)
            setText(pendingLocale.orEmpty())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSelection(text.length)
        }
        return AlertDialog.Builder(requireContext())
            .setTitle(R.string.patch_source_locale_title)
            .setMessage(R.string.patch_source_locale_message)
            .setView(localeInput)
            .setPositiveButton(R.string.patch_confirm, null)
            .setNegativeButton(R.string.patch_cancel, null)
            .create()
    }

    override fun onStart() {
        super.onStart()
        (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val locale = localeInput.text.toString().trim()
            if (locale.isEmpty()) {
                localeInput.error = getString(R.string.patch_locale_required)
                return@setOnClickListener
            }
            val canonicalLocale = try {
                ProjectMetadataRepository.canonicalSourceLocale(locale)
            } catch (error: Exception) {
                localeInput.error = error.message ?: getString(R.string.patch_locale_required)
                return@setOnClickListener
            }
            parentFragmentManager.setFragmentResult(
                REQUEST_KEY,
                Bundle().apply {
                    putBoolean(RESULT_CONFIRMED, true)
                    putString(RESULT_LOCALE, canonicalLocale)
                    putString(RESULT_ACTION, arguments?.getString(ARG_ACTION) ?: SourceLocaleAction.PREPARE_PATCH.name)
                }
            )
            dismiss()
        }
        (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener {
            parentFragmentManager.setFragmentResult(
                REQUEST_KEY,
                Bundle().apply { putBoolean(RESULT_CONFIRMED, false) }
            )
            dismiss()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::localeInput.isInitialized) {
            pendingLocale = localeInput.text.toString()
        }
        outState.putString(STATE_LOCALE, pendingLocale)
        super.onSaveInstanceState(outState)
    }

    companion object {
        const val TAG = "source_locale"
        const val REQUEST_KEY = "source_locale_request"
        const val RESULT_CONFIRMED = "confirmed"
        const val RESULT_LOCALE = "locale"
        const val RESULT_ACTION = "action"
        private const val ARG_CURRENT_LOCALE = "current_locale"
        private const val ARG_ACTION = "action"
        private const val STATE_LOCALE = "pending_locale"

        fun newInstance(
            currentLocale: String?,
            action: SourceLocaleAction = SourceLocaleAction.PREPARE_PATCH
        ) = SourceLocaleDialogFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_CURRENT_LOCALE, currentLocale ?: "en")
                putString(ARG_ACTION, action.name)
            }
        }
    }
}
