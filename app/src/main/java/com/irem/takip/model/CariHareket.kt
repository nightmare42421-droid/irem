package com.irem.takip.model

import com.irem.takip.FiscalYearManager

import com.irem.takip.util.EpochMillisSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
data class CariHareket(
    @SerialName("id")
    val id: String = "",
    @SerialName("cari_id")
    val cariId: String = "",
    @Serializable(with = EpochMillisSerializer::class)
    @SerialName("tarih")
    val tarih: Long = 0L,
    @SerialName("aciklama")
    val aciklama: String? = null,
    @SerialName("islem_turu")
    val tur: String? = null,
    @SerialName("ref_id")
    val refId: String? = null,
    @SerialName("tutar")
    val tutar: Double? = null,
    @SerialName("silindi")
    val deleted: Boolean? = null,
    @SerialName("yil")
    val yil: Int = FiscalYearManager.activeYear,
    @SerialName("odeme_turu")
    val indirimStr: String? = null
) {
    val indirimTutari: Double
        get() = indirimStr?.toDoubleOrNull() ?: 0.0

    /** Supabase tutar alanı >= 0 tutulur; ekran bakiyesi işlem türüne göre işaretlenir. */
    val signedTutar: Double
        get() = when (tur?.uppercase(Locale.ROOT)) {
            "TAHSİLAT", "TAHSILAT", "ALACAK" -> -(tutar ?: 0.0)
            else -> tutar ?: 0.0
        }
}
