package com.revanss.app

import android.app.AlertDialog
import android.app.Dialog
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import androidx.fragment.app.DialogFragment

class SourceLocaleDialogFragment : DialogFragment() {
    private lateinit var localeInput: EditText

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        localeInput = EditText(requireContext()).apply {
            hint = getString(R.string.patch_source_locale_hint)
            setText(arguments?.getString(ARG_CURRENT_LOCALE) ?: "en")
            inputType = InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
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
            parentFragmentManager.setFragmentResult(
                REQUEST_KEY,
                Bundle().apply {
                    putBoolean(RESULT_CONFIRMED, true)
                    putString(RESULT_LOCALE, locale)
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

    companion object {
        const val TAG = "source_locale"
        const val REQUEST_KEY = "source_locale_request"
        const val RESULT_CONFIRMED = "confirmed"
        const val RESULT_LOCALE = "locale"
        private const val ARG_CURRENT_LOCALE = "current_locale"

        fun newInstance(currentLocale: String?) =
            SourceLocaleDialogFragment().apply {
                arguments = Bundle().apply { putString(ARG_CURRENT_LOCALE, currentLocale ?: "en") }
            }
    }
}
