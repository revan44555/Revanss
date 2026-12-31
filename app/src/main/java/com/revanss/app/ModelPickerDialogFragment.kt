package com.revanss.app

import android.app.AlertDialog
import android.app.Dialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import androidx.fragment.app.DialogFragment
import com.revanss.app.analysis.ProviderModel

class ModelPickerDialogFragment : DialogFragment() {
    private var pendingQuery: String? = null

    private data class Item(val id: String, val label: String) {
        override fun toString(): String = label
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingQuery = savedInstanceState?.getString(STATE_QUERY)
            ?: arguments?.getString(ARG_CURRENT_ID).orEmpty()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = arguments ?: Bundle()
        val ids = args.getStringArrayList(ARG_IDS).orEmpty()
        val names = args.getStringArrayList(ARG_NAMES).orEmpty()
        val free = args.getBooleanArray(ARG_FREE)
        val items = ids.mapIndexed { index, id ->
            val name = names.getOrNull(index) ?: id
            val label = buildString {
                if (free?.getOrNull(index) == true) append("FREE · ")
                if (name == id) {
                    append(id)
                } else {
                    append(name).append(" (").append(id).append(")")
                }
            }
            Item(id, label)
        }
        val adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_list_item_1,
            items.toMutableList()
        )
        val input = EditText(requireContext()).apply {
            hint = getString(R.string.settings_model_search)
            setText(pendingQuery.orEmpty())
            setSelection(text.length)
            textSize = 16f
        }
        val listView = ListView(requireContext()).apply {
            this.adapter = adapter
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiTheme.dp(requireContext(), 320)
            )
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                pendingQuery = s?.toString().orEmpty()
                adapter.filter.filter(s)
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            val padding = UiTheme.dp(requireContext(), 16)
            setPadding(padding, 0, padding, 0)
            addView(input)
            addView(listView)
        }
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.settings_models_title)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        listView.setOnItemClickListener { _, _, position, _ ->
            val item = adapter.getItem(position) as? Item ?: return@setOnItemClickListener
            parentFragmentManager.setFragmentResult(
                REQUEST_KEY,
                Bundle().apply { putString(RESULT_ID, item.id) }
            )
            dismiss()
        }
        return dialog
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_QUERY, pendingQuery)
        super.onSaveInstanceState(outState)
    }

    companion object {
        const val TAG = "model_picker"
        const val REQUEST_KEY = "model_picker_request"
        const val RESULT_ID = "model_id"
        private const val ARG_IDS = "ids"
        private const val ARG_NAMES = "names"
        private const val ARG_FREE = "free"
        private const val ARG_CURRENT_ID = "current_id"
        private const val STATE_QUERY = "query"

        fun newInstance(models: List<ProviderModel>, currentId: String) =
            ModelPickerDialogFragment().apply {
                arguments = Bundle().apply {
                    putStringArrayList(ARG_IDS, ArrayList(models.map { it.id }))
                    putStringArrayList(ARG_NAMES, ArrayList(models.map { it.name }))
                    putBooleanArray(ARG_FREE, BooleanArray(models.size) { models[it].isFree })
                    putString(ARG_CURRENT_ID, currentId)
                }
            }
    }
}
