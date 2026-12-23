package com.google.ai.edge.gallery.data

import android.content.Context
import android.util.Base64
import java.io.File

/**
 * Migración única desde los nombres internos de la versión anterior del fork.
 *
 * Los nombres heredados van codificados en Base64 para no reintroducir la marca antigua en el
 * código. Se ejecuta en cada arranque, es idempotente y, si no hay datos antiguos, no hace nada.
 */
object LegacyDataMigration {

    private const val DB_NAME = "nexo_chat.db"
    private const val AUDIT_LOG = "nexo_security_audit.log"

    private fun decoded(value: String): String =
        String(Base64.decode(value, Base64.NO_WRAP), Charsets.UTF_8)

    private val LEGACY_PREFS = listOf(
        decoded("Ym94X3NldHRpbmdz") to "nexo_settings",
        decoded("Ym94X2RiX2VuYw==") to "nexo_db_enc",
        decoded("Ym94X3NlY3VyaXR5") to "nexo_security",
        decoded("Ym94X2RpYWc=") to "nexo_diag",
    )
    private val LEGACY_DB = decoded("Ym94X2NoYXQuZGI=")
    private val LEGACY_AUDIT = decoded("Ym94X3NlY3VyaXR5X2F1ZGl0LmxvZw==")

    fun run(context: Context) {
        LEGACY_PREFS.forEach { (oldName, newName) ->
            runCatching { migratePrefs(context, oldName, newName) }
        }
        runCatching { migrateDatabase(context) }
        runCatching { migrateAuditLog(context) }
    }

    private fun migratePrefs(context: Context, oldName: String, newName: String) {
        val oldFile = File(context.applicationInfo.dataDir, "shared_prefs/$oldName.xml")
        if (!oldFile.exists()) return
        val oldPrefs = context.getSharedPreferences(oldName, Context.MODE_PRIVATE)
        val values = oldPrefs.all
        if (values.isNotEmpty()) {
            val newPrefs = context.getSharedPreferences(newName, Context.MODE_PRIVATE)
            if (newPrefs.all.isEmpty()) {
                val editor = newPrefs.edit()
                for ((key, value) in values) {
                    when (value) {
                        is Boolean -> editor.putBoolean(key, value)
                        is Int -> editor.putInt(key, value)
                        is Long -> editor.putLong(key, value)
                        is Float -> editor.putFloat(key, value)
                        is String -> editor.putString(key, value)
                        is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                    }
                }
                editor.commit()
            }
        }
        context.deleteSharedPreferences(oldName)
        oldFile.delete()
    }

    private fun migrateDatabase(context: Context) {
        val oldDb = context.getDatabasePath(LEGACY_DB)
        val newDb = context.getDatabasePath(DB_NAME)
        val suffixes = listOf("", "-wal", "-shm", "-journal")
        if (!suffixes.any { File(oldDb.path + it).exists() }) return
        newDb.parentFile?.mkdirs()
        if (newDb.exists()) {
            suffixes.forEach { File(oldDb.path + it).delete() }
            return
        }
        for (suffix in suffixes) {
            val src = File(oldDb.path + suffix)
            if (!src.exists()) continue
            val dst = File(newDb.path + suffix)
            if (!src.renameTo(dst)) {
                runCatching {
                    src.copyTo(dst, overwrite = true)
                    src.delete()
                }
            }
        }
    }

    private fun migrateAuditLog(context: Context) {
        val oldFile = File(context.filesDir, LEGACY_AUDIT)
        if (!oldFile.exists()) return
        val newFile = File(context.filesDir, AUDIT_LOG)
        if (!newFile.exists() && !oldFile.renameTo(newFile)) {
            runCatching { oldFile.copyTo(newFile, overwrite = true) }
        }
        oldFile.delete()
    }
}
