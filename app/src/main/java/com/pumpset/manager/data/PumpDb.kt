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
 *  - v2: indexes only (no table or column changes, no data touched): the sort orders of the snapshot queries and the
 *    foreign key of expense.customer_id (needed when a customer is deleted).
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
        const val VERSION = 2

        /** version -> statements that bring a database from (version - 1) to version. */
        internal val migrations: Map<Int, List<String>> = mapOf(
            2 to listOf(
                "CREATE INDEX IF NOT EXISTS idx_payment_paid ON payment (paid_at)",
                "CREATE INDEX IF NOT EXISTS idx_bill_start ON bill (start_at)",
                "CREATE INDEX IF NOT EXISTS idx_expense_customer ON expense (customer_id)",
            ),
        )
    }
}
