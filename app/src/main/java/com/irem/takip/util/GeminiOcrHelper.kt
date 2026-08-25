package com.irem.takip.util

import android.graphics.Bitmap
import android.util.Log
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import com.google.ai.client.generativeai.type.generationConfig
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.annotations.SerializedName

import com.irem.takip.model.OcrProductItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GeminiOcrResponse(
    @SerializedName("items") val items: List<GeminiOcrItem>
)

data class GeminiOcrItem(
    @SerializedName("code") val code: String?,
    @SerializedName("name") val name: String,
    @SerializedName("quantity") val quantity: Double,
    @SerializedName("price") val price: Double,
    @SerializedName("total") val total: Double
)

object GeminiOcrHelper {
    private const val TAG = "GeminiOcrHelper"

    private val generativeModel by lazy {
        GenerativeModel(
            modelName = "gemini-3.6-flash",
            apiKey = GeminiConfig.API_KEY,
            generationConfig = generationConfig {
                temperature = 0.1f
                responseMimeType = "application/json"
            }
        )
    }

    suspend fun processImage(bitmap: Bitmap): List<OcrProductItem> = withContext(Dispatchers.IO) {
        if (GeminiConfig.API_KEY.isEmpty()) {
            Log.e(TAG, "GEMINI_API_KEY is empty. Please set it in GeminiConfig.kt.")
            throw Exception("API Anahtarı eksik! Lütfen GeminiConfig.kt dosyasına Google AI Studio anahtarınızı yapıştırın.")
        }

        try {
            val prompt = """
                Sen çok yetenekli bir fatura, fiş ve sipariş formu okuyucususun. 
                Görevin, gönderilen resimdeki BÜTÜN ürün satırlarını bulup eksiksiz bir şekilde JSON formatında listelemektir.
                Resim ister bir bakkal fişi, ister karmaşık bir A4 fatura, isterse el yazısı olsun; sadece ürün kalemlerini bul.
                Her bir ürün için şu bilgileri çıkarmaya çalış (okunamayan sayısal alanlara 0.0, metin alanlarına "" yaz):
                - code: Varsa ürünün stok kodu veya barkodu
                - name: Ürünün adı veya açıklaması (EN ÖNEMLİ ALAN)
                - quantity: Miktar (sadece sayısal değer, örn: 5.0)
                - price: Birim fiyat (sadece sayısal değer, örn: 34.00)
                - total: Satır toplam tutarı (sadece sayısal değer, örn: 170.00)

                Kesinlikle markdown (```json) işaretleri KULLANMA. Sadece doğrudan JSON metnini döndür.
                Başka hiçbir açıklama, selamlama veya not yazma.
                Yanıtın SADECE VE SADECE şu formatta olmalı:
                {
                  "items": [
                    {
                      "code": "352001032",
                      "name": "1 1/4 TEL KELEPÇE",
                      "quantity": 500.0,
                      "price": 34.0,
                      "total": 17000.0
                    }
                  ]
                }
            """.trimIndent()

            val inputContent = content {
                image(bitmap)
                text(prompt)
            }

            val response = generativeModel.generateContent(inputContent)
            val rawText = response.text

            if (rawText.isNullOrEmpty()) {
                Log.e(TAG, "Gemini döndürdüğü yanıt boş.")
                return@withContext emptyList()
            }

            // JSON ayıklamayı daha esnek hale getir: Sadece ilk '{' ve son '}' arasındaki kısmı al.
            var jsonText = rawText.trim()
            val startIndex = jsonText.indexOf("{")
            val endIndex = jsonText.lastIndexOf("}")
            
            if (startIndex != -1 && endIndex != -1 && endIndex > startIndex) {
                jsonText = jsonText.substring(startIndex, endIndex + 1)
            } else {
                // Eğer { } bulamazsa eski markdown temizleme mantığını dene
                if (jsonText.startsWith("```json")) {
                    jsonText = jsonText.substringAfter("```json")
                }
                if (jsonText.startsWith("```")) {
                    jsonText = jsonText.substringAfter("```")
                }
                if (jsonText.endsWith("```")) {
                    jsonText = jsonText.substringBeforeLast("```")
                }
                jsonText = jsonText.trim()
            }

            Log.d(TAG, "Gemini JSON: $jsonText")

            val gson = Gson()
            val result = gson.fromJson(jsonText, GeminiOcrResponse::class.java)

            return@withContext result.items.map { item ->
                OcrProductItem(
                    rawText = "${item.code ?: ""} ${item.name} ${item.quantity} ${item.price} ${item.total}".trim(),
                    productCode = item.code?.takeIf { it.isNotBlank() },
                    extractedName = item.name.takeIf { it.isNotBlank() } ?: "Belirsiz Ürün",
                    extractedQuantity = item.quantity.toInt().coerceAtLeast(1),
                    extractedPrice = item.price,
                    extractedTotal = item.total,
                    confidenceScore = 95, // AI model confidence
                    isProbableHeader = false
                )
            }

        } catch (e: JsonSyntaxException) {
            Log.e(TAG, "JSON Parse Hatası", e)
            throw Exception("Fatura anlaşılamadı (JSON hatası). Lütfen daha net bir fotoğraf çekin.")
        } catch (e: Exception) {
            Log.e(TAG, "Gemini API Hatası", e)
            val msg = e.message ?: ""
            when {
                msg.contains("API key not valid", ignoreCase = true) || msg.contains("400") -> {
                    throw Exception("API Anahtarı geçersiz! GeminiConfig.kt'yi kontrol et.")
                }
                msg.contains("404") || msg.contains("not found", ignoreCase = true) -> {
                    throw Exception("Model bulunamadı (404). Google gemini-3.6-flash modelini kapatmış olabilir.")
                }
                msg.contains("429") || msg.contains("quota", ignoreCase = true) -> {
                    throw Exception("Gemini API kotası doldu (429). Daha sonra tekrar deneyin.")
                }
                else -> throw Exception("Gemini hatası: ${e.localizedMessage}")
            }
        }
    }
}
