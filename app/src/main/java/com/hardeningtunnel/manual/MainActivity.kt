package com.hardeningtunnel.manual

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.database.sqlite.SQLiteConstraintException
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback

class MainActivity : Activity() {
    private lateinit var db: TunnelDatabase
    private lateinit var root: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var search: EditText
    private lateinit var heading: TextView
    private lateinit var back: TextView
    private var group: String? = null
    private var line: String? = null
    private var kind: String? = null
    private val navy = Color.rgb(13, 35, 61)
    private val blue = Color.rgb(25, 78, 119)
    private val teal = Color.rgb(25, 133, 139)
    private val ink = Color.rgb(23, 48, 68)
    private val muted = Color.rgb(102, 124, 141)
    private var lastBackPressedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android 13+ uses the platform back dispatcher; explicitly handle it so
        // gesture and system Back follow the same in-app navigation as the toolbar.
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                OnBackInvokedCallback { handleBackNavigation() }
            )
        }
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.decorView.systemUiVisibility = 0
        window.statusBarColor = navy
        window.navigationBarColor = navy
        if (Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        db = TunnelDatabase(this)
        db.seedInitialRecords()
        buildShell()
        showGroups()
    }

    private fun d(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun gradient(vararg colors: Int, radius: Int = 18) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            cornerRadius = d(radius).toFloat()
        }
    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
        }

    private fun buildShell() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gradient(navy, blue, Color.rgb(25, 105, 119), radius = 0)
            setPadding(d(18), d(12), d(18), d(12))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        back = label("‹", 34f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, 0, d(12), 0)
            setOnClickListener { handleBackNavigation() }
        }
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        heading = label("5KHT", 25f, Color.WHITE, true)
        titleBox.addView(heading)
        titleBox.addView(label("HARDENING TUNNEL  •  TECHNICAL INDEX", 10f, Color.rgb(195, 222, 232)))
        top.addView(back)
        top.addView(titleBox, LinearLayout.LayoutParams(0, -2, 1f))

        search = EditText(this).apply {
            hint = "Search IS2, VFD, wire, relay..."
            setSingleLine(true)
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            background = GradientDrawable().apply {
                setColor(Color.WHITE); cornerRadius = d(14).toFloat()
            }
            setPadding(d(15), d(10), d(15), d(10))
        }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            isFillViewport = true
            addView(body)
        }
        root.addView(top)
        root.addView(search, LinearLayout.LayoutParams(-1, d(50)).apply {
            topMargin = d(16); bottomMargin = d(14)
        })
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        // API 35+ enforces edge-to-edge; inset the content so it never sits under system bars.
        root.setOnApplyWindowInsetsListener { view, insets ->
            view.setPadding(d(18), insets.systemWindowInsetTop + d(12), d(18),
                insets.systemWindowInsetBottom + d(12))
            insets
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (s.isNullOrBlank()) showCurrent() else showSearch(s.toString())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        // If the search field contains text, one Back clears search before leaving the page.
        if (::search.isInitialized && search.text.isNotBlank()) {
            search.text.clear()
            search.clearFocus()
            return
        }

        // Navigate one level at a time. Only the root screen can exit the app.
        if (kind != null || line != null || group != null) {
            handleBackNavigation()
            return
        }

        val now = System.currentTimeMillis()
        if (now - lastBackPressedAt < 2000L) {
            finish()
        } else {
            lastBackPressedAt = now
            Toast.makeText(this, "Press Back again to exit", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleBackNavigation() {
        if (::search.isInitialized && search.text.isNotBlank()) {
            search.text.clear()
            search.clearFocus()
            return
        }
        when {
            kind != null -> kind = null
            line != null -> line = null
            group != null -> group = null
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackPressedAt < 2000L) finish()
                else {
                    lastBackPressedAt = now
                    Toast.makeText(this, "Press Back again to exit", Toast.LENGTH_SHORT).show()
                }
                return
            }
        }
        showCurrent()
    }

    private fun showCurrent() {
        if (search.text.isNotBlank()) { showSearch(search.text.toString()); return }
        when {
            kind != null -> showRecords(group!!, line!!, kind!!)
            line != null -> showKinds(group!!, line!!)
            group != null -> showLines(group!!)
            else -> showGroups()
        }
    }

    private fun page(title: String, canBack: Boolean) {
        heading.text = title
        back.visibility = if (canBack) View.VISIBLE else View.GONE
        body.removeAllViews()
    }

    private fun intro(kicker: String, title: String, detail: String) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(18), d(17), d(18), d(17))
            background = gradient(Color.WHITE, Color.rgb(218, 239, 243))
        }
        card.addView(label(kicker.uppercase(), 10f, teal, true))
        card.addView(label(title, 21f, ink, true).apply { setPadding(0, d(5), 0, d(4)) })
        card.addView(label(detail, 13f, muted))
        body.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = d(16) })
    }

    private fun section(text: String) {
        body.addView(label(text.uppercase(), 11f, Color.rgb(220, 235, 241), true).apply {
            letterSpacing = .12f; setPadding(d(3), d(5), 0, d(9))
        })
    }

    private fun card(title: String, detail: String, symbol: String = "›", click: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(d(14), d(13), d(14), d(13))
            background = gradient(Color.WHITE, Color.rgb(232, 244, 248))
            isClickable = true; isFocusable = true
            setOnClickListener { click() }
        }
        row.addView(TextView(this).apply {
            text = symbol; textSize = 21f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = gradient(teal, blue, radius = 13)
        }, LinearLayout.LayoutParams(d(46), d(46)))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(d(12), 0, d(5), 0)
        }
        texts.addView(label(title, 17f, ink, true))
        texts.addView(label(detail, 12f, muted).apply { setPadding(0, d(3), 0, 0) })
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label("›", 27f, teal))
        body.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = d(10) })
    }

    private fun action(text: String, click: () -> Unit) {
        val button = TextView(this).apply {
            this.text = text; textSize = 15f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); setPadding(d(12), d(14), d(12), d(14))
            background = gradient(teal, blue, radius = 14)
            setOnClickListener { click() }
        }
        body.addView(button, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = d(14) })
    }

    private fun empty(title: String, detail: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(d(22), d(25), d(22), d(25))
            background = gradient(Color.WHITE, Color.rgb(232, 244, 248))
        }
        box.addView(label(title, 17f, ink, true))
        box.addView(label(detail, 13f, muted).apply {
            gravity = Gravity.CENTER; setPadding(0, d(6), 0, 0)
        })
        body.addView(box)
    }

    private fun showGroups() {
        group = null; line = null; kind = null
        page("5KHT", false)
        intro("Digital technical library", "Hardening Tunnel",
            "Browse by plant area or search any equipment identifier and its information.")
        section("Main groups")
        card("Main Room", "Controls, drives and equipment • Add later", "⌘") {
            group = "Main Room"; showLines("Main Room")
        }
        card("Load Room", "Four production lines • Existing equipment index", "▤") {
            group = "Load Room"; showLines("Load Room")
        }
        card("Outside", "External equipment and field devices • Add later", "⌖") {
            group = "Outside"; showLines("Outside")
        }
    }

    private fun showLines(g: String) {
        group = g; line = null; kind = null
        page(g, true)
        intro("Main group", g, if (g == "Load Room")
            "Select one of the four tunnel lines." else
            "This area is ready for its lines and equipment.")
        if (g == "Load Room") {
            section("Production lines")
            listOf("Inlet 1", "Inlet 2", "Inlet 3", "Outlet").forEach { l ->
                val count = db.recordsFor(g, l, "Belt").size +
                    db.recordsFor(g, l, "Plate").size +
                    db.recordsFor(g, l, "Pusher").size +
                    db.recordsFor(g, l, "Sensor").size
                card(l, "$count existing records • 4 equipment categories", "⇢") {
                    line = l; showKinds(g, l)
                }
            }
        } else {
            empty("No lines added yet", "This group is reserved for the equipment and lines you add later.")
        }
    }

    private fun showKinds(g: String, l: String) {
        group = g; line = l; kind = null
        page(l, true)
        intro(g, l, "Choose an equipment category. Its identifiers, wiring details and drawings go inside.")
        section("Equipment categories")
        listOf(
            Triple("Belt", "Conveyor belt equipment", "▰"),
            Triple("Plate", "Plate / tray mechanism", "▦"),
            Triple("Pusher", "Pusher mechanism", "⇥"),
            Triple("Sensor", "Sensors and detection devices", "◎")
        ).forEach { (type, detail, icon) ->
            val count = db.recordsFor(g, l, type).size
            card(type, "$detail • $count records", icon) {
                kind = type; showRecords(g, l, type)
            }
        }
    }

    private fun showRecords(g: String, l: String, type: String) {
        group = g; line = l; kind = type
        page(type, true)
        intro("$g / $l", type, "Spreadsheet view • tap any cell to edit. Add columns for any technical detail.")
        rowActions(g, l, type)
        section("Equipment register")
        val records = db.recordsFor(g, l, type)
        if (records.isEmpty()) {
            empty("No $type records yet", "Add a row to start this equipment register.")
            return
        }

        val columns = linkedSetOf<String>()
        records.forEach { record -> db.fields(record.id).forEach { columns.add(it.first) } }
        val headings = listOf("Equipment ID", "Name") + columns.toList()
        val table = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gradient(Color.WHITE, Color.rgb(232, 244, 248), radius = 12)
            setPadding(d(5), d(5), d(5), d(5))
        }
        fun cell(text: String, header: Boolean, click: (() -> Unit)? = null) = TextView(this).apply {
            this.text = text.ifBlank { "—" }
            textSize = if (header) 12f else 13f
            setTextColor(if (header) Color.WHITE else ink)
            if (header) setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(d(10), d(12), d(10), d(12))
            minWidth = d(118)
            background = if (header) gradient(blue, teal, radius = 8)
                else GradientDrawable().apply {
                    setColor(Color.WHITE); cornerRadius = d(6).toFloat()
                }
            if (click != null) {
                isClickable = true; isFocusable = true
                setOnClickListener { click() }
            }
        }
        fun tableRow(header: Boolean, contents: List<Pair<String, (() -> Unit)?>>) {
            val lineRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            contents.forEach { (value, onClick) ->
                lineRow.addView(cell(value, header, onClick), LinearLayout.LayoutParams(-2, -2).apply {
                    rightMargin = d(4); bottomMargin = d(4)
                })
            }
            table.addView(lineRow)
        }
        tableRow(true, headings.map { it to null })
        records.forEach { record ->
            val values = db.fields(record.id).toMap()
            val cells = mutableListOf<Pair<String, (() -> Unit)?>>()
            cells.add(record.code to { showRecord(record.id) })
            cells.add(record.name to { editBaseDetails(record.id) })
            columns.forEach { column ->
                cells.add((values[column] ?: "") to { editCell(record.id, column, values[column] ?: "") })
            }
            tableRow(false, cells)
        }
        val horizontal = HorizontalScrollView(this).apply {
            isFillViewport = false
            addView(table)
        }
        body.addView(horizontal, LinearLayout.LayoutParams(-1, -2))
        captionSpacer()
    }

    private fun rowActions(g: String, l: String, type: String) {
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun smallAction(text: String, click: () -> Unit) {
            val v = TextView(this).apply {
                this.text = text; textSize = 13f; gravity = Gravity.CENTER
                setTextColor(Color.WHITE); setPadding(d(12), d(12), d(12), d(12))
                background = gradient(teal, blue, radius = 12)
                setOnClickListener { click() }
            }
            actions.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply {
                rightMargin = d(6); bottomMargin = d(12)
            })
        }
        smallAction("＋ Add row") { addEquipmentRow(g, l, type) }
        smallAction("＋ Add column") { addColumn(g, l, type) }
        body.addView(actions)
    }

    private fun captionSpacer() {
        body.addView(label("Tap an Equipment ID to open its full record. Tap other cells to edit.", 11f,
            Color.rgb(220, 235, 241)).apply { setPadding(d(3), d(10), d(3), d(8)) })
    }

    private fun addEquipmentRow(g: String, l: String, type: String) {
        val code = EditText(this).apply { hint = "Equipment ID (e.g. IB4)" }
        val name = EditText(this).apply { hint = "Display name (e.g. Belt)" }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(d(18), d(4), d(18), 0)
            addView(code); addView(name)
        }
        val dialog = AlertDialog.Builder(this).setTitle("Add equipment row")
            .setView(box).setPositiveButton("Save", null).setNegativeButton("Cancel", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (code.text.isBlank()) { code.error = "Required"; return@setOnClickListener }
                if (name.text.isBlank()) { name.error = "Required"; return@setOnClickListener }
                try {
                    db.saveRecord(null, code.text.toString(), name.text.toString(), g, l, type)
                    dialog.dismiss()
                    showRecords(g, l, type)
                } catch (e: SQLiteConstraintException) {
                    code.error = "This ID already exists"
                } catch (e: Exception) {
                    Toast.makeText(this, "Could not add row: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
        dialog.show()
    }

    private fun addColumn(g: String, l: String, type: String) {
        val name = EditText(this).apply { hint = "Column name (e.g. VFD number)" }
        AlertDialog.Builder(this).setTitle("Add information column")
            .setMessage("This column will appear for every ${type.lowercase()} record in $l.")
            .setView(name)
            .setPositiveButton("Add") { _, _ ->
                val column = name.text.toString().trim()
                if (column.isEmpty()) {
                    Toast.makeText(this, "Enter a column name", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val records = db.recordsFor(g, l, type)
                try {
                    records.forEach { db.putField(it.id, column, "") }
                    showRecords(g, l, type)
                } catch (e: Exception) {
                    Toast.makeText(this, "Could not add column: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun editCell(id: Long, column: String, current: String) {
        val value = EditText(this).apply {
            hint = column
            setText(current)
            minLines = 1
        }
        AlertDialog.Builder(this).setTitle("Edit: $column").setView(value)
            .setPositiveButton("Save") { _, _ ->
                try {
                    db.putField(id, column, value.text.toString())
                    showRecords(group!!, line!!, kind!!)
                } catch (e: Exception) {
                    Toast.makeText(this, "Could not save: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun editBaseDetails(id: Long) {
        val record = db.getRecord(id) ?: return
        val name = EditText(this).apply { setText(record.name); hint = "Display name" }
        AlertDialog.Builder(this).setTitle("Edit equipment name").setView(name)
            .setPositiveButton("Save") { _, _ ->
                try {
                    db.saveRecord(id, record.code, name.text.toString(), record.mainGroup, record.lineName, record.itemType)
                    showRecords(group!!, line!!, kind!!)
                } catch (e: Exception) {
                    Toast.makeText(this, "Could not save: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun showSearch(query: String) {
        page("Search results", group != null)
        intro("Global search", "Results for “$query”",
            "Search checks IDs, equipment names, group and line names, plus custom field names and values.")
        val results = db.search(query)
        if (results.isEmpty()) empty("Nothing found", "Try an ID such as IS2, or a wire, VFD or relay number.")
        else {
            section("${results.size} matching records")
            results.forEach { r ->
                card(r.code, "${r.mainGroup} / ${r.lineName} / ${r.itemType}", "⌕") { showRecord(r.id) }
            }
        }
    }

    private fun showRecord(id: Long) {
        val r = db.getRecord(id) ?: return
        val fields = db.fields(id)
        val msg = buildString {
            append(r.name).append("\n")
            append(r.mainGroup).append(" / ").append(r.lineName).append(" / ").append(r.itemType).append("\n\n")
            if (fields.isEmpty()) append("No additional information yet.\n")
            fields.forEach { append(it.first).append(": ").append(it.second).append("\n") }
            val links = db.links(id)
            if (links.isNotEmpty()) {
                append("\nRelated records:\n")
                links.forEach { append("• ").append(it).append("\n") }
            }
        }
        AlertDialog.Builder(this).setTitle(r.code).setMessage(msg)
            .setPositiveButton("Edit record") { _, _ -> editRecord(id, r.mainGroup, r.lineName, r.itemType) }
            .setNeutralButton("Add information") { _, _ -> addField(id) }
            .setNegativeButton("Close", null).show()
    }

    private fun editRecord(id: Long?, g: String, l: String, type: String) {
        val old = id?.let { db.getRecord(it) }
        fun field(hintText: String, value: String) = EditText(this).apply {
            hint = hintText; setSingleLine(true); setText(value)
        }
        // New records start genuinely empty: examples/context are hints, not saved text.
        val code = field("Equipment ID (e.g. IS2)", old?.code ?: "")
        val name = field("Display name", old?.name ?: "")
        val main = field("Main group (e.g. $g)", old?.mainGroup ?: "")
        val lineField = field("Line / subgroup (e.g. $l)", old?.lineName ?: "")
        val item = field("Equipment category (e.g. Belt, Plate, Pusher, Sensor)", old?.itemType ?: "")
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(d(18), d(4), d(18), 0)
            addView(code); addView(name); addView(main); addView(lineField); addView(item)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (id == null) "New equipment record" else "Edit equipment")
            .setView(box)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val values = listOf(code, name, main, lineField, item)
                val missing = values.indexOfFirst { it.text.toString().trim().isEmpty() }
                if (missing >= 0) {
                    values[missing].error = "Required"
                    values[missing].requestFocus()
                    return@setOnClickListener
                }
                try {
                    val saved = db.saveRecord(
                        id, code.text.toString(), name.text.toString(),
                        main.text.toString(), lineField.text.toString(), item.text.toString()
                    )
                    dialog.dismiss()
                    if (id == null) addField(saved) else showCurrent()
                } catch (e: SQLiteConstraintException) {
                    code.error = "This equipment ID already exists"
                    code.requestFocus()
                } catch (e: Exception) {
                    Toast.makeText(this, "Could not save: ${e.localizedMessage ?: "unknown error"}", Toast.LENGTH_LONG).show()
                }
            }
        }
        dialog.show()
    }

    private fun addField(id: Long) {
        val key = EditText(this).apply { hint = "Field name (VFD number, wire number, terminal...)" }
        val value = EditText(this).apply { hint = "Value" }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(d(18), d(4), d(18), 0)
            addView(key); addView(value)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Add equipment information")
            .setView(box)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val fieldName = key.text.toString().trim()
                if (fieldName.isEmpty()) {
                    key.error = "Enter an information name"
                    key.requestFocus()
                    return@setOnClickListener
                }
                try {
                    db.putField(id, fieldName, value.text.toString())
                    dialog.dismiss()
                    showRecord(id)
                } catch (e: Exception) {
                    Toast.makeText(this, "Could not save: ${e.localizedMessage ?: "unknown error"}", Toast.LENGTH_LONG).show()
                }
            }
        }
        dialog.show()
    }
}
