package com.revanss.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Button
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var selectedProjectText: TextView

    private val projectPicker = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) {
            selectedProjectText.text = getString(R.string.no_project_selected)
            return@registerForActivityResult
        }

        persistReadPermission(uri)
        selectedProjectText.text = getString(
            R.string.project_selected,
            queryDisplayName(uri) ?: uri.lastPathSegment ?: getString(R.string.unknown_file)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        selectedProjectText = findViewById(R.id.selectedProjectText)
        findViewById<Button>(R.id.importProjectButton).setOnClickListener {
            projectPicker.launch(arrayOf("application/zip", "application/x-zip-compressed"))
        }
    }

    private fun persistReadPermission(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Some document providers do not offer persistable permissions.
            // The current URI grant remains usable for this app session.
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            } else {
                null
            }
        }
    }
}
