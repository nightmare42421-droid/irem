package com.irem.takip.model

import com.irem.takip.FiscalYearManager

import com.irem.takip.util.EpochMillisSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CekSenet(
    @SerialName("id")
    val id: String = "",
    @SerialName("cari_id")
    val cariId: String = "",
    @SerialName("cari_ad")
    val cariAd: String? = null,
    @SerialName("tur")
    val tip: String? = null,
    @SerialName("is_alacak")
    val isAlacak: Boolean? = null,
    @SerialName("seri_no")
    val seriNo: String? = null,
    @SerialName("banka_adi")
    val bankaAdi: String? = null,
    @SerialName("sube_adi")
    val subeAdi: String? = null,
    @SerialName("hesap_no")
    val hesapNo: String? = null,
    @SerialName("tutar")
    val tutar: Double? = null,
    @Serializable(with = EpochMillisSerializer::class)
    @SerialName("vade_tarihi")
    val vadetarihi: Long? = null,
    @SerialName("durum")
    val durum: String? = null,
    @SerialName("aciklama")
    val aciklama: String? = null,
    @Serializable(with = EpochMillisSerializer::class)
    @SerialName("tahsil_tarihi")
    val tahsilTarihi: Long? = null,
    @SerialName("yil")
    val yil: Int = FiscalYearManager.activeYear
)
