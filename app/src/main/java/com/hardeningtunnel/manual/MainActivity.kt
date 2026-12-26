package com.hardeningtunnel.manual

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var db: TunnelDatabase
    private lateinit var list: LinearLayout
    private lateinit var search: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = TunnelDatabase(this)
        db.seedInitialRecords()
        render()
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 16)
        }
        val heading = TextView(this).apply {
            text = "Hardening Tunnel Manual"
            textSize = 23f
            setPadding(0, 0, 0, 12)
        }
        search = EditText(this).apply {
            hint = "Search ID, drive, wire, VFD, relay..."
            singleLine = true
        }
        val add = Button(this).apply {
            text = "＋ Add equipment record"
            setOnClickListener { editRecord(null) }
        }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            addView(list)
        }
        root.addView(heading)
        root.addView(search)
        root.addView(add)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refresh(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        refresh("")
    }

    private fun refresh(query: String) {
        list.removeAllViews()
        val records = db.search(query)
        if (records.isEmpty()) {
            list.addView(TextView(this).apply {
                text = if (query.isBlank()) "No records yet." else "No matching records."
                textSize = 16f
                setPadding(4, 24, 4, 24)
            })
            return
        }
        records.forEach { record ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(14, 12, 14, 12)
                setBackgroundResource(android.R.drawable.dialog_holo_light_frame)
                setOnClickListener { showRecord(record.id) }
            }
            card.addView(TextView(this).apply {
                text = "${record.code}  ·  ${record.name}"
                textSize = 18f
            })
            card.addView(TextView(this).apply {
                text = "${record.section}  /  ${record.subsection}"
                textSize = 13f
            })
            list.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 4, 0, 8) })
        }
    }

    private fun showRecord(id: Long) {
        val record = db.getRecord(id) ?: return
        val fields = db.fields(id)
        val text = buildString {
            append(record.code).append(" — ").append(record.name).append("\n")
            append(record.section).append(" / ").append(record.subsection).append("\n\n")
            fields.forEach { append(it.first).append(": ").append(it.second).append("\n") }
            val links = db.links(id)
            if (links.isNotEmpty()) {
                append("\nRelated records:\n")
                links.forEach { append("• ").append(it).append("\n") }
            }
        }
        AlertDialog.Builder(this)
            .setTitle(record.code)
            .setMessage(text)
            .setPositiveButton("Edit") { _, _ -> editRecord(id) }
            .setNeutralButton("Add field") { _, _ -> addField(id) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun editRecord(id: Long?) {
        val old = id?.let { db.getRecord(it) }
        val code = EditText(this).apply { hint = "Identifier (e.g. IS2)"; setText(old?.code ?: "") }
        val name = EditText(this).apply { hint = "Equipment name"; setText(old?.name ?: "") }
        val section = EditText(this).apply { hint = "Section (e.g. Inlet 2)"; setText(old?.section ?: "") }
        val subsection = EditText(this).apply { hint = "Subsection (e.g. Pusher)"; setText(old?.subsection ?: "") }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 4, 20, 0)
            addView(code); addView(name); addView(section); addView(subsection)
        }
        AlertDialog.Builder(this).setTitle(if (id == null) "New record" else "Edit record")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                if (code.text.isNotBlank() && name.text.isNotBlank()) {
                    val savedId = db.saveRecord(id, code.text.toString(), name.text.toString(),
                        section.text.toString(), subsection.text.toString())
                    if (id == null) addField(savedId)
                    refresh(search.text.toString())
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun addField(id: Long) {
        val key = EditText(this).apply { hint = "Field name (e.g. VFD number)" }
        val value = EditText(this).apply { hint = "Value" }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 4, 20, 0)
            addView(key); addView(value)
        }
        AlertDialog.Builder(this).setTitle("Add custom field").setView(box)
            .setPositiveButton("Save") { _, _ ->
                if (key.text.isNotBlank()) db.putField(id, key.text.toString(), value.text.toString())
                showRecord(id)
            }.setNegativeButton("Cancel", null).show()
    }
}
