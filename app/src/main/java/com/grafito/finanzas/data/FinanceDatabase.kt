package com.grafito.finanzas.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [AccountEntity::class, CategoryEntity::class, TransactionEntity::class, FavoriteEntity::class, SettingsEntity::class, YapeSuggestion::class, BcpMailSuggestion::class, MonthlyBudgetEntity::class, Goal::class, CalendarEvent::class, Debt::class], version = 14, exportSchema = true)
abstract class FinanceDatabase : RoomDatabase() {
    abstract fun dao(): FinanceDao
    abstract fun yapeSuggestions(): YapeSuggestionDao
    abstract fun bcpMailSuggestions(): BcpMailDao

    internal val budgets by lazy { com.grafito.finanzas.notifications.BudgetMonitor(dao()) }
    internal val repository by lazy { FinanceRepository(this) }

    /** Sin datos ficticios: solo la cuenta Efectivo con saldo 0 y categorías. */
    suspend fun initialize() = withTransaction {
        val dao = dao()
        val cutoff = System.currentTimeMillis() - YapeInbox.RETENTION_MILLIS
        yapeSuggestions().prune(cutoff)
        yapeSuggestions().minimizeClosed()
        bcpMailSuggestions().pruneClosed(cutoff)
        if (dao.accountsCount() == 0) dao.insertAccount(AccountEntity(name = "Efectivo"))
        dao.ensureCategoryCatalog()
    }

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE favorites_new (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, amountCents INTEGER NOT NULL, categoryId INTEGER, accountId INTEGER, FOREIGN KEY(categoryId) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE SET NULL, FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
                db.execSQL("INSERT INTO favorites_new (id, title, amountCents, categoryId) SELECT id, title, amountCents, categoryId FROM favorites")
                db.execSQL("DROP TABLE favorites")
                db.execSQL("ALTER TABLE favorites_new RENAME TO favorites")
                db.execSQL("CREATE INDEX index_favorites_categoryId ON favorites(categoryId)")
                db.execSQL("CREATE INDEX index_favorites_accountId ON favorites(accountId)")
                db.execSQL("CREATE TABLE settings (id INTEGER NOT NULL PRIMARY KEY, defaultAccountId INTEGER, FOREIGN KEY(defaultAccountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
                db.execSQL("CREATE INDEX index_settings_defaultAccountId ON settings(defaultAccountId)")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE yape_suggestions (id TEXT NOT NULL PRIMARY KEY, amountCents INTEGER NOT NULL, receivedAt INTEGER NOT NULL, pending INTEGER NOT NULL)")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN receiptFingerprint TEXT")
                db.execSQL("CREATE UNIQUE INDEX index_transactions_receiptFingerprint ON transactions(receiptFingerprint)")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE bcp_mail_suggestions (id TEXT NOT NULL PRIMARY KEY, amountCents INTEGER NOT NULL, occurredAt INTEGER NOT NULL, pending INTEGER NOT NULL)")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN bcpOperationFingerprint TEXT")
                db.execSQL("CREATE UNIQUE INDEX index_transactions_bcpOperationFingerprint ON transactions(bcpOperationFingerprint)")
            }
        }
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE yape_suggestions ADD COLUMN outgoing INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE monthly_budgets (month TEXT NOT NULL PRIMARY KEY, amountCents INTEGER NOT NULL)")
            }
        }
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE yape_suggestions ADD COLUMN partyKey TEXT")
                db.execSQL("ALTER TABLE yape_suggestions ADD COLUMN ownTransfer INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN recipientKey TEXT")
                db.execSQL("ALTER TABLE yape_suggestions ADD COLUMN recipientKey TEXT")
            }
        }
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE yape_suggestions ADD COLUMN merchantName TEXT")
            }
        }
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE savings (
                    id TEXT NOT NULL PRIMARY KEY, accountId INTEGER NOT NULL, name TEXT NOT NULL,
                    target INTEGER NOT NULL, icon TEXT NOT NULL, color INTEGER NOT NULL, priority INTEGER NOT NULL,
                    deadline INTEGER, featured INTEGER NOT NULL, paused INTEGER NOT NULL, archived INTEGER NOT NULL,
                    reminder INTEGER NOT NULL, created INTEGER NOT NULL, history TEXT NOT NULL,
                    FOREIGN KEY(accountId) REFERENCES accounts(id) ON DELETE RESTRICT)""")
                db.execSQL("CREATE INDEX index_savings_accountId ON savings(accountId)")
            }
        }
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE calendar_events (
                    id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, day INTEGER NOT NULL, cents INTEGER NOT NULL,
                    account INTEGER NOT NULL, income INTEGER NOT NULL, category INTEGER, minute INTEGER NOT NULL,
                    notes TEXT NOT NULL, priority INTEGER NOT NULL, estimate INTEGER NOT NULL, lead INTEGER NOT NULL,
                    interval INTEGER NOT NULL, monthly INTEGER NOT NULL, untilDay INTEGER, parent TEXT, slot INTEGER NOT NULL,
                    cancelled INTEGER NOT NULL, links TEXT NOT NULL, rejected TEXT NOT NULL, lastDay INTEGER NOT NULL, goalId TEXT)""")
            }
        }
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE debts (
                    id TEXT NOT NULL PRIMARY KEY, person TEXT NOT NULL, receivable INTEGER NOT NULL,
                    principal INTEGER NOT NULL, concept TEXT NOT NULL, due INTEGER,
                    created INTEGER NOT NULL, payments TEXT NOT NULL)""")
            }
        }
        @Volatile private var instance: FinanceDatabase? = null
        fun get(context: Context): FinanceDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, FinanceDatabase::class.java, "grafito_finances.db")
                .openHelperFactory(EncryptedFinanceOpenHelper.Factory)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14)
                .build().also {
                    it.budgets.start(context.applicationContext)
                    com.grafito.finanzas.widgets.FrancaWidget.observe(context.applicationContext, it)
                    instance = it
                }
        }
    }
}
