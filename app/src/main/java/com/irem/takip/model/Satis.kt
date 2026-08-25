package com.irem.takip.model

import com.irem.takip.FiscalYearManager

import com.irem.takip.util.EpochMillisSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SatisDetay(
    @SerialName("productId")
    val productId: String = "",
    @SerialName("urunAd")
    val urunAd: String = "",
    @SerialName("adet")
    val adet: Int = 0,
    @SerialName("birimFiyat")
    val birimFiyat: Double = 0.0,
    @SerialName("iskontoOran")
    val iskontoOran: Double = 0.0,
    @SerialName("iskontoTutar")
    val iskontoTutar: Double = 0.0,
    @SerialName("satirToplam")
    val satirToplam: Double = 0.0
)

@Serializable
data class Satis(
    @SerialName("id")
    val id: String = "",
    @SerialName("cari_id")
    val cariId: String = "",
    @SerialName("cari_ad")
    val cariAd: String = "",
    @Serializable(with = EpochMillisSerializer::class)
    @SerialName("tarih")
    val tarih: Long = 0L,
    @SerialName("urunler")
    val urunler: List<SatisDetay> = emptyList(),
    @SerialName("ara_toplam")
    val araToplam: Double = 0.0,
    @SerialName("iskonto_toplam")
    val iskontoToplam: Double = 0.0,
    @SerialName("kdv_oran")
    val kdvOran: Double = 0.0,
    @SerialName("kdv_tutar")
    val kdvTutar: Double = 0.0,
    @SerialName("toplam_tutar")
    val genelToplam: Double = 0.0,
    @SerialName("alinan_nakit")
    val alinanNakit: Double = 0.0,
    @SerialName("silindi")
    val deleted: Boolean? = null,
    @SerialName("odeme_turu")
    val depo: String = "MERKEZ",
    @SerialName("yil")
    val yil: Int = FiscalYearManager.activeYear
)
