package com.grafito.finanzas.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase as AndroidSQLiteDatabase
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import net.zetetic.database.DatabaseErrorHandler
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteOpenHelper

internal class EncryptedFinanceOpenHelper private constructor(
    private val configuration: SupportSQLiteOpenHelper.Configuration
) : SupportSQLiteOpenHelper {
    override val databaseName: String = requireNotNull(configuration.name)

    private var helper: SQLiteOpenHelper? = null
    private var openedPassword: ByteArray? = null
    private var enableWal = false

    override val writableDatabase: SupportSQLiteDatabase
        @Synchronized get() {
            helper?.let { return it.writableDatabase }

            val context = configuration.context
            val legacy = context.getDatabasePath(databaseName)
            val encrypted = context.getDatabasePath(encryptedName(databaseName))
            System.loadLibrary("sqlcipher")
            val password = databasePassword(context, databaseName, encrypted.exists())
            var opened: SQLiteOpenHelper? = null
            try {
                if (legacy.exists() && !encrypted.exists()) migrate(legacy, encrypted, password)
                opened = createHelper(encrypted.name, password)
                val database = opened.writableDatabase
                // Room has checked the schema and run any pending migrations before the old files are removed.
                if (legacy.exists()) check(AndroidSQLiteDatabase.deleteDatabase(legacy)) {
                    "Couldn't remove the original database after migration."
                }
                helper = opened
                openedPassword = password
                return database
            } catch (error: Exception) {
                try { opened?.close() } finally { password.fill(0) }
                throw error
            }
        }

    override val readableDatabase: SupportSQLiteDatabase get() = writableDatabase

    @Synchronized override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
        enableWal = enabled
        helper?.setWriteAheadLoggingEnabled(enabled)
    }

    @Synchronized override fun close() {
        try {
            helper?.close()
        } finally {
            helper = null
            openedPassword?.fill(0)
            openedPassword = null
        }
    }

    private fun createHelper(name: String, password: ByteArray): SQLiteOpenHelper {
        val callback = configuration.callback
        return object : SQLiteOpenHelper(configuration.context, name, password, null, callback.version,
            0, preserveDatabaseOnError, null, enableWal) {
            override fun onCreate(db: SQLiteDatabase) = callback.onCreate(db)
            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
                callback.onUpgrade(db, oldVersion, newVersion)
            override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
                callback.onDowngrade(db, oldVersion, newVersion)
            override fun onConfigure(db: SQLiteDatabase) = callback.onConfigure(db)
            override fun onOpen(db: SQLiteDatabase) = callback.onOpen(db)
        }.apply { setWriteAheadLoggingEnabled(enableWal) }
    }

    private fun migrate(legacy: File, encrypted: File, password: ByteArray) {
        val candidate = File(encrypted.parentFile, encrypted.name + ".pending")
        AndroidSQLiteDatabase.deleteDatabase(candidate)
        try {
            val sourceVersion = SQLiteDatabase.openDatabase(
                legacy.path, null as ByteArray?, null,
                SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY, preserveDatabaseOnError, null
            ).use { source ->
                val version = source.version
                check(version > 0)
                source.execSQL("ATTACH DATABASE ? AS encrypted KEY ?", arrayOf(candidate.path, password.toString(Charsets.US_ASCII)))
                source.rawQuery("SELECT sqlcipher_export('encrypted')", emptyArray<String>()).use { check(it.moveToFirst()) }
                source.execSQL("PRAGMA encrypted.user_version = " + version)
                source.execSQL("DETACH DATABASE encrypted")
                version
            }
            SQLiteDatabase.openDatabase(
                candidate.path, password, null, SQLiteDatabase.OPEN_READONLY, preserveDatabaseOnError, null
            ).use { migrated ->
                check(migrated.version == sourceVersion)
                migrated.rawQuery("PRAGMA quick_check", emptyArray<String>()).use {
                    check(it.moveToFirst() && it.getString(0) == "ok" && !it.moveToNext())
                }
            }
            Files.move(candidate.toPath(), encrypted.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            AndroidSQLiteDatabase.deleteDatabase(candidate)
        }
    }

    private fun databasePassword(context: Context, name: String, hasEncryptedDatabase: Boolean): ByteArray {
        val keyFile = AtomicFile(File(context.noBackupFilesDir, name + ".wrapped-key"))
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "franca.room." + name
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val wrapped = try { keyFile.readFully() } catch (_: FileNotFoundException) { null }
        if (wrapped != null) {
            val key = checkNotNull(keys.getKey(alias, null) as? SecretKey) { "Missing database encryption key." }
            check(wrapped.size == 72)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, wrapped, 0, 12))
            return cipher.doFinal(wrapped, 12, wrapped.size - 12)
        }
        check(!hasEncryptedDatabase) { "Missing wrapped database password." }
        val key = keys.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        ).apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
        val random = ByteArray(32).also(SecureRandom()::nextBytes)
        val password = try { Base64.encode(random, Base64.NO_WRAP) } finally { random.fill(0) }
        try {
            cipher.init(Cipher.ENCRYPT_MODE, key)
            check(cipher.iv.size == 12)
            val encoded = cipher.iv + cipher.doFinal(password)
            val output = keyFile.startWrite()
            try {
                output.write(encoded)
                keyFile.finishWrite(output)
            } catch (error: Exception) {
                keyFile.failWrite(output)
                throw error
            }
            return password
        } catch (error: Exception) {
            password.fill(0)
            throw error
        }
    }

    internal object Factory : SupportSQLiteOpenHelper.Factory {
        override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
            EncryptedFinanceOpenHelper(configuration)
    }

    companion object {
        // Opening with a wrong or lost key must never replace the user's files.
        private val preserveDatabaseOnError = DatabaseErrorHandler { _, _ -> }
        internal fun encryptedName(name: String) = name + ".encrypted"
    }
}
