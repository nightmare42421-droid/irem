package com.irem.takip.model

import com.irem.takip.FiscalYearManager

import com.irem.takip.util.EpochMillisSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable as KSerializable
import java.io.Serializable

@KSerializable
data class TeklifDetay(
    @SerialName("product_id")
    val productId: String = "",
    @SerialName("urun_ad")
    val urunAd: String = "",
    @SerialName("adet")
    val adet: Int = 0,
    @SerialName("birim_fiyat")
    val birimFiyat: Double = 0.0,
    @SerialName("iskonto_oran")
    val iskontoOran: Double = 0.0,
    @SerialName("iskonto_tutar")
    val iskontoTutar: Double = 0.0,
    @SerialName("satir_toplam")
    val satirToplam: Double = 0.0
) : Serializable

@KSerializable
data class Teklif(
    @SerialName("id")
    val id: String = "",
    @SerialName("cari_id")
    val cariId: String = "",
    @SerialName("cari_ad")
    val cariAd: String = "",
    @KSerializable(with = EpochMillisSerializer::class)
    @SerialName("tarih")
    val tarih: Long = 0L,
    @KSerializable(with = EpochMillisSerializer::class)
    @SerialName("gecerlilik_tarih")
    val gecerlilikTarih: Long = 0L,
    @SerialName("teklif_tipi")
    val teklifTipi: String = "SATIS",
    @SerialName("durum")
    val durum: String = "BEKLEMEDE",
    @SerialName("urunler")
    val urunler: List<TeklifDetay> = emptyList(),
    @SerialName("ara_toplam")
    val araToplam: Double = 0.0,
    @SerialName("iskonto_toplam")
    val iskontoToplam: Double = 0.0,
    @SerialName("kdv_oran")
    val kdvOran: Double = 0.0,
    @SerialName("kdv_tutar")
    val kdvTutar: Double = 0.0,
    @SerialName("genel_toplam")
    val genelToplam: Double = 0.0,
    @SerialName("notlar")
    val notlar: String = "",
    @SerialName("yil")
    val yil: Int = FiscalYearManager.activeYear
) : Serializable
