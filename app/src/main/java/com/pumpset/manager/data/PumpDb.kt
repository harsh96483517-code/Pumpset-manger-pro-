package com.pumpset.manager.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.pumpset.manager.R

/**
 * The app's only database (platform SQLite, no ORM). The first schema lives in res/raw/schema_v1.sql and is never edited.
 * Foreign keys are always on. To change the schema later: bump [VERSION] and add the new statements to [migrations]
 * under the new version number. A new install runs schema_v1.sql and then every migration; an existing install runs only
 * the migrations it has not seen, inside SQLite's own upgrade transaction, so an interrupted upgrade changes nothing.
 *
 * The schema is still version 1: the performance work measured extra indexes on a 20,000-record database and they did
 * not make the snapshot reads faster (every read is a full-table scan), so none were added.
 */
class PumpDb(context: Context, name: String = NAME) : SQLiteOpenHelper(context.applicationContext, name, null, VERSION) {
    private val appContext = context.applicationContext

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        val script = appContext.resources.openRawResource(R.raw.schema_v1).bufferedReader().use { it.readText() }
        SqlScript.split(script).forEach { db.execSQL(it) }
        migrate(db, 1, VERSION)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = migrate(db, oldVersion, newVersion)

    private fun migrate(db: SQLiteDatabase, from: Int, to: Int) {
        for (version in from + 1..to) {
            val steps = migrations[version] ?: error("No migration to database version $version")
            steps.forEach { db.execSQL(it) }
        }
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("This database was created by a newer version of the app.")
    }

    companion object {
        const val NAME = "pumpset_manager.db"
        const val VERSION = 1

        /** version -> statements that bring a database from (version - 1) to version. */
        internal val migrations: Map<Int, List<String>> = emptyMap()
    }
}
