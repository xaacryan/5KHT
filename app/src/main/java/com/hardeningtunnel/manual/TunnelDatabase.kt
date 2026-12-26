package com.hardeningtunnel.manual

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class EquipmentRecord(
    val id: Long, val code: String, val name: String,
    val section: String, val subsection: String
)

class TunnelDatabase(context: Context) :
    SQLiteOpenHelper(context, "hardening_tunnel.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE equipment (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            code TEXT NOT NULL UNIQUE, name TEXT NOT NULL,
            section TEXT NOT NULL DEFAULT '', subsection TEXT NOT NULL DEFAULT ''
        )""")
        db.execSQL("""CREATE TABLE fields (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            equipment_id INTEGER NOT NULL, field_name TEXT NOT NULL,
            field_value TEXT NOT NULL DEFAULT '',
            UNIQUE(equipment_id, field_name),
            FOREIGN KEY(equipment_id) REFERENCES equipment(id) ON DELETE CASCADE
        )""")
        db.execSQL("""CREATE TABLE links (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            from_id INTEGER NOT NULL, to_id INTEGER NOT NULL,
            relation TEXT NOT NULL DEFAULT 'related',
            UNIQUE(from_id, to_id, relation)
        )""")
        db.execSQL("""CREATE TABLE revisions (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            equipment_id INTEGER NOT NULL, item_key TEXT NOT NULL,
            old_value TEXT, new_value TEXT, changed_at INTEGER NOT NULL,
            actor TEXT NOT NULL DEFAULT 'local-admin'
        )""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Database migrations will be added here; never drop user records.
    }

    fun seedInitialRecords() {
        val db = writableDatabase
        val count = db.rawQuery("SELECT COUNT(*) FROM equipment", null).use {
            it.moveToFirst(); it.getInt(0)
        }
        if (count > 0) return
        val groups = listOf(
            Triple("Inlet 1", "Belt", "IB1"), Triple("Inlet 1", "Pusher", "IS1"),
            Triple("Inlet 1", "Plate", "IM1"),
            Triple("Inlet 2", "Belt", "IB2"), Triple("Inlet 2", "Pusher", "IS2"),
            Triple("Inlet 2", "Plate", "IM2"),
            Triple("Inlet 3", "Belt", "IB3"), Triple("Inlet 3", "Pusher", "IS3"),
            Triple("Inlet 3", "Plate", "IM3"),
            Triple("Outlet", "Belt", "UB"), Triple("Outlet", "Pusher", "US"),
            Triple("Outlet", "Plate", "UM")
        )
        groups.forEach { (section, kind, code) ->
            val cv = ContentValues().apply {
                put("code", code); put("name", kind); put("section", section)
                put("subsection", kind)
            }
            db.insertOrThrow("equipment", null, cv)
        }
    }

    fun search(query: String): List<EquipmentRecord> {
        val db = readableDatabase
        val pattern = "%${query.trim()}%"
        val cursor = db.rawQuery("""
            SELECT DISTINCT e.id, e.code, e.name, e.section, e.subsection
            FROM equipment e
            LEFT JOIN fields f ON f.equipment_id = e.id
            WHERE ? = '' OR e.code LIKE ? OR e.name LIKE ? OR
              e.section LIKE ? OR e.subsection LIKE ? OR
              f.field_name LIKE ? OR f.field_value LIKE ?
            ORDER BY e.section, e.code
        """.trimIndent(), arrayOf(query.trim(), pattern, pattern, pattern, pattern, pattern, pattern))
        return cursor.use {
            buildList {
                while (it.moveToNext()) add(EquipmentRecord(
                    it.getLong(0), it.getString(1), it.getString(2),
                    it.getString(3), it.getString(4)
                ))
            }
        }
    }

    fun getRecord(id: Long): EquipmentRecord? {
        val c = readableDatabase.rawQuery(
            "SELECT id,code,name,section,subsection FROM equipment WHERE id=?",
            arrayOf(id.toString())
        )
        return c.use {
            if (!it.moveToFirst()) null else EquipmentRecord(
                it.getLong(0), it.getString(1), it.getString(2),
                it.getString(3), it.getString(4)
            )
        }
    }

    fun fields(id: Long): List<Pair<String, String>> {
        val c = readableDatabase.rawQuery(
            "SELECT field_name,field_value FROM fields WHERE equipment_id=? ORDER BY field_name",
            arrayOf(id.toString())
        )
        return c.use { buildList { while (it.moveToNext()) add(it.getString(0) to it.getString(1)) } }
    }

    fun putField(id: Long, key: String, value: String) {
        val old = fields(id).firstOrNull { it.first == key }?.second
        val cv = ContentValues().apply {
            put("equipment_id", id); put("field_name", key); put("field_value", value)
        }
        writableDatabase.insertWithOnConflict("fields", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        revision(id, key, old, value)
    }

    fun saveRecord(id: Long?, code: String, name: String, section: String, subsection: String): Long {
        val db = writableDatabase
        if (id == null) {
            val cv = ContentValues().apply {
                put("code", code.trim()); put("name", name.trim())
                put("section", section.trim()); put("subsection", subsection.trim())
            }
            return db.insertOrThrow("equipment", null, cv)
        }
        val old = getRecord(id)
        val cv = ContentValues().apply {
            put("code", code.trim()); put("name", name.trim())
            put("section", section.trim()); put("subsection", subsection.trim())
        }
        db.update("equipment", cv, "id=?", arrayOf(id.toString()))
        if (old != null) {
            revision(id, "record", "${old.code}|${old.name}|${old.section}|${old.subsection}",
                "$code|$name|$section|$subsection")
        }
        return id
    }

    private fun revision(id: Long, key: String, old: String?, new: String) {
        val cv = ContentValues().apply {
            put("equipment_id", id); put("item_key", key); put("old_value", old)
            put("new_value", new); put("changed_at", System.currentTimeMillis())
            put("actor", "local-admin")
        }
        writableDatabase.insert("revisions", null, cv)
    }

    fun links(id: Long): List<String> {
        val c = readableDatabase.rawQuery("""
            SELECT e.code || ' — ' || e.name || ' (' || l.relation || ')'
            FROM links l JOIN equipment e ON e.id = l.to_id WHERE l.from_id=?
        """.trimIndent(), arrayOf(id.toString()))
        return c.use { buildList { while (it.moveToNext()) add(it.getString(0)) } }
    }
}
