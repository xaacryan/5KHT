package com.hardeningtunnel.manual

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class EquipmentRecord(
    val id: Long, val code: String, val name: String,
    val mainGroup: String, val lineName: String, val itemType: String
)

class TunnelDatabase(context: Context) :
    SQLiteOpenHelper(context, "hardening_tunnel.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE equipment (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            code TEXT NOT NULL UNIQUE, name TEXT NOT NULL,
            section TEXT NOT NULL DEFAULT '', subsection TEXT NOT NULL DEFAULT '',
            main_group TEXT NOT NULL DEFAULT 'Load Room',
            line_name TEXT NOT NULL DEFAULT '', item_type TEXT NOT NULL DEFAULT ''
        )""")
        db.execSQL("""CREATE TABLE fields (
            id INTEGER PRIMARY KEY AUTOINCREMENT, equipment_id INTEGER NOT NULL,
            field_name TEXT NOT NULL, field_value TEXT NOT NULL DEFAULT '',
            UNIQUE(equipment_id, field_name),
            FOREIGN KEY(equipment_id) REFERENCES equipment(id) ON DELETE CASCADE
        )""")
        db.execSQL("""CREATE TABLE links (
            id INTEGER PRIMARY KEY AUTOINCREMENT, from_id INTEGER NOT NULL,
            to_id INTEGER NOT NULL, relation TEXT NOT NULL DEFAULT 'related',
            UNIQUE(from_id, to_id, relation)
        )""")
        db.execSQL("""CREATE TABLE revisions (
            id INTEGER PRIMARY KEY AUTOINCREMENT, equipment_id INTEGER NOT NULL,
            item_key TEXT NOT NULL, old_value TEXT, new_value TEXT,
            changed_at INTEGER NOT NULL, actor TEXT NOT NULL DEFAULT 'local-admin'
        )""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE equipment ADD COLUMN main_group TEXT NOT NULL DEFAULT 'Load Room'")
            db.execSQL("ALTER TABLE equipment ADD COLUMN line_name TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE equipment ADD COLUMN item_type TEXT NOT NULL DEFAULT ''")
            // Move existing Inlet/Outlet and equipment type values into the new hierarchy.
            db.execSQL("UPDATE equipment SET line_name=section, item_type=subsection, main_group='Load Room'")
        }
    }

    fun seedInitialRecords() {
        val count = writableDatabase.rawQuery("SELECT COUNT(*) FROM equipment", null).use {
            it.moveToFirst(); it.getInt(0)
        }
        if (count != 0) return
        val initial = listOf(
            Triple("Inlet 1", "Belt", "IB1"), Triple("Inlet 1", "Pusher", "IS1"),
            Triple("Inlet 1", "Plate", "IM1"), Triple("Inlet 2", "Belt", "IB2"),
            Triple("Inlet 2", "Pusher", "IS2"), Triple("Inlet 2", "Plate", "IM2"),
            Triple("Inlet 3", "Belt", "IB3"), Triple("Inlet 3", "Pusher", "IS3"),
            Triple("Inlet 3", "Plate", "IM3"), Triple("Outlet", "Belt", "UB"),
            Triple("Outlet", "Pusher", "US"), Triple("Outlet", "Plate", "UM")
        )
        initial.forEach { (line, type, code) ->
            val v = ContentValues().apply {
                put("code", code); put("name", type); put("section", "Load Room")
                put("subsection", line); put("main_group", "Load Room")
                put("line_name", line); put("item_type", type)
            }
            writableDatabase.insertOrThrow("equipment", null, v)
        }
    }

    fun search(query: String): List<EquipmentRecord> {
        val p = "%${query.trim()}%"
        val c = readableDatabase.rawQuery("""
            SELECT DISTINCT e.id,e.code,e.name,e.main_group,e.line_name,e.item_type
            FROM equipment e LEFT JOIN fields f ON f.equipment_id=e.id
            WHERE ?='' OR e.code LIKE ? OR e.name LIKE ? OR e.main_group LIKE ?
              OR e.line_name LIKE ? OR e.item_type LIKE ? OR e.section LIKE ?
              OR e.subsection LIKE ? OR f.field_name LIKE ? OR f.field_value LIKE ?
            ORDER BY e.main_group,e.line_name,e.item_type,e.code
        """.trimIndent(), arrayOf(query.trim(),p,p,p,p,p,p,p,p,p))
        return c.use { buildList {
            while (it.moveToNext()) add(EquipmentRecord(
                it.getLong(0),it.getString(1),it.getString(2),
                it.getString(3),it.getString(4),it.getString(5)))
        } }
    }

    fun recordsFor(group: String, line: String, type: String): List<EquipmentRecord> {
        val c = readableDatabase.rawQuery("""
            SELECT id,code,name,main_group,line_name,item_type FROM equipment
            WHERE main_group=? AND line_name=? AND item_type=? ORDER BY code
        """.trimIndent(), arrayOf(group,line,type))
        return c.use { buildList {
            while (it.moveToNext()) add(EquipmentRecord(
                it.getLong(0),it.getString(1),it.getString(2),
                it.getString(3),it.getString(4),it.getString(5)))
        } }
    }

    fun getRecord(id: Long): EquipmentRecord? {
        val c = readableDatabase.rawQuery(
            "SELECT id,code,name,main_group,line_name,item_type FROM equipment WHERE id=?",
            arrayOf(id.toString()))
        return c.use {
            if (!it.moveToFirst()) null else EquipmentRecord(
                it.getLong(0),it.getString(1),it.getString(2),
                it.getString(3),it.getString(4),it.getString(5))
        }
    }

    fun fields(id: Long): List<Pair<String,String>> {
        val c = readableDatabase.rawQuery(
            "SELECT field_name,field_value FROM fields WHERE equipment_id=? ORDER BY field_name",
            arrayOf(id.toString()))
        return c.use { buildList { while (it.moveToNext()) add(it.getString(0) to it.getString(1)) } }
    }

    fun putField(id: Long, key: String, value: String) {
        val old = fields(id).firstOrNull { it.first == key }?.second
        val v = ContentValues().apply {
            put("equipment_id",id); put("field_name",key); put("field_value",value)
        }
        writableDatabase.insertWithOnConflict("fields",null,v,SQLiteDatabase.CONFLICT_REPLACE)
        revision(id,key,old,value)
    }

    fun renameField(id: Long, oldName: String, newName: String) {
        val current = fields(id).firstOrNull { it.first == oldName } ?: return
        if (oldName == newName) return
        val collision = fields(id).any { it.first == newName }
        if (collision) throw IllegalArgumentException("An information field with that name already exists")
        val db = writableDatabase
        db.beginTransaction()
        try {
            val remove = db.delete("fields", "equipment_id=? AND field_name=?",
                arrayOf(id.toString(), oldName))
            if (remove == 0) throw IllegalStateException("Information field not found")
            val values = ContentValues().apply {
                put("equipment_id", id)
                put("field_name", newName)
                put("field_value", current.second)
            }
            db.insertOrThrow("fields", null, values)
            revision(id, "field-name:$oldName", oldName, newName)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteField(id: Long, fieldName: String) {
        val old = fields(id).firstOrNull { it.first == fieldName }?.second ?: return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val removed = db.delete("fields", "equipment_id=? AND field_name=?",
                arrayOf(id.toString(), fieldName))
            if (removed > 0) revision(id, "field:$fieldName", old, "[deleted]")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun saveRecord(id: Long?, code: String, name: String, group: String, line: String, type: String): Long {
        val v = ContentValues().apply {
            put("code",code.trim()); put("name",name.trim())
            put("section",group.trim()); put("subsection",line.trim())
            put("main_group",group.trim()); put("line_name",line.trim()); put("item_type",type.trim())
        }
        if (id == null) return writableDatabase.insertOrThrow("equipment",null,v)
        val old = getRecord(id)
        writableDatabase.update("equipment",v,"id=?",arrayOf(id.toString()))
        if (old != null) revision(id,"record",
            "${old.code}|${old.name}|${old.mainGroup}|${old.lineName}|${old.itemType}",
            "$code|$name|$group|$line|$type")
        return id
    }

    private fun revision(id: Long, key: String, old: String?, new: String) {
        val v = ContentValues().apply {
            put("equipment_id",id); put("item_key",key); put("old_value",old)
            put("new_value",new); put("changed_at",System.currentTimeMillis())
            put("actor","local-admin")
        }
        writableDatabase.insert("revisions",null,v)
    }

    fun links(id: Long): List<String> {
        val c = readableDatabase.rawQuery("""
            SELECT e.code || ' — ' || e.name || ' (' || l.relation || ')'
            FROM links l JOIN equipment e ON e.id=l.to_id WHERE l.from_id=?
        """.trimIndent(), arrayOf(id.toString()))
        return c.use { buildList { while (it.moveToNext()) add(it.getString(0)) } }
    }
}
