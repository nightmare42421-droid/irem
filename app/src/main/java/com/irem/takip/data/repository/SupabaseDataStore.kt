package com.irem.takip.data.repository

import com.irem.takip.FiscalYearManager
import com.irem.takip.SupabaseClientProvider
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.serializer
import java.util.UUID

@PublishedApi
internal val appJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private fun tableName(name: String): String = when (name) {
        "Products" -> "stoklar"
        "Categories" -> "urun_gruplari"
        "CariGroups" -> "cari_gruplari"
        "Cariler" -> "cariler"
        "Satislar" -> "satislar"
        "Alimlar" -> "alimlar"
        "Tahsilatlar" -> "tahsilatlar"
        "Teklifler" -> "teklifler"
        "CekSenetler" -> "ceksenetler"
        "Masraflar" -> "masraflar"
        "OcrAliases" -> "ocr_aliases"
        else -> name
    }

@PublishedApi
internal fun isYearScoped(table: String): Boolean = table in setOf(
    "cariler", "stoklar", "satislar", "satis_detay", "alimlar", "alim_detay",
    "tahsilatlar", "cek_senetler", "teklifler", "teklif_detay", "stok_transferleri", "masraflar"
)

private fun canonicalColumn(table: String, key: String): String {
    val aliases = when (table) {
        "cariler" -> mapOf("name" to "ad", "phone" to "telefon", "address" to "adres", "groupName" to "grup_adi", "type" to "tip", "balance" to "bakiye")
        "stoklar" -> mapOf("centerStock" to "center_stock", "vehicleStock" to "vehicle_stock", "purchasePrice" to "alis_fiyati", "salePrice" to "satis_fiyati", "isFavorite" to "favori", "barcode" to "barkod")
        "satislar", "alimlar" -> mapOf("cariId" to "cari_id", "cariAd" to "cari_ad", "araToplam" to "ara_toplam", "iskontoToplam" to "iskonto_toplam", "kdvOran" to "kdv_oran", "kdvTutar" to "kdv_tutar", "genelToplam" to "toplam_tutar", "alinanNakit" to "alinan_nakit", "deleted" to "silindi")
        "tahsilatlar" -> mapOf("odeme_tipi" to "odeme_turu", "tur" to "islem_turu", "refId" to "ref_id", "deleted" to "silindi")
        "urun_gruplari", "cari_gruplari" -> mapOf("name" to "ad")
        "cek_senetler" -> mapOf("cariId" to "cari_id", "cariAd" to "cari_ad", "tip" to "tur", "isAlacak" to "is_alacak", "seriNo" to "seri_no", "bankaAdi" to "banka_adi", "subeAdi" to "sube_adi", "hesapNo" to "hesap_no", "vadetarihi" to "vade_tarihi", "tahsilTarihi" to "tahsil_tarihi")
        "ocr_aliases" -> mapOf("productId" to "product_id", "aliasName" to "alias_name")
        else -> emptyMap()
    }
    return aliases[key] ?: key
}

@PublishedApi
internal fun normalizePayload(table: String, payload: JsonObject): JsonObject {
    val normalized = linkedMapOf<String, JsonElement>()
    payload.forEach { (key, value) -> normalized[canonicalColumn(table, key)] = value }

    // Geriye dönük uyumluluk: Satis modelindeki 'depo' alanı 'odeme_turu' olarak JSON'a yansır.

    if (table == "stoklar") {
        normalized["urun_adi"] = normalized["urun_adi"] ?: normalized["name"] ?: JsonPrimitive("")
        normalized["urun_grubu"] = normalized["urun_grubu"] ?: normalized["category"] ?: JsonPrimitive("")
        normalized["barkod"] = normalized["barkod"] ?: normalized["barcode"] ?: JsonPrimitive("")
        normalized["merkez_miktar"] = normalized["merkez_miktar"] ?: normalized["center_stock"] ?: JsonPrimitive(0)
        normalized["arac_miktar"] = normalized["arac_miktar"] ?: normalized["vehicle_stock"] ?: JsonPrimitive(0)
        normalized["miktar"] = normalized["miktar"] ?: run {
            val merkez = (normalized["center_stock"] as? JsonPrimitive)?.intOrNull ?: 0
            val arac = (normalized["vehicle_stock"] as? JsonPrimitive)?.intOrNull ?: 0
            JsonPrimitive(merkez + arac)
        }
    }
    return JsonObject(normalized)
}

@PublishedApi
internal fun normalize(element: JsonElement, id: String, year: Int = FiscalYearManager.activeYear): JsonObject {
    val source = element.jsonObject.toMutableMap()
    if (source["id"] == null || source["id"] == JsonNull) source["id"] = JsonPrimitive(id)
    if (source["yil"] == null) source["yil"] = JsonPrimitive(year)
    return JsonObject(source)
}

class AppTask<T>(private val block: suspend () -> T) {
    suspend fun await(): T = block()
    fun addOnSuccessListener(listener: (T) -> Unit): AppTask<T> {
        CoroutineScope(Dispatchers.Main).launch { runCatching { listener(block()) } }
        return this
    }
    fun addOnFailureListener(listener: (Exception) -> Unit): AppTask<T> {
        CoroutineScope(Dispatchers.Main).launch { try { block() } catch (e: Exception) { listener(e) } }
        return this
    }
}

class AppDocumentSnapshot(val id: String, @PublishedApi internal val element: JsonElement?, val exists: Boolean = element != null) {
    val data: Map<String, Any?>? get() = element?.jsonObject?.mapValues { it.value.toString().trim('"') }
    operator fun get(field: String): Any? = data?.get(field)
    inline fun <reified T> toObject(): T? = element?.let { appJson.decodeFromJsonElement<T>(it) }
    fun <T : Any> toObject(clazz: Class<T>): T? = when (clazz.name) {
        "com.irem.takip.model.Satis" -> element?.let { appJson.decodeFromJsonElement<com.irem.takip.model.Satis>(it) } as T
        "com.irem.takip.model.OcrAlias" -> element?.let { appJson.decodeFromJsonElement<com.irem.takip.model.OcrAlias>(it) } as T
        else -> null
    }
}

class AppQuerySnapshot(val documents: List<AppDocumentSnapshot>) {
    inline fun <reified T> toObjects(): List<T> = documents.mapNotNull { it.toObject<T>() }
}

class AppDocument internal constructor(@PublishedApi internal val table: String, val id: String) {
    fun get(): AppTask<AppDocumentSnapshot> = AppTask {
        val result = SupabaseClientProvider.client.postgrest[table].select {
            filter {
                eq("id", id)
                if (isYearScoped(table)) eq("yil", FiscalYearManager.activeYear)
            }
        }
        val element = result.decodeList<JsonObject>().firstOrNull()
        AppDocumentSnapshot(id, element)
    }
    inline fun <reified T> set(value: T): AppTask<Unit> = AppTask {
        val payload = normalizePayload(table, normalize(appJson.encodeToJsonElement(serializer<T>(), value), id))
        val scopedPayload = if (isYearScoped(table)) {
            JsonObject(payload.toMutableMap().apply { this["yil"] = JsonPrimitive(FiscalYearManager.activeYear) })
        } else payload

        SupabaseClientProvider.client.postgrest[table].upsert(scopedPayload)
    }
    fun update(values: Map<String, Any?>): AppTask<Unit> = AppTask {
        val normalized = values.mapKeys { (key, _) -> canonicalColumn(table, key) }.mapValues { (key, value) -> if (value is DbIncrement) {
            val current = get().await().data?.get(key) as? Number
            (current?.toDouble() ?: 0.0) + value.amount
        } else value }

        val map = mutableMapOf<String, JsonElement>()
        normalized.forEach { (k, v) ->
            when (v) {
                is Number -> map[k] = JsonPrimitive(v)
                is Boolean -> map[k] = JsonPrimitive(v)
                is String -> map[k] = JsonPrimitive(v)
                null -> map[k] = kotlinx.serialization.json.JsonNull
                else -> map[k] = JsonPrimitive(v.toString())
            }
        }
        val updatePayload = JsonObject(map)

        SupabaseClientProvider.client.postgrest[table].update(updatePayload) {
            filter {
                eq("id", id)
                if (isYearScoped(table)) eq("yil", FiscalYearManager.activeYear)
            }
        }
    }
    fun update(vararg values: Pair<String, Any?>): AppTask<Unit> = update(mapOf(*values))
    fun update(field: String, value: Any?): AppTask<Unit> = update(mapOf(field to value))
    fun delete(): AppTask<Unit> = AppTask {
        SupabaseClientProvider.client.postgrest[table].delete {
            filter {
                eq("id", id)
                if (isYearScoped(table)) eq("yil", FiscalYearManager.activeYear)
            }
        }
    }
}

class AppQuery internal constructor(private val table: String, private val field: String, private val value: Any?) {
    fun get(): AppTask<AppQuerySnapshot> = AppTask {
        val array = SupabaseClientProvider.client.postgrest[table].select {
            filter {
                eq(field, value ?: "")
                if (isYearScoped(table)) eq("yil", FiscalYearManager.activeYear)
            }
        }.decodeList<JsonObject>()
        AppQuerySnapshot(array.mapNotNull { item -> item["id"]?.let { AppDocumentSnapshot(it.toString().trim('"'), item) } })
    }
}

class AppCollection internal constructor(private val table: String) {
    fun document(id: String = UUID.randomUUID().toString()): AppDocument = AppDocument(table, id)
    fun get(): AppTask<AppQuerySnapshot> = AppTask {
        val array = OfflineSyncManager.getCollection(table, forceRefresh = true)
        AppQuerySnapshot(array.mapNotNull { item -> item["id"]?.let { AppDocumentSnapshot(it.toString().trim('"'), item) } })
    }
    fun whereEqualTo(field: String, value: Any?): AppQuery = AppQuery(table, field, value)
}

data class DbIncrement(val amount: Double)
object DbValue { fun increment(amount: Number): DbIncrement = DbIncrement(amount.toDouble()) }

class AppWriteBatch internal constructor() {
    @PublishedApi internal val actions = mutableListOf<suspend () -> Unit>()
    inline fun <reified T> set(document: AppDocument, value: T) { actions += { document.set(value).await() } }
    fun delete(document: AppDocument) { actions += { document.delete().await() } }
    fun update(document: AppDocument, values: Map<String, Any?>) { actions += { document.update(values).await() } }
    fun update(document: AppDocument, field: String, value: Any?) { actions += { document.update(mapOf(field to value)).await() } }
    fun commit(): AppTask<Unit> = AppTask { actions.forEach { it() } }
}

open class SupabaseRepository {
    val db = SupabaseDataStore
    suspend inline fun <reified T : Any> saveData(tableName: String, documentId: String, data: T): Result<Unit> = runCatching { db.collection(tableName).document(documentId).set(data).await() }
    suspend inline fun <reified T : Any> updateData(tableName: String, documentId: String, data: Map<String, Any?>, serializedData: T, primaryKeyColumn: String = "id"): Result<Unit> = runCatching { db.collection(tableName).document(documentId).set(serializedData).await() }
    suspend fun deleteData(tableName: String, documentId: String, primaryKeyColumn: String = "id"): Result<Unit> = runCatching { db.collection(tableName).document(documentId).delete().await() }
    inline fun <reified T> getAll(table: String): AppTask<List<T>> = AppTask { db.collection(table).get().await().toObjects<T>() }
    inline fun <reified T> insert(table: String, value: T): AppTask<Unit> = db.collection(table).document().set(value)
    fun delete(table: String, id: String): AppTask<Unit> = db.collection(table).document(id).delete()
}

object SupabaseDataStore {
    fun getInstance(): SupabaseDataStore = this
    fun collection(name: String): AppCollection = AppCollection(tableName(name))
    fun batch(): AppWriteBatch = AppWriteBatch()
}
