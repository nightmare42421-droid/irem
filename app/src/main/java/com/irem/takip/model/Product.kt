package com.irem.takip.model

import com.irem.takip.FiscalYearManager

import com.irem.takip.util.FlexibleIntSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TedarikciFiyat(
    @SerialName("tedarikci_ad")
    val tedarikciAd: String = "",
    @SerialName("fiyat")
    val fiyat: Double = 0.0,
    @SerialName("son_alim_tarihi")
    val sonAlimTarihi: Long = 0L
)

@Serializable
data class Product(
    @SerialName("id")
    val id: String = "",
    @SerialName("name")
    val name: String = "",
    @SerialName("category")
    val category: String = "",
    @Serializable(with = FlexibleIntSerializer::class)
    @SerialName("center_stock")
    val centerStock: Int = 0,
    @Serializable(with = FlexibleIntSerializer::class)
    @SerialName("vehicle_stock")
    val vehicleStock: Int = 0,
    @SerialName("alis_fiyati")
    val purchasePrice: Double = 0.0,
    @SerialName("satis_fiyati")
    val salePrice: Double = 0.0,
    @SerialName("favori")
    val isFavorite: Boolean = false,
    @SerialName("barkod")
    val barcode: String = "",
    @SerialName("yil")
    val yil: Int = FiscalYearManager.activeYear,
    @SerialName("tedarikci_fiyatlari")
    val tedarikciFiyatlari: List<TedarikciFiyat> = emptyList()
)
