package com.revanss.app

import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.revanss.app.analysis.TranslationMemoryDatabase
import com.revanss.app.analysis.TranslationMemoryEngine
import com.revanss.app.analysis.TranslationMemoryRepository
import kotlinx.coroutines.launch
import java.util.UUID

class TranslationMemoryActivity : ComponentActivity() {
    private lateinit var repository: TranslationMemoryRepository
    private lateinit var sourceLocale: EditText
    private lateinit var targetLocale: EditText
    private lateinit var sourceText: EditText
    private lateinit var targetText: EditText
    private lateinit var resourceId: EditText
    private lateinit var resultText: TextView
    private lateinit var segmentsContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = TranslationMemoryRepository(
            TranslationMemoryDatabase.getInstance(applicationContext).translationMemoryDao()
        )
        buildScreen()
        refreshSegments()
    }

    private fun buildScreen() {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(24))
        }
        scroll.addView(root)
        setContentView(scroll)

        root.addView(TextView(this).apply {
            text = getString(R.string.tm_title)
            textSize = 24f
            setTextColor(0xff263238.toInt())
        })
        root.addView(TextView(this).apply {
            text = getString(R.string.tm_description)
            textSize = 14f
        })

        sourceLocale = field(root, R.string.tm_source_locale, "en")
        targetLocale = field(root, R.string.tm_target_locale, "tr")
        sourceText = field(root, R.string.tm_source_text, "")
        targetText = field(root, R.string.tm_target_text, "")
        resourceId = field(root, R.string.tm_resource_id, "")
        sourceText.minLines = 2
        targetText.minLines = 2

        root.addView(Button(this).apply {
            text = getString(R.string.tm_save_draft)
            setOnClickListener { saveDraft() }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.tm_find_matches)
            setOnClickListener { findMatches() }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.tm_refresh)
            setOnClickListener { refreshSegments() }
        })

        resultText = TextView(this).apply {
            textSize = 14f
            setPadding(0, dp(12), 0, dp(12))
            contentDescription = getString(R.string.tm_results)
        }
        root.addView(resultText)
        root.addView(TextView(this).apply {
            text = getString(R.string.tm_saved_segments)
            textSize = 18f
            setPadding(0, dp(12), 0, dp(8))
        })
        segmentsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(segmentsContainer)
    }

    private fun field(parent: LinearLayout, labelId: Int, initial: String): EditText {
        parent.addView(TextView(this).apply {
            text = getString(labelId)
            textSize = 14f
            setPadding(0, dp(10), 0, dp(4))
        })
        return EditText(this).also { input ->
            input.setText(initial)
            input.textSize = 16f
            input.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            parent.addView(input)
        }
    }

    private fun saveDraft() {
        val source = sourceText.text.toString()
        val target = targetText.text.toString()
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        if (source.isBlank() || target.isBlank() || from.isBlank() || to.isBlank()) {
            message(getString(R.string.tm_required_fields))
            return
        }
        val segment = TranslationMemoryEngine.Segment(
            id = UUID.randomUUID().toString(),
            sourceLocale = from,
            targetLocale = to,
            sourceText = source,
            targetText = target,
            resourceId = resourceId.text.toString().trim(),
            contextKey = resourceId.text.toString().trim(),
            status = TranslationMemoryEngine.Status.DRAFT,
            provenance = "MANUAL",
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        lifecycleScope.launch {
            runCatching { repository.add(segment) }
                .onSuccess {
                    message(getString(R.string.tm_saved_as_draft))
                    sourceText.text.clear()
                    targetText.text.clear()
                    refreshSegments()
                }
                .onFailure { message(getString(R.string.tm_save_failed, it.message ?: "")) }
        }
    }

    private fun findMatches() {
        val source = sourceText.text.toString()
        if (source.isBlank()) {
            message(getString(R.string.tm_enter_source))
            return
        }
        val query = TranslationMemoryEngine.Query(
            sourceLocale = sourceLocale.text.toString().trim(),
            targetLocale = targetLocale.text.toString().trim(),
            sourceText = source,
            resourceId = resourceId.text.toString().trim(),
            contextKey = resourceId.text.toString().trim()
        )
        lifecycleScope.launch {
            runCatching { repository.findMatches(query) }
                .onSuccess { matches ->
                    resultText.text = if (matches.isEmpty()) getString(R.string.tm_no_matches)
                    else matches.joinToString("\n\n") { match ->
                        "${match.tier} · ${match.score}%\n${match.segment.sourceText}\n→ ${match.segment.targetText}\n${getString(R.string.tm_review_required)}"
                    }
                }
                .onFailure { message(getString(R.string.tm_search_failed, it.message ?: "")) }
        }
    }

    private fun refreshSegments() {
        if (!::segmentsContainer.isInitialized) return
        val from = sourceLocale.text.toString().trim()
        val to = targetLocale.text.toString().trim()
        lifecycleScope.launch {
            runCatching { repository.list(from, to) }
                .onSuccess { segments ->
                    segmentsContainer.removeAllViews()
                    if (segments.isEmpty()) {
                        segmentsContainer.addView(TextView(this@TranslationMemoryActivity).apply {
                            text = getString(R.string.tm_empty)
                        })
                    }
                    segments.forEach { segment -> renderSegment(segment) }
                }
                .onFailure { message(getString(R.string.tm_load_failed, it.message ?: "")) }
        }
    }

    private fun renderSegment(segment: TranslationMemoryEngine.Segment) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(0xfff1f3f4.toInt())
        }
        card.addView(TextView(this).apply {
            text = "${segment.sourceText}\n→ ${segment.targetText}\n${segment.status}"
            textSize = 14f
        })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        if (segment.status != TranslationMemoryEngine.Status.APPROVED) {
            actions.addView(Button(this).apply {
                text = getString(R.string.tm_approve)
                setOnClickListener { changeStatus(segment.id, TranslationMemoryEngine.Status.APPROVED) }
            })
        }
        if (segment.status == TranslationMemoryEngine.Status.APPROVED) {
            actions.addView(Button(this).apply {
                text = getString(R.string.tm_revoke_approval)
                setOnClickListener { changeStatus(segment.id, TranslationMemoryEngine.Status.DRAFT) }
            })
        }
        actions.addView(Button(this).apply {
            text = getString(R.string.tm_delete)
            setOnClickListener { deleteSegment(segment.id) }
        })
        card.addView(actions)
        segmentsContainer.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })
    }

    private fun changeStatus(id: String, status: TranslationMemoryEngine.Status) {
        lifecycleScope.launch {
            runCatching { repository.setStatus(id, status) }
                .onSuccess {
                    message(if (status == TranslationMemoryEngine.Status.APPROVED)
                        getString(R.string.tm_approved) else getString(R.string.tm_approval_revoked))
                    refreshSegments()
                }
                .onFailure { message(getString(R.string.tm_status_failed, it.message ?: "")) }
        }
    }

    private fun deleteSegment(id: String) {
        lifecycleScope.launch {
            runCatching { repository.remove(id) }
                .onSuccess { refreshSegments() }
                .onFailure { message(getString(R.string.tm_delete_failed, it.message ?: "")) }
        }
    }

    private fun message(value: String) {
        Toast.makeText(this, value, Toast.LENGTH_LONG).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
