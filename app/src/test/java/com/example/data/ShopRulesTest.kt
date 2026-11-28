package com.example.data

import com.example.data.model.DeliveryArea
import com.example.data.model.OrderStatus
import com.example.data.model.PaymentMethod
import com.example.data.model.ShopConfig
import com.example.data.model.ShopCategories
import com.example.data.model.ShopKind
import com.example.data.model.ShopProduct
import com.example.data.model.ShopRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShopRulesTest {

    @Test
    fun deliveryChargesAreDhaka70AndOutside120() {
        assertEquals(70L, DeliveryArea.INSIDE_DHAKA.charge)
        assertEquals(120L, DeliveryArea.OUTSIDE_DHAKA.charge)
        assertEquals(DeliveryArea.OUTSIDE_DHAKA, DeliveryArea.fromKey("outside"))
        assertEquals(DeliveryArea.INSIDE_DHAKA, DeliveryArea.fromKey(null))
    }

    @Test
    fun totalIsPriceTimesQtyPlusDelivery() {
        assertEquals(1070L, ShopRules.total(500L, 2L, DeliveryArea.INSIDE_DHAKA))
        assertEquals(1120L, ShopRules.total(500L, 2L, DeliveryArea.OUTSIDE_DHAKA))
        // quantity is clamped to 1..MAX_QTY
        assertEquals(500L, ShopRules.subtotal(500L, 0L))
        assertEquals(500L * ShopRules.MAX_QTY, ShopRules.subtotal(500L, 999L))
    }

    @Test
    fun takaFormatting() {
        assertEquals("৳1,250", ShopRules.taka(1250L))
        assertEquals("৳70", ShopRules.taka(70L))
    }

    @Test
    fun bangladeshiPhoneNormalization() {
        assertEquals("01712345678", ShopRules.normalizePhone("01712345678"))
        assertEquals("01712345678", ShopRules.normalizePhone("+880 1712-345678"))
        assertEquals("01912345678", ShopRules.normalizePhone("8801912345678"))
        assertNull(ShopRules.normalizePhone("01212345678"))
        assertNull(ShopRules.normalizePhone("0171234567"))
        assertNull(ShopRules.normalizePhone("hello"))
    }

    @Test
    fun paymentMethodsAndTrxId() {
        assertEquals(listOf("bkash", "nagad", "cod"), PaymentMethod.entries.map { it.key })
        assertTrue(PaymentMethod.BKASH.needsTrxId)
        assertTrue(PaymentMethod.NAGAD.needsTrxId)
        assertFalse(PaymentMethod.COD.needsTrxId)
    }

    @Test
    fun validateOrder() {
        assertTrue(ShopRules.validateOrder("Rahim", "01712345678", "House 1, Road 2, Mirpur", PaymentMethod.COD, "").isEmpty())
        assertEquals(1, ShopRules.validateOrder("Rahim", "01712345678", "House 1, Road 2", PaymentMethod.BKASH, "").size)
        assertTrue(ShopRules.validateOrder("Rahim", "01712345678", "House 1, Road 2", PaymentMethod.NAGAD, "8N7A6B5C").isEmpty())
        assertEquals(3, ShopRules.validateOrder("", "123", "", PaymentMethod.COD, "").size)
    }

    @Test
    fun productDiscountAndAvailability() {
        val p = ShopProduct(price = 750L, oldPrice = 1000L, stock = 3L)
        assertEquals(25, p.discountPercent)
        assertTrue(p.isAvailable)
        assertEquals(0, p.copy(oldPrice = 0L).discountPercent)
        assertFalse(p.copy(status = "sold").isAvailable)
        assertFalse(p.copy(stock = 0L).isAvailable)
    }

    @Test
    fun keysMatchFirestoreRules() {
        assertEquals(listOf("new", "used"), ShopKind.entries.map { it.key })
        assertEquals(listOf("pending", "confirmed", "shipped", "delivered", "cancelled"), OrderStatus.entries.map { it.key })
        assertEquals(ShopCategories.ALL.size, ShopCategories.EMOJI.size)
        assertTrue(ShopCategories.ALL.all { it.length <= 40 })
        assertEquals("ভালো", ShopCategories.conditionLabel("good"))
    }

    @Test
    fun secondHandBuyersPayTheSellerNotTheAdmin() {
        val admin = ShopConfig(bkashNumber = "01711111111", nagadNumber = "01811111111")
        val used = ShopProduct(kind = ShopKind.USED, sellerBkash = "01922222222")
        val newItem = ShopProduct(kind = ShopKind.NEW)
        assertEquals("01922222222", ShopRules.payNumber(used, admin, PaymentMethod.BKASH))
        assertEquals("", ShopRules.payNumber(used, admin, PaymentMethod.NAGAD))
        assertEquals("01711111111", ShopRules.payNumber(newItem, admin, PaymentMethod.BKASH))
        assertEquals(listOf(PaymentMethod.BKASH, PaymentMethod.COD), ShopRules.paymentOptions(used, admin))
        assertEquals(PaymentMethod.entries.toList(), ShopRules.paymentOptions(newItem, admin))
        assertEquals(listOf(PaymentMethod.COD), ShopRules.paymentOptions(ShopProduct(kind = ShopKind.USED), admin))
    }

    @Test
    fun sellerMustGiveABkashOrNagadNumber() {
        assertTrue(ShopRules.validateSellerPayNumbers("", "") != null)
        assertNull(ShopRules.validateSellerPayNumbers("01712345678", ""))
        assertNull(ShopRules.validateSellerPayNumbers("", "+8801812345678"))
        assertTrue(ShopRules.validateSellerPayNumbers("123", "") != null)
        assertTrue(ShopRules.validateSellerPayNumbers("01712345678", "999") != null)
    }

    @Test
    fun deliveredPostsExpireAfterOneHour() {
        assertEquals(3_600_000L, ShopRules.AUTO_DELETE_AFTER_MS)
        val now = 1_000_000_000L
        assertFalse(ShopProduct().isExpired(now))
        assertFalse(ShopProduct(deleteAtMs = now + 1).isExpired(now))
        assertTrue(ShopProduct(deleteAtMs = now).isExpired(now))
        assertTrue(ShopProduct(deleteAtMs = now - ShopRules.AUTO_DELETE_AFTER_MS).isExpired(now))
    }
}
