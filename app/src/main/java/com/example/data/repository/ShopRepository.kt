package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.data.model.DeliveryArea
import com.example.data.model.OrderStatus
import com.example.data.model.PaymentMethod
import com.example.data.model.ShopConfig
import com.example.data.model.ShopKind
import com.example.data.model.ShopOrder
import com.example.data.model.ShopProduct
import com.example.data.model.ShopRules
import com.example.util.MediaHost
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Firestore:
 *  shopProducts/{id} — products of both markets (field `kind` = "new" | "used").
 *  shopOrders/{id}   — every order; the admin's Order Box lists them all, a buyer sees their own.
 *  settings/shopConfig — admin's bKash / Nagad numbers + shop banner.
 * Product photos are hosted on catbox (Firebase Storage has no billing).
 */
class ShopRepository(private val context: Context) {
    private val db by lazy { FirebaseProviders.firestore(context) }

    /**
     * Live product list. Posts whose delete time has passed (1 h after delivery) are hidden at once
     * and deleted from Firestore by whichever signed-in phone sees them first (rules allow that).
     */
    fun observeProducts(kind: ShopKind): Flow<Result<List<ShopProduct>>> = callbackFlow {
        var latest: List<DocumentSnapshot>? = null
        val purged = HashSet<String>()
        fun publish() {
            val docs = latest ?: return
            val now = System.currentTimeMillis()
            val live = ArrayList<ShopProduct>(docs.size)
            for (doc in docs) {
                val p = doc.toProduct()
                if (p.isExpired(now)) {
                    if (purged.add(doc.id)) doc.reference.delete()
                } else live += p
            }
            trySend(Result.success(live.sortedByDescending { it.createdAtMs }))
        }
        val reg = db.collection("shopProducts").whereEqualTo("kind", kind.key).limit(500)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                latest = snap?.documents.orEmpty()
                publish()
            }
        // Re-check every minute so a post vanishes on time even if nothing else changes.
        val ticker = launch {
            while (true) {
                kotlinx.coroutines.delay(60_000L)
                publish()
            }
        }
        awaitClose {
            ticker.cancel()
            reg.remove()
        }
    }.catch { e ->
        if (e is CancellationException) throw e
        emit(Result.failure(e))
    }

    /** Compresses a picked photo (max 1280 px, JPEG) and uploads it; returns the https link. */
    suspend fun uploadPhoto(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val bytes = compress(uri)
                ?: context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(java.io.IOException("ছবিটা খোলা যায়নি"))
            MediaHost.uploadImageBytes(context, bytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun compress(uri: Uri): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1280) sample *= 2
        val bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val scale = 1280f / maxOf(bmp.width, bmp.height)
        val out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        ByteArrayOutputStream().use { os ->
            out.compress(Bitmap.CompressFormat.JPEG, 85, os)
            os.toByteArray()
        }
    }.getOrNull()

    /** Creates ([ShopProduct.id] blank) or updates a product. */
    suspend fun saveProduct(p: ShopProduct): Result<String> = try {
        val ref = if (p.id.isBlank()) db.collection("shopProducts").document() else db.collection("shopProducts").document(p.id)
        val data = mutableMapOf<String, Any>(
            "kind" to p.kind.key,
            "title" to p.title.trim().take(120),
            "price" to p.price,
            "oldPrice" to p.oldPrice,
            "category" to p.category.take(40),
            "description" to p.description.trim().take(3000),
            "images" to p.images.take(ShopRules.MAX_IMAGES),
            "stock" to p.stock,
            "condition" to p.condition.take(20),
            "location" to p.location.trim().take(80),
            "sellerUid" to p.sellerUid,
            "sellerName" to p.sellerName.trim().take(80),
            "sellerPhone" to p.sellerPhone.take(15),
            "sellerBkash" to p.sellerBkash.take(15),
            "sellerNagad" to p.sellerNagad.take(15),
            "status" to p.status,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (p.id.isBlank()) {
            data["createdAt"] = FieldValue.serverTimestamp()
            ref.set(data).await()
        } else {
            ref.update(data).await()
        }
        Result.success(ref.id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun setProductStatus(id: String, status: String): Result<Unit> = runWrite {
        db.collection("shopProducts").document(id).update(mapOf("status" to status, "updatedAt" to FieldValue.serverTimestamp())).await()
    }

    suspend fun deleteProduct(id: String): Result<Unit> = runWrite {
        db.collection("shopProducts").document(id).delete().await()
    }

    /** Places an order; the server-side rules re-check the price and delivery charge. */
    suspend fun placeOrder(o: ShopOrder): Result<String> = try {
        val ref = db.collection("shopOrders").document()
        ref.set(
            mapOf(
                "productId" to o.productId,
                "productTitle" to o.productTitle.take(120),
                "productImage" to o.productImage.take(500),
                "kind" to o.kind.key,
                "unitPrice" to o.unitPrice,
                "quantity" to o.quantity,
                "deliveryArea" to o.deliveryArea.key,
                "deliveryCharge" to o.deliveryArea.charge,
                "total" to ShopRules.total(o.unitPrice, o.quantity, o.deliveryArea),
                "customerName" to o.customerName.trim().take(80),
                "customerPhone" to (ShopRules.normalizePhone(o.customerPhone) ?: o.customerPhone),
                "address" to o.address.trim().take(300),
                "note" to o.note.trim().take(300),
                "paymentMethod" to o.paymentMethod.key,
                "trxId" to o.trxId.trim().take(40),
                "buyerUid" to o.buyerUid,
                "sellerUid" to o.sellerUid,
                "sellerName" to o.sellerName.take(80),
                "sellerPhone" to o.sellerPhone.take(15),
                "status" to OrderStatus.PENDING.key,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(ref.id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    /** Admin: every order (newest first). Buyer ([buyerUid] set): only their own orders. */
    /** All orders (admin), a buyer's own orders, or orders for a seller's items. */
    fun observeOrders(buyerUid: String? = null, sellerUid: String? = null): Flow<Result<List<ShopOrder>>> = callbackFlow {
        val base = db.collection("shopOrders")
        val query = when {
            buyerUid != null -> base.whereEqualTo("buyerUid", buyerUid).limit(200)
            sellerUid != null -> base.whereEqualTo("sellerUid", sellerUid).limit(300)
            else -> base.limit(500)
        }
        val reg = query.addSnapshotListener { snap, error ->
            if (error != null) {
                trySend(Result.failure(error))
                return@addSnapshotListener
            }
            trySend(Result.success(snap?.documents.orEmpty().map { it.toOrder() }.sortedByDescending { it.createdAtMs }))
        }
        awaitClose { reg.remove() }
    }.catch { e ->
        if (e is CancellationException) throw e
        emit(Result.failure(e))
    }

    suspend fun setOrderStatus(id: String, status: OrderStatus): Result<Unit> = runWrite {
        db.collection("shopOrders").document(id).update(mapOf("status" to status.key, "updatedAt" to FieldValue.serverTimestamp())).await()
    }

    /**
     * Moves [order] to [status] and keeps the product in step:
     *  - delivered → 2nd hand: marked sold and deleted 1 h later; New: stock goes down by the
     *    quantity, and at 0 stock the post is marked sold and deleted 1 h later.
     *  - a delivered order reopened → the scheduled delete is cancelled (and New stock restored).
     */
    suspend fun setOrderStatus(order: ShopOrder, status: OrderStatus): Result<Unit> {
        val r = setOrderStatus(order.id, status)
        if (r.isFailure || order.productId.isBlank()) return r
        val wasDelivered = order.status == OrderStatus.DELIVERED
        when {
            status == OrderStatus.DELIVERED && !wasDelivered -> runCatching { scheduleProductRemoval(order) }
            wasDelivered && status != OrderStatus.DELIVERED -> runCatching { cancelProductRemoval(order) }
        }
        return r
    }

    private suspend fun scheduleProductRemoval(order: ShopOrder) {
        val ref = db.collection("shopProducts").document(order.productId)
        val snap = ref.get().await()
        if (!snap.exists()) return
        val deleteAt = com.google.firebase.Timestamp(java.util.Date(System.currentTimeMillis() + ShopRules.AUTO_DELETE_AFTER_MS))
        val update = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
        if (order.kind == ShopKind.USED) {
            update["status"] = "sold"
            update["deleteAt"] = deleteAt
        } else {
            val left = ((snap.getLong("stock") ?: 0L) - order.quantity).coerceAtLeast(0L)
            update["stock"] = left
            if (left == 0L) {
                update["status"] = "sold"
                update["deleteAt"] = deleteAt
            }
        }
        ref.update(update).await()
    }

    private suspend fun cancelProductRemoval(order: ShopOrder) {
        val ref = db.collection("shopProducts").document(order.productId)
        val snap = ref.get().await()
        if (!snap.exists()) return
        val update = mutableMapOf<String, Any>(
            "status" to "active",
            "deleteAt" to FieldValue.delete(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (order.kind == ShopKind.NEW) update["stock"] = ((snap.getLong("stock") ?: 0L) + order.quantity).coerceAtMost(100_000L)
        ref.update(update).await()
    }

    fun observeConfig(): Flow<ShopConfig> = callbackFlow {
        val reg = db.collection("settings").document("shopConfig").addSnapshotListener { snap, _ ->
            trySend(
                ShopConfig(
                    bkashNumber = snap?.getString("bkashNumber").orEmpty(),
                    nagadNumber = snap?.getString("nagadNumber").orEmpty(),
                    bannerText = snap?.getString("bannerText").orEmpty()
                )
            )
        }
        awaitClose { reg.remove() }
    }.catch { e ->
        if (e is CancellationException) throw e
        emit(ShopConfig())
    }

    suspend fun saveConfig(uid: String, c: ShopConfig): Result<Unit> = runWrite {
        db.collection("settings").document("shopConfig").set(
            mapOf(
                "bkashNumber" to c.bkashNumber.filter { it.isDigit() }.take(15),
                "nagadNumber" to c.nagadNumber.filter { it.isDigit() }.take(15),
                "bannerText" to c.bannerText.trim().take(160),
                "updatedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    private suspend fun runWrite(block: suspend () -> Unit): Result<Unit> = try {
        block()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun DocumentSnapshot.toProduct() = ShopProduct(
        id = id,
        kind = ShopKind.fromKey(getString("kind")),
        title = getString("title").orEmpty(),
        price = getLong("price") ?: 0L,
        oldPrice = getLong("oldPrice") ?: 0L,
        category = getString("category").orEmpty(),
        description = getString("description").orEmpty(),
        images = (get("images") as? List<*>)?.filterIsInstance<String>().orEmpty(),
        stock = getLong("stock") ?: 0L,
        condition = getString("condition").orEmpty(),
        location = getString("location").orEmpty(),
        sellerUid = getString("sellerUid").orEmpty(),
        sellerName = getString("sellerName").orEmpty(),
        sellerPhone = getString("sellerPhone").orEmpty(),
        sellerBkash = getString("sellerBkash").orEmpty(),
        sellerNagad = getString("sellerNagad").orEmpty(),
        deleteAtMs = getTimestamp("deleteAt")?.toDate()?.time ?: 0L,
        status = getString("status") ?: "active",
        createdAtMs = getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis()
    )

    private fun DocumentSnapshot.toOrder() = ShopOrder(
        id = id,
        productId = getString("productId").orEmpty(),
        productTitle = getString("productTitle").orEmpty(),
        productImage = getString("productImage").orEmpty(),
        kind = ShopKind.fromKey(getString("kind")),
        unitPrice = getLong("unitPrice") ?: 0L,
        quantity = getLong("quantity") ?: 1L,
        deliveryArea = DeliveryArea.fromKey(getString("deliveryArea")),
        deliveryCharge = getLong("deliveryCharge") ?: 0L,
        total = getLong("total") ?: 0L,
        customerName = getString("customerName").orEmpty(),
        customerPhone = getString("customerPhone").orEmpty(),
        address = getString("address").orEmpty(),
        note = getString("note").orEmpty(),
        paymentMethod = PaymentMethod.fromKey(getString("paymentMethod")),
        trxId = getString("trxId").orEmpty(),
        buyerUid = getString("buyerUid").orEmpty(),
        sellerUid = getString("sellerUid").orEmpty(),
        sellerName = getString("sellerName").orEmpty(),
        sellerPhone = getString("sellerPhone").orEmpty(),
        status = OrderStatus.fromKey(getString("status")),
        createdAtMs = getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis()
    )
}
