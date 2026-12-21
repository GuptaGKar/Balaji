package com.balaji.provision.domain.model

/** A stored print job, as shown in the staff history. */
data class LabelPrintJob(
    val id: String,
    val status: String,
    val protocol: String,
    val labelCount: Int,
    val printedCount: Int,
    val printerName: String?,
    val error: String?,
    val createdAt: String,
    val finishedAt: String?,
    val items: List<LabelPrintJobItem>
) {
    val isInterrupted: Boolean
        get() = status == "started"
}

data class LabelPrintJobItem(
    val productId: String?,
    val productName: String,
    val variantLabel: String?,
    val barcode: String,
    val unitPricePaise: Long,
    val mrpPaise: Long?,
    val copies: Int
)
