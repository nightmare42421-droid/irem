package com.irem.takip.model

import kotlinx.serialization.Serializable

@Serializable
data class OcrAlias(
    val id: String = java.util.UUID.randomUUID().toString(),
    val productId: String = "",
    val aliasName: String = "",
    val yil: Int = 2026
)
