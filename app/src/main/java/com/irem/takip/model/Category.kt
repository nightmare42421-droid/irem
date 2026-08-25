package com.irem.takip.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Category(
    @SerialName("id")
    val id: String = "",

    @SerialName("ad")
    val name: String = ""
)
