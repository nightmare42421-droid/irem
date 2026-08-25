package com.irem.takip.model

import com.irem.takip.FiscalYearManager

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CariGroup(
    @SerialName("id")
    val id: String = "",
    @SerialName("ad")
    val name: String = "",
    @SerialName("yil")
    val yil: Int = FiscalYearManager.activeYear
)
