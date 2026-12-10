package com.tfc.anvilhelper

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

// Database contract: materials, instrument types, their rules, recipes, and favorites.
data class StoredRecipe(
    val id: Long,
    val material: String,
    val instrument: String,
    val targetValue: Int?,
    val isCustom: Boolean,
    val isFavorite: Boolean
)

class AnvilDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        const val DATABASE_NAME = "anvil_recipes.db"
        const val DATABASE_VERSION = 1
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE Materials (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL UNIQUE
        )""")
        db.execSQL("""CREATE TABLE InstrumType (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL UNIQUE
        )""")
        db.execSQL("""CREATE TABLE Recipes (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            materialId INTEGER NOT NULL,
            instrumentTypeId INTEGER NOT NULL,
            targetValue INTEGER,
            isCustom INTEGER NOT NULL DEFAULT 0 CHECK(isCustom IN (0, 1)),
            UNIQUE(materialId, instrumentTypeId),
            FOREIGN KEY(materialId) REFERENCES Materials(id),
            FOREIGN KEY(instrumentTypeId) REFERENCES InstrumType(id)
        )""")
        db.execSQL("""CREATE TABLE InstrumentRules (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            instrumentTypeId INTEGER NOT NULL,
            actionType TEXT NOT NULL,
            position INTEGER NOT NULL CHECK(position BETWEEN 1 AND 3),
            UNIQUE(instrumentTypeId, position),
            FOREIGN KEY(instrumentTypeId) REFERENCES InstrumType(id) ON DELETE CASCADE
        )""")
        db.execSQL("""CREATE TABLE Favorites (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            recipeId INTEGER NOT NULL UNIQUE,
            FOREIGN KEY(recipeId) REFERENCES Recipes(id) ON DELETE CASCADE
        )""")
    }

    // No silent data loss on schema changes. Add a migration when changing DB_VERSION.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw IllegalStateException("Database migration required: $oldVersion -> $newVersion")
    }

    private fun getOrInsertId(db: SQLiteDatabase, table: String, name: String): Long {
        val cursor = db.query(table, arrayOf("id"), "name = ?", arrayOf(name), null, null, null)
        cursor.use { if (it.moveToFirst()) return it.getLong(0) }
        val values = ContentValues().apply { put("name", name) }
        return db.insertOrThrow(table, null, values)
    }

    /** The last actions belong to instrument TYPE; a second recipe cannot change them. */
    fun saveRecipe(material: String, instrument: String, target: Int?, actions: List<String>): Long {
        require(material.isNotBlank() && instrument.isNotBlank())
        require(actions.size <= 3)
        val db = writableDatabase
        db.beginTransaction()
        try {
            val materialId = getOrInsertId(db, "Materials", material.trim())
            val instrumentId = getOrInsertId(db, "InstrumType", instrument.trim())
            val oldRules = getRulesForType(db, instrumentId)
            if (oldRules.isNotEmpty() && oldRules != actions) {
                throw IllegalArgumentException("Для этого типа инструмента уже заданы другие последние действия: ${oldRules.joinToString(" → ")}")
            }
            if (oldRules.isEmpty()) {
                actions.forEachIndexed { index, action ->
                    val values = ContentValues().apply {
                        put("instrumentTypeId", instrumentId)
                        put("actionType", action)
                        put("position", index + 1)
                    }
                    db.insertOrThrow("InstrumentRules", null, values)
                }
            }
            val values = ContentValues().apply {
                put("materialId", materialId)
                put("instrumentTypeId", instrumentId)
                if (target == null) putNull("targetValue") else put("targetValue", target)
                put("isCustom", 1)
            }
            // A material/type combination represents one recipe in this first version.
            val insertedId = db.insertWithOnConflict("Recipes", null, values, SQLiteDatabase.CONFLICT_IGNORE)
            val resultId = if (insertedId != -1L) insertedId else {
                val cursor = db.rawQuery("SELECT id FROM Recipes WHERE materialId = ? AND instrumentTypeId = ?",
                    arrayOf(materialId.toString(), instrumentId.toString()))
                val recipeId = cursor.use { if (it.moveToFirst()) it.getLong(0) else error("Recipe not found") }
                val update = ContentValues().apply {
                    if (target == null) putNull("targetValue") else put("targetValue", target)
                    put("isCustom", 1)
                }
                db.update("Recipes", update, "id = ?", arrayOf(recipeId.toString()))
                recipeId
            }
            db.setTransactionSuccessful()
            return resultId
        } finally {
            db.endTransaction()
        }
    }

    private fun getRulesForType(db: SQLiteDatabase, typeId: Long): List<String> {
        val result = mutableListOf<String>()
        db.query("InstrumentRules", arrayOf("actionType"), "instrumentTypeId = ?",
            arrayOf(typeId.toString()), null, null, "position ASC").use { cursor ->
            while (cursor.moveToNext()) result.add(cursor.getString(0))
        }
        return result
    }

    fun getRules(recipeId: Long): List<String> {
        val db = readableDatabase
        db.rawQuery("""SELECT ir.actionType FROM InstrumentRules ir
            JOIN Recipes r ON r.instrumentTypeId = ir.instrumentTypeId
            WHERE r.id = ? ORDER BY ir.position""", arrayOf(recipeId.toString())).use { cursor ->
            return buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
    }

    fun listRecipes(favoritesOnly: Boolean = false): List<StoredRecipe> {
        val whereClause = if (favoritesOnly) "WHERE f.recipeId IS NOT NULL" else ""
        val result = mutableListOf<StoredRecipe>()
        readableDatabase.rawQuery("""SELECT r.id, m.name, t.name, r.targetValue, r.isCustom,
            CASE WHEN f.recipeId IS NULL THEN 0 ELSE 1 END
            FROM Recipes r
            JOIN Materials m ON m.id = r.materialId
            JOIN InstrumType t ON t.id = r.instrumentTypeId
            LEFT JOIN Favorites f ON f.recipeId = r.id
            $whereClause ORDER BY m.name, t.name""", null).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(StoredRecipe(cursor.getLong(0), cursor.getString(1), cursor.getString(2),
                    if (cursor.isNull(3)) null else cursor.getInt(3),
                    cursor.getInt(4) == 1, cursor.getInt(5) == 1))
            }
        }
        return result
    }

    fun setFavorite(recipeId: Long, favorite: Boolean) {
        val db = writableDatabase
        if (favorite) {
            val values = ContentValues().apply { put("recipeId", recipeId) }
            db.insertWithOnConflict("Favorites", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        } else db.delete("Favorites", "recipeId = ?", arrayOf(recipeId.toString()))
    }

    fun deleteRecipe(recipeId: Long) {
        writableDatabase.delete("Recipes", "id = ?", arrayOf(recipeId.toString()))
    }
}
