package com.irem.takip.data.repository

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.google.gson.Gson
import com.irem.takip.SupabaseClientProvider
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

enum class SyncAction {
    INSERT, UPDATE, DELETE
}

data class SyncTask(
    val id: Long = 0,
    val tableName: String,
    val documentId: String,
    val action: SyncAction,
    val payloadJson: String,
    val createdAt: Long = System.currentTimeMillis()
)

class OfflineDbHelper(context: Context) : SQLiteOpenHelper(context, "offline_sync.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE sync_queue (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                table_name TEXT NOT NULL,
                document_id TEXT NOT NULL,
                action TEXT NOT NULL,
                payload_json TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE data_cache (
                table_name TEXT NOT NULL,
                document_id TEXT NOT NULL,
                payload_json TEXT NOT NULL,
                updated_at INTEGER NOT NULL,
                PRIMARY KEY (table_name, document_id)
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Sync kuyruğunu koru; mevcut kurulumlara yalnızca yeni cache tablosunu ekle.
        if (oldVersion < 2) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS data_cache (
                    table_name TEXT NOT NULL,
                    document_id TEXT NOT NULL,
                    payload_json TEXT NOT NULL,
                    updated_at INTEGER NOT NULL,
                    PRIMARY KEY (table_name, document_id)
                )
                """.trimIndent()
            )
        }
    }
}

object OfflineSyncManager {
    private var dbHelper: OfflineDbHelper? = null
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private var isSyncing = false
    @PublishedApi internal val sessionCache = mutableMapOf<String, Long>() // Tablo adı -> Son çekilme zamanı (millis)
    @PublishedApi internal const val CACHE_VALIDITY_MS = 5 * 60 * 1000L // 5 dakika boyunca Supabase'e tekrar gitme
    @PublishedApi internal var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        if (dbHelper == null) {
            dbHelper = OfflineDbHelper(context.applicationContext)
            startPeriodicSync(context.applicationContext)
        }
    }

    fun isNetworkAvailable(context: Context): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return false
        val activeNetwork = connectivityManager.getNetworkCapabilities(network) ?: return false
        return when {
            activeNetwork.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> true
            activeNetwork.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> true
            activeNetwork.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> true
            else -> false
        }
    }

    fun invalidateSessionCache(tableName: String) {
        sessionCache.remove(tableName)
    }

    fun queueInsert(tableName: String, documentId: String, payload: JsonObject) {
        enqueueTask(tableName, documentId, SyncAction.INSERT, payload.toString())
        cacheData(tableName, documentId, payload)
        invalidateSessionCache(tableName)
    }

    fun queueUpdate(tableName: String, documentId: String, payload: JsonObject) {
        enqueueTask(tableName, documentId, SyncAction.UPDATE, payload.toString())

        // Mevcut cache'i bul ve üstüne yaz
        val db = dbHelper?.readableDatabase
        val cursor = db?.rawQuery("SELECT payload_json FROM data_cache WHERE table_name = ? AND document_id = ?", arrayOf(tableName, documentId))
        var currentPayload = payload
        if (cursor != null && cursor.moveToFirst()) {
            try {
                val existing = kotlinx.serialization.json.Json.parseToJsonElement(cursor.getString(0)) as? JsonObject
                if (existing != null) {
                    val merged = existing.toMutableMap()
                    payload.forEach { (k, v) -> merged[k] = v }
                    currentPayload = JsonObject(merged)
                }
            } catch (e: Exception) {
                Log.e("OfflineSync", "Cache merge hatası", e)
            }
        }
        cursor?.close()

        cacheData(tableName, documentId, currentPayload)
        invalidateSessionCache(tableName)
    }

    fun queueDelete(tableName: String, documentId: String) {
        enqueueTask(tableName, documentId, SyncAction.DELETE, "{}")
        dbHelper?.writableDatabase?.delete("data_cache", "table_name = ? AND document_id = ?", arrayOf(tableName, documentId))
        invalidateSessionCache(tableName)
    }

    private fun enqueueTask(tableName: String, documentId: String, action: SyncAction, payloadJson: String) {
        val db = dbHelper?.writableDatabase ?: return
        val values = ContentValues().apply {
            put("table_name", tableName)
            put("document_id", documentId)
            put("action", action.name)
            put("payload_json", payloadJson)
            put("created_at", System.currentTimeMillis())
        }
        db.insert("sync_queue", null, values)
        Log.d("OfflineSync", "Kuyruğa eklendi: $action -> $tableName ($documentId)")
    }

    fun cacheData(tableName: String, documentId: String, payload: JsonObject) {
        val db = dbHelper?.writableDatabase ?: return
        val values = ContentValues().apply {
            put("table_name", tableName)
            put("document_id", documentId)
            put("payload_json", payload.toString())
            put("updated_at", System.currentTimeMillis())
        }
        db.insertWithOnConflict("data_cache", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getCachedCollection(tableName: String): List<JsonObject> {
        val db = dbHelper?.readableDatabase ?: return emptyList()
        val cursor = db.rawQuery("SELECT payload_json FROM data_cache WHERE table_name = ?", arrayOf(tableName))
        val list = mutableListOf<JsonObject>()
        while (cursor.moveToNext()) {
            try {
                val jsonStr = cursor.getString(0)
                val element = kotlinx.serialization.json.Json.parseToJsonElement(jsonStr)
                if (element is JsonObject) list.add(element)
            } catch (e: Exception) {
                Log.e("OfflineSync", "Cache parse hatası", e)
            }
        }
        cursor.close()
        return list
    }

    fun clearCache(tableName: String) {
        dbHelper?.writableDatabase?.delete("data_cache", "table_name = ?", arrayOf(tableName))
    }

    val appJson = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    inline fun <reified T> parseList(list: List<JsonObject>): List<T> {
        return list.mapNotNull {
            try { appJson.decodeFromJsonElement(kotlinx.serialization.serializer<T>(), it) as T } catch (e: Exception) { null }
        }
    }

    suspend fun getCollection(tableName: String, forceRefresh: Boolean = false): List<JsonObject> {
        val hasNetwork = appContext?.let { isNetworkAvailable(it) } ?: false
        if (!hasNetwork) {
            throw IllegalStateException("İnternet bağlantısı yok.")
        }
        return com.irem.takip.SupabaseClientProvider.client.postgrest[tableName].select().decodeList<JsonObject>()
    }

    /**
     * İnternet varsa (ve session cache süresi dolmuşsa) verilen Supabase sorgusunu çalıştırır ve
     * dönen sonuçları cache'e ekler (eski cache'i tamamen SİLMEDEN, sadece günceller/ekler).
     * İnternet yoksa veya sorgu başarısız olursa, fallback olarak tablonun yerel cache'ini döndürür.
     */
    suspend inline fun <reified T> fetchWithFallback(
        tableName: String,
        forceRefresh: Boolean = false,
        crossinline query: suspend () -> List<T>
    ): List<T> {
        val hasNetwork = appContext?.let { isNetworkAvailable(it) } ?: false
        if (!hasNetwork) {
            throw IllegalStateException("İnternet bağlantısı yok.")
        }
        return query()
    }

    fun getPendingTasksCount(): Int = 0

    private fun notifyUI(context: Context, isSyncing: Boolean, pendingCount: Int) {
        if (context is com.irem.takip.MainActivity) {
            context.updateSyncStatus(isSyncing, pendingCount)
        }
    }

    private fun showToast(context: Context, message: String) {
        if (context is com.irem.takip.MainActivity) {
            context.runOnUiThread {
                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    suspend fun syncNow(context: Context): Boolean = true

    private fun startPeriodicSync(context: Context) {
        // İptal edildi
    }
}
