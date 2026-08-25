package com.irem.takip.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Masraf(
    val id: String = UUID.randomUUID().toString(),
    val baslik: String = "",
    val tutar: Double = 0.0,
    val tarih: String = "",
    val aciklama: String = "",
    val yil: Int = 2026
)
