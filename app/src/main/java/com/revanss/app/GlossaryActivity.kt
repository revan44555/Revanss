package com.revanss.app

import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.revanss.app.analysis.GlossaryDatabase
import com.revanss.app.analysis.GlossaryEngine
import com.revanss.app.analysis.GlossaryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

/** Per-game glossary management: draft, approve, reject and delete terms per locale pair. */
class GlossaryActivity : ComponentActivity() {
    private lateinit var repository: GlossaryRepository
    private lateinit var sourceLocale: EditText
    private lateinit var targetLocale: EditText
    private lateinit var sourceTerm: EditText
    private lateinit var targetTerm: EditText
    private lateinit var categoryField: EditText
    private lateinit var definitionField: EditText
    private lateinit var contextField: EditText
    private lateinit var forbiddenVariantsField: EditText
    private lateinit var preserveAsIsBox: CheckBox
    private lateinit var caseSensitiveBox: CheckBox
    private lateinit var resultText: TextView
    private lateinit var entriesContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = GlossaryRepository(
            GlossaryDatabase.getInstance(applicationContext).glossaryDao()
        )
        setContentView(R.layout.activity_glossary)
        bindViews()
        refreshEntries()
    }

    private fun bindViews() {
        sourceLocale = findViewById(R.id.sourceLocale)
        targetLocale = findViewById(R.id.targetLocale)
        sourceTerm = findViewById(R.id.sourceTerm)
        targetTerm = findViewById(R.id.targetTerm)
        categoryField = findViewById(R.id.categoryField)
        definitionField = findViewById(R.id.definitionField)
        contextField = findViewById(R.id.contextField)
        forbiddenVariantsField = findViewById(R.id.forbiddenVariantsField)
        preserveAsIsBox = findViewById(R.id.preserveAsIsBox)
        caseSensitiveBox = findViewById(R.id.caseSensitiveBox)
        resultText = findViewById(R.id.resultText)
        entriesContainer = findViewById(R.id.entriesContainer)

        findViewById<Button>(R.id.saveEntryButton).setOnClickListener { saveEntry() }
        findViewById<Button>(R.id.refreshEntriesButton).setOnClickListener { refreshEntries() }
    }

    private fun saveEntry() {
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        val source = sourceTerm.text.toString()
        val target = targetTerm.text.toString()
        if (from.isBlank() || to.isBlank() || source.isBlank()) {
            message(getString(R.string.glossary_required_fields))
            return
        }
        val entry = GlossaryEngine.Entry(
            id = UUID.randomUUID().toString(),
            sourceLocale = from,
            targetLocale = to,
            sourceTerm = source,
            targetTerm = target,
            category = categoryField.text.toString().trim().ifBlank { "GENERAL" },
            definition = definitionField.text.toString(),
            context = contextField.text.toString(),
            preserveAsIs = preserveAsIsBox.isChecked,
            forbiddenVariants = forbiddenVariantsField.text.toString().lines()
                .map { it.trim() }.filter { it.isNotEmpty() },
            caseSensitive = caseSensitiveBox.isChecked
        )
        lifecycleScope.launch {
            runCatchingCancellable { repository.add(entry) }
                .onSuccess {
                    message(getString(R.string.glossary_saved_as_draft))
                    resetEditor()
                    refreshEntries()
                }
                .onFailure { message(getString(R.string.glossary_save_failed, it.message ?: "")) }
        }
    }

    private fun resetEditor() {
        sourceTerm.text.clear()
        targetTerm.text.clear()
        definitionField.text.clear()
        contextField.text.clear()
        forbiddenVariantsField.text.clear()
        preserveAsIsBox.isChecked = false
        caseSensitiveBox.isChecked = false
    }

    private fun refreshEntries() {
        if (!::entriesContainer.isInitialized) return
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        lifecycleScope.launch {
            runCatchingCancellable { repository.list(from, to) }
                .onSuccess { entries ->
                    entriesContainer.removeAllViews()
                    if (entries.isEmpty()) {
                        entriesContainer.addView(TextView(this@GlossaryActivity).apply {
                            text = getString(R.string.glossary_empty)
                        })
                    }
                    entries.forEach { renderEntry(it) }
                }
                .onFailure { message(getString(R.string.glossary_load_failed, it.message ?: "")) }
        }
    }

    private fun renderEntry(entry: GlossaryEngine.Entry) {
        val card = UiTheme.card(this)
        val details = buildString {
            append(entry.sourceTerm).append(" → ").append(entry.targetTerm)
            append('\n').append(entry.status).append(" · ").append(entry.category)
            if (entry.preserveAsIs) append('\n').append(getString(R.string.glossary_preserved))
            if (entry.forbiddenVariants.isNotEmpty()) {
                append('\n').append(getString(R.string.glossary_forbidden_shown, entry.forbiddenVariants.joinToString(", ")))
            }
        }
        card.addView(TextView(this).apply {
            text = details
            textSize = 14f
        })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        if (entry.status != GlossaryEngine.Status.APPROVED) {
            actions.addView(Button(this).apply {
                text = getString(R.string.glossary_approve)
                setOnClickListener { changeStatus(entry.id, GlossaryEngine.Status.APPROVED) }
            })
        }
        if (entry.status == GlossaryEngine.Status.APPROVED) {
            actions.addView(Button(this).apply {
                text = getString(R.string.glossary_revoke_approval)
                setOnClickListener { changeStatus(entry.id, GlossaryEngine.Status.DRAFT) }
            })
        }
        if (entry.status != GlossaryEngine.Status.REJECTED) {
            actions.addView(Button(this).apply {
                text = getString(R.string.glossary_reject)
                setOnClickListener { changeStatus(entry.id, GlossaryEngine.Status.REJECTED) }
            })
        }
        actions.addView(Button(this).apply {
            text = getString(R.string.glossary_delete)
            setOnClickListener { deleteEntry(entry.id) }
        })
        card.addView(actions)
        entriesContainer.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })
    }

    private fun changeStatus(id: String, status: GlossaryEngine.Status) {
        lifecycleScope.launch {
            runCatchingCancellable { repository.setStatus(id, status) }
                .onSuccess { updated ->
                    val text = when {
                        !updated -> getString(R.string.glossary_not_found)
                        status == GlossaryEngine.Status.APPROVED -> getString(R.string.glossary_approved)
                        status == GlossaryEngine.Status.REJECTED -> getString(R.string.glossary_rejected)
                        else -> getString(R.string.glossary_approval_revoked)
                    }
                    message(text)
                    refreshEntries()
                }
                .onFailure { message(getString(R.string.glossary_status_failed, it.message ?: "")) }
        }
    }

    private fun deleteEntry(id: String) {
        lifecycleScope.launch {
            runCatchingCancellable { repository.remove(id) }
                .onSuccess { refreshEntries() }
                .onFailure { message(getString(R.string.glossary_delete_failed, it.message ?: "")) }
        }
    }

    /** Preserve coroutine cancellation instead of turning it into a user-visible operation failure. */
    private suspend fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }

    private fun message(value: String) {
        resultText.text = value
        Toast.makeText(this, value, Toast.LENGTH_LONG).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
