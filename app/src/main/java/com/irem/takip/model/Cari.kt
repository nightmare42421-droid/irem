package com.irem.takip.model

import com.irem.takip.FiscalYearManager

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Cari(
    @SerialName("id")
    val id: String = "",
    @SerialName("ad")
    val name: String = "",
    @SerialName("telefon")
    val phone: String = "",
    @SerialName("adres")
    val address: String = "",
    @SerialName("grup_adi")
    val groupName: String = "",
    @SerialName("tip")
    val type: String = "Müşteri",
    @SerialName("bakiye")
    val balance: Double = 0.0,
    @SerialName("yil")
    val yil: Int = FiscalYearManager.activeYear
)
