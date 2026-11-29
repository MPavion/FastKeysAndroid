package com.martin.snippets

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/**
 * Entries in the system text-selection menu. Two manifest aliases point here:
 * CreateSnippetAlias (save the selected text as a snippet) and InsertSnippetAlias (open the picker).
 * Each alias can be switched on or off from the settings screen.
 */
class ProcessTextActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty()
        val readOnly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        val insert = intent.component?.className?.endsWith("InsertSnippetAlias") == true
        if (insert) {
            val svc = SnippetService.instance
            when {
                svc == null -> Toast.makeText(this, "Turn the app on in Accessibility settings first.", Toast.LENGTH_LONG).show()
                readOnly -> Toast.makeText(this, "Insert works in fields you can type in.", Toast.LENGTH_LONG).show()
                // let the text field take focus back, then open the picker over it
                else -> Handler(Looper.getMainLooper()).postDelayed({ SnippetService.instance?.showPicker() }, 400)
            }
        } else if (text.isBlank()) {
            Toast.makeText(this, "Select some text first.", Toast.LENGTH_SHORT).show()
        } else {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("prefill", text))
        }
        finish()
    }
}
