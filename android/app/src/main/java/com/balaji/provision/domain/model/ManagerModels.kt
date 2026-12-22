package com.balaji.provision.domain.model

data class ManagerOrder(
    val id: String,
    val orderNumber: String,
    val status: String,
    val grandTotalPaise: Long,
    val createdAt: String,
    val paymentMethod: String?,
    val paymentStatus: String?,
    val codCollectedPaise: Long?,
    val recipientName: String,
    val phone: String,
    val addressLines: String,
    val customerNote: String?,
    val itemSubtotalPaise: Long,
    val deliveryFeePaise: Long,
    val taxPaise: Long,
    val couponCode: String? = null,
    val lat: Double? = null,
    val lng: Double? = null
) {
    val statusLabel: String
        get() = status.replace('_', ' ').replaceFirstChar { it.uppercase() }

    val isCod: Boolean
        get() = paymentMethod == "cod"

    /** Where the order sits in the staff app: waiting for an answer, being worked on, or finished. */
    val group: OrderGroup
        get() = when (status) {
            "pending_review" -> OrderGroup.New
            "delivered", "cancelled", "rejected", "delivery_failed" -> OrderGroup.Done
            else -> OrderGroup.InProgress
        }

    /** The one thing to do next, or null for a finished order. */
    val nextStep: ManagerOrderAction?
        get() = actions.firstOrNull { !it.destructive }

    /** Rejecting, cancelling or a failed delivery: kept apart from [nextStep] on screen. */
    val stopAction: ManagerOrderAction?
        get() = actions.firstOrNull { it.destructive }

    /** Accepted and not yet packed: the items are ticked off as they go into the bag. */
    val isPacking: Boolean
        get() = status == "accepted" || status == "preparing"

    /** The items can still be reduced or removed; the server decides the same way. */
    val canChangeItems: Boolean
        get() = status == "pending_review" || isPacking

    val canAssignRider: Boolean
        get() = status == "ready_for_dispatch" || status == "out_for_delivery"

    val actions: List<ManagerOrderAction>
        get() = when (status) {
            "pending_review" -> listOf(
                ManagerOrderAction("accepted", "Accept order"),
                ManagerOrderAction("rejected", "Reject order", requiresReason = true, destructive = true)
            )
            "accepted" -> listOf(
                ManagerOrderAction("preparing", "Start preparing"),
                ManagerOrderAction("cancelled", "Cancel order", requiresReason = true, destructive = true)
            )
            "preparing" -> listOf(
                ManagerOrderAction("ready_for_dispatch", "Ready for dispatch"),
                ManagerOrderAction("cancelled", "Cancel order", requiresReason = true, destructive = true)
            )
            "ready_for_dispatch" -> listOf(
                ManagerOrderAction("out_for_delivery", "Dispatch delivery"),
                ManagerOrderAction("cancelled", "Cancel order", requiresReason = true, destructive = true)
            )
            "out_for_delivery" -> listOf(
                ManagerOrderAction("delivered", "Mark delivered"),
                ManagerOrderAction("delivery_failed", "Delivery failed", requiresReason = true, destructive = true)
            )
            else -> emptyList()
        }
}

enum class OrderGroup { New, InProgress, Done }

data class ManagerOrderAction(
    val toStatus: String,
    val label: String,
    val requiresReason: Boolean = false,
    val destructive: Boolean = false
) {
    /** The photo the server insists on before this step, as its proof stage. */
    val proofStage: String?
        get() = when (toStatus) {
            "out_for_delivery" -> "dispatch"
            "delivered" -> "delivery"
            else -> null
        }
}

data class ManagerOrderLine(
    val id: String,
    val name: String,
    val quantityLabel: String,
    val unitPricePaise: Long,
    val lineTotalPaise: Long,
    val removed: Boolean,
    val removedReason: String?,
    val imagePath: String? = null,
    val isFreeItem: Boolean = false,
    val productId: String? = null,
    val qtyBase: Long = 0L,
    val quantityType: String? = null,
    val unitLabel: String? = null
) {
    val isWeighted: Boolean
        get() = isWeightedType(quantityType)
}

data class LowStockProduct(
    val id: String,
    val name: String,
    val sku: String,
    val stockQty: Long,
    val threshold: Long,
    val quantityType: String,
    val unitLabel: String,
    val priceBasisQty: Long = 0L,
    val pricePaise: Long = 0L,
    val mrpPaise: Long? = null
) {
    val quantityLabel: String
        get() = formatBaseQuantity(quantityType, stockQty, unitLabel)

    /** "52 kg" for loose items, a bare count for packs. */
    val plainStock: String
        get() = if (isWeighted) quantityLabel else stockQty.toString()

    val hasDiscount: Boolean
        get() = mrpPaise != null && mrpPaise > pricePaise

    val discountPercent: Int
        get() {
            val list = mrpPaise ?: return 0
            if (list <= pricePaise || list <= 0L) return 0
            return ((list - pricePaise) * 100 / list).toInt()
        }

    /** The unit the stored price applies to, so a weighted price is never mistaken for a pack. */
    val priceUnitLabel: String
        get() = when {
            !isWeighted -> "pack"
            priceBasisQty == 1000L -> "kg"
            priceBasisQty == 100L -> "100g"
            else -> "g"
        }

    val isWeighted: Boolean
        get() = isWeightedType(quantityType)
}

/** A notification a manager typed for every customer. [status]: sent, sending, not_sent or failed. */
data class Announcement(
    val id: String,
    val title: String,
    val body: String,
    val phones: Int,
    val createdAt: String,
    val status: String
)

/** The latest notifications, and how many customer phones the next one would reach. */
data class Announcements(val phones: Int, val items: List<Announcement>)

data class RiderOption(
    val id: String,
    val name: String,
    val phone: String?
)

/** Sold by weight. The live shop stores "WEIGHTED", older test data "weighted". */
fun isWeightedType(quantityType: String?): Boolean = quantityType.equals("weighted", ignoreCase = true)

fun formatBaseQuantity(quantityType: String?, qtyBase: Long, unitLabel: String?): String {
    if (isWeightedType(quantityType)) {
        val kg = qtyBase / 1000
        val grams = qtyBase % 1000
        return when {
            kg > 0 && grams > 0 -> "$kg kg $grams g"
            kg > 0 -> "$kg kg"
            else -> "$grams g"
        }
    }
    return "$qtyBase x ${unitLabel?.takeIf { it.isNotBlank() } ?: "pack"}"
}
