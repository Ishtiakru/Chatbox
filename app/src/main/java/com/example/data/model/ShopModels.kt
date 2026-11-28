package com.example.data.model

/**
 * Chatbox Shop — two markets:
 *  • NEW  ("New Shopping"): only the admin posts products (Daraz-style store).
 *  • USED ("2nd Hand Shopping"): the admin and any customer can post their own item for sale.
 * Every order goes to the admin's Order Box; the admin delivers.
 */
enum class ShopKind(val key: String, val label: String) {
    NEW("new", "New Shopping"),
    USED("used", "2nd Hand Shopping");

    companion object {
        fun fromKey(k: String?): ShopKind = entries.firstOrNull { it.key == k } ?: NEW
    }
}

data class ShopProduct(
    val id: String = "",
    val kind: ShopKind = ShopKind.NEW,
    val title: String = "",
    val price: Long = 0L,
    /** Price before discount (0 = no discount). */
    val oldPrice: Long = 0L,
    val category: String = ShopCategories.ALL.last(),
    val description: String = "",
    val images: List<String> = emptyList(),
    val stock: Long = 1L,
    /** 2nd-hand condition: "like_new" | "good" | "fair" ("" for new products). */
    val condition: String = "",
    val location: String = "",
    val sellerUid: String = "",
    val sellerName: String = "",
    val sellerPhone: String = "",
    /** 2nd hand: the seller's own bKash / Nagad numbers — buyers pay the seller, not the admin. */
    val sellerBkash: String = "",
    val sellerNagad: String = "",
    /** "active" | "sold" */
    val status: String = "active",
    val createdAtMs: Long = 0L,
    /** Set when an order is delivered: the post disappears everywhere after this time (0 = never). */
    val deleteAtMs: Long = 0L
) {
    fun isExpired(nowMs: Long): Boolean = deleteAtMs in 1..nowMs
    val discountPercent: Int
        get() = if (oldPrice > price && price > 0) (((oldPrice - price) * 100) / oldPrice).toInt() else 0
    val isAvailable: Boolean get() = status == "active" && stock > 0
}

enum class DeliveryArea(val key: String, val label: String, val charge: Long) {
    INSIDE_DHAKA("inside", "ঢাকার ভিতরে", 70L),
    OUTSIDE_DHAKA("outside", "ঢাকার বাইরে", 120L);

    companion object {
        fun fromKey(k: String?): DeliveryArea = entries.firstOrNull { it.key == k } ?: INSIDE_DHAKA
    }
}

enum class PaymentMethod(val key: String, val label: String) {
    BKASH("bkash", "bKash"),
    NAGAD("nagad", "Nagad"),
    COD("cod", "Cash on Delivery");

    /** bKash / Nagad: the customer sends money first and gives the transaction ID. */
    val needsTrxId: Boolean get() = this != COD

    companion object {
        fun fromKey(k: String?): PaymentMethod = entries.firstOrNull { it.key == k } ?: COD
    }
}

enum class OrderStatus(val key: String, val label: String) {
    PENDING("pending", "নতুন অর্ডার"),
    CONFIRMED("confirmed", "কনফার্মড"),
    SHIPPED("shipped", "ডেলিভারিতে"),
    DELIVERED("delivered", "ডেলিভারি হয়েছে"),
    CANCELLED("cancelled", "বাতিল");

    companion object {
        fun fromKey(k: String?): OrderStatus = entries.firstOrNull { it.key == k } ?: PENDING
    }
}

data class ShopOrder(
    val id: String = "",
    val productId: String = "",
    val productTitle: String = "",
    val productImage: String = "",
    val kind: ShopKind = ShopKind.NEW,
    val unitPrice: Long = 0L,
    val quantity: Long = 1L,
    val deliveryArea: DeliveryArea = DeliveryArea.INSIDE_DHAKA,
    val deliveryCharge: Long = 70L,
    val total: Long = 0L,
    val customerName: String = "",
    val customerPhone: String = "",
    val address: String = "",
    val note: String = "",
    val paymentMethod: PaymentMethod = PaymentMethod.COD,
    val trxId: String = "",
    val buyerUid: String = "",
    val sellerUid: String = "",
    val sellerName: String = "",
    val sellerPhone: String = "",
    val status: OrderStatus = OrderStatus.PENDING,
    val createdAtMs: Long = 0L
)

/** Admin's payment numbers shown to buyers who pick bKash / Nagad. */
data class ShopConfig(
    val bkashNumber: String = "",
    val nagadNumber: String = "",
    val bannerText: String = ""
)

object ShopCategories {
    val ALL = listOf(
        "মোবাইল ও গ্যাজেট", "ইলেকট্রনিক্স", "ফ্যাশন (ছেলে)", "ফ্যাশন (মেয়ে)", "জুতা ও ব্যাগ",
        "বিউটি ও হেলথ", "ঘর ও কিচেন", "গ্রোসারি", "বাচ্চাদের", "খেলাধুলা", "বই ও স্টেশনারি",
        "গাড়ি ও বাইক", "অন্যান্য"
    )
    val EMOJI = mapOf(
        "মোবাইল ও গ্যাজেট" to "📱", "ইলেকট্রনিক্স" to "💻", "ফ্যাশন (ছেলে)" to "👕", "ফ্যাশন (মেয়ে)" to "👗",
        "জুতা ও ব্যাগ" to "👟", "বিউটি ও হেলথ" to "💄", "ঘর ও কিচেন" to "🏠", "গ্রোসারি" to "🛒",
        "বাচ্চাদের" to "🧸", "খেলাধুলা" to "⚽", "বই ও স্টেশনারি" to "📚", "গাড়ি ও বাইক" to "🏍️", "অন্যান্য" to "🛍️"
    )
    val CONDITIONS = listOf("like_new" to "প্রায় নতুন", "good" to "ভালো", "fair" to "চলনসই")
    fun conditionLabel(key: String) = CONDITIONS.firstOrNull { it.first == key }?.second.orEmpty()
}

object ShopRules {
    const val MAX_QTY = 20L
    /** A post is removed from everywhere this long after its order is marked delivered. */
    const val AUTO_DELETE_AFTER_MS = 60L * 60L * 1000L
    const val MAX_IMAGES = 6
    private val BD_PHONE = Regex("^01[3-9][0-9]{8}$")

    /** "+8801712-345678" → "01712345678" (null when it isn't a Bangladeshi mobile number). */
    fun normalizePhone(raw: String): String? {
        var d = raw.filter { it.isDigit() }
        if (d.startsWith("880")) d = d.removePrefix("88")
        return d.takeIf { BD_PHONE.matches(it) }
    }

    fun subtotal(unitPrice: Long, qty: Long): Long = unitPrice * qty.coerceIn(1L, MAX_QTY)

    fun total(unitPrice: Long, qty: Long, area: DeliveryArea): Long = subtotal(unitPrice, qty) + area.charge

    /**
     * Where a buyer sends bKash / Nagad money: the seller's own numbers for 2nd-hand items,
     * the admin's numbers (Shop settings) for New Shopping.
     */
    fun payNumber(product: ShopProduct, config: ShopConfig, method: PaymentMethod): String = when (method) {
        PaymentMethod.COD -> ""
        PaymentMethod.BKASH -> if (product.kind == ShopKind.USED) product.sellerBkash else config.bkashNumber
        PaymentMethod.NAGAD -> if (product.kind == ShopKind.USED) product.sellerNagad else config.nagadNumber
    }

    /** Payment options a buyer can pick for [product] (COD always; bKash / Nagad only with a number). */
    fun paymentOptions(product: ShopProduct, config: ShopConfig): List<PaymentMethod> =
        PaymentMethod.entries.filter { it == PaymentMethod.COD || payNumber(product, config, it).isNotBlank() }

    /** Sell form check for the seller's bKash / Nagad numbers (2nd hand): null = OK. */
    fun validateSellerPayNumbers(bkash: String, nagad: String): String? {
        val b = bkash.trim()
        val n = nagad.trim()
        return when {
            b.isEmpty() && n.isEmpty() -> "আপনার bKash বা Nagad নম্বর দিন (ক্রেতা এই নম্বরে টাকা পাঠাবে)"
            b.isNotEmpty() && normalizePhone(b) == null -> "bKash নম্বর সঠিক নয় (01XXXXXXXXX)"
            n.isNotEmpty() && normalizePhone(n) == null -> "Nagad নম্বর সঠিক নয় (01XXXXXXXXX)"
            else -> null
        }
    }

    fun taka(amount: Long): String = "৳" + String.format(java.util.Locale.US, "%,d", amount)

    /** Problems with a checkout form, in Bengali (empty = OK). */
    fun validateOrder(name: String, phone: String, address: String, method: PaymentMethod, trxId: String): List<String> {
        val errors = mutableListOf<String>()
        if (name.trim().length < 2) errors += "নাম লিখুন"
        if (normalizePhone(phone) == null) errors += "সঠিক মোবাইল নম্বর দিন (01XXXXXXXXX)"
        if (address.trim().length < 5) errors += "ডেলিভারির ঠিকানা লিখুন"
        if (method.needsTrxId && trxId.trim().length < 6) errors += "${method.label} এর Transaction ID দিন"
        return errors
    }
}
