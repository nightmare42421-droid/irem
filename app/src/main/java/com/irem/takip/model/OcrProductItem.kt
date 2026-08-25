package com.irem.takip.model

data class OcrProductItem(
    var id: String = java.util.UUID.randomUUID().toString(),
    var rawText: String = "",
    var productCode: String? = null,
    var extractedName: String = "",
    var extractedQuantity: Int = 1,
    var extractedPrice: Double = 0.0,
    var extractedTotal: Double = 0.0,
    var confidenceScore: Int = 0,
    var isProbableHeader: Boolean = false,
    var matchedProductId: String? = null,
    var matchedProductName: String? = null,
    var isNewProduct: Boolean = false,
    var isConfirmed: Boolean = false
)
