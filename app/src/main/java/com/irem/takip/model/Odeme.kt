package com.irem.takip.model

import com.irem.takip.FiscalYearManager

import com.irem.takip.util.EpochMillisSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Odeme(
    @SerialName("id")
    val id: String = "",
    @SerialName("cari_id")
    val cariId: String = "",
    @SerialName("cari_ad")
    val cariAd: String = "",
    @SerialName("tutar")
    val tutar: Double = 0.0,
    @Serializable(with = EpochMillisSerializer::class)
    @SerialName("tarih")
    val tarih: Long = 0L,
    @SerialName("odeme_turu")
    val odemeTipi: String = "NAKIT",
    @SerialName("is_borc")
    val isBorc: Boolean = false,
    @SerialName("aciklama")
    val aciklama: String = "",
    @SerialName("banka_adi")
    val bankaAdi: String = "",
    @SerialName("hesap_no")
    val hesapNo: String = "",
    @SerialName("referans_no")
    val referansNo: String = "",
    @SerialName("kart_son_dort")
    val kartSonDort: String = "",
    @SerialName("taksit_sayisi")
    val taksitSayisi: Int = 0,
    @SerialName("komisyon_oran")
    val komisyonOran: Double = 0.0,
    @SerialName("yil")
    val yil: Int = FiscalYearManager.activeYear
)
