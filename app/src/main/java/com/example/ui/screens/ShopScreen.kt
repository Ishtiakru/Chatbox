@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.text.selection.SelectionContainer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.flow.flatMapLatest
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.DeliveryArea
import com.example.data.model.OrderStatus
import com.example.data.model.PaymentMethod
import com.example.data.model.ShopCategories
import com.example.data.model.ShopConfig
import com.example.data.model.ShopKind
import com.example.data.model.ShopOrder
import com.example.data.model.ShopProduct
import com.example.data.model.ShopRules
import com.example.data.repository.ShopRepository
import com.example.ui.components.ChatboxUpdateBadge
import com.example.ui.i18n.Text
import com.example.util.friendlyFirestoreMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ShopOrange = Color(0xFFF85606)
private val ShopOrangeSoft = Color(0xFFFFF1EA)
private val UsedTeal = Color(0xFF0E9F8A)
private val UsedTealSoft = Color(0xFFE6F7F4)
private val ShopBg = Color(0xFFF5F5F7)
private val ShopInk = Color(0xFF1D1D1F)
private val ShopMuted = Color(0xFF6E6E73)

/** Opens a Shop page from outside (e.g. the shop posts strip on the Chatbox page). */
sealed interface ShopDeepLink {
    data class Product(val productId: String, val kind: ShopKind) : ShopDeepLink
    /** "আপনার জিনিস বিক্রি করুন" — the 2nd-hand sell form. */
    data object SellUsed : ShopDeepLink
    data object Home : ShopDeepLink
}

private sealed interface ShopRoute {
    data object Home : ShopRoute
    data class Market(val kind: ShopKind) : ShopRoute
    data class Detail(val productId: String, val kind: ShopKind) : ShopRoute
    data class Checkout(val productId: String, val kind: ShopKind, val qty: Long) : ShopRoute
    data class Done(val orderId: String, val total: Long) : ShopRoute
    data class Sell(val kind: ShopKind, val editId: String? = null) : ShopRoute
    data object OrderBox : ShopRoute
    data object MyOrders : ShopRoute
    data object SellerOrders : ShopRoute
    data object Settings : ShopRoute
}

private fun kindColor(kind: ShopKind) = if (kind == ShopKind.NEW) ShopOrange else UsedTeal
private fun kindSoft(kind: ShopKind) = if (kind == ShopKind.NEW) ShopOrangeSoft else UsedTealSoft

/**
 * Chatbox Shop: "New Shopping" (admin-only products, Daraz-style) and "2nd Hand Shopping"
 * (anyone can sell their own item). Buy → form (name, number, address, Dhaka 70৳ / outside 120৳,
 * bKash / Nagad / Cash on Delivery) → the order lands in the admin's Order Box.
 */
@Composable
fun ShopScreen(
    currentUserId: String,
    displayName: String,
    defaultPhone: String,
    isAdmin: Boolean,
    isOnline: Boolean,
    appUpdateActive: Boolean,
    onAppUpdateClick: () -> Unit,
    modifier: Modifier = Modifier,
    deepLink: ShopDeepLink? = null,
    onDeepLinkHandled: () -> Unit = {},
    /** Changes on pull-to-refresh → every Shop list re-subscribes (navigation stays where it is). */
    refreshTick: Int = 0
) {
    val context = LocalContext.current
    val repo = remember { ShopRepository(context.applicationContext) }
    val stack = remember { mutableStateListOf<ShopRoute>(ShopRoute.Home) }
    LaunchedEffect(deepLink) {
        val link = deepLink ?: return@LaunchedEffect
        stack.clear()
        stack.add(ShopRoute.Home)
        when (link) {
            is ShopDeepLink.Product -> {
                stack.add(ShopRoute.Market(link.kind))
                stack.add(ShopRoute.Detail(link.productId, link.kind))
            }
            ShopDeepLink.SellUsed -> {
                stack.add(ShopRoute.Market(ShopKind.USED))
                stack.add(ShopRoute.Sell(ShopKind.USED))
            }
            ShopDeepLink.Home -> Unit
        }
        onDeepLinkHandled()
    }
    val route = stack.last()
    fun go(r: ShopRoute) { stack.add(r) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    BackHandler(enabled = stack.size > 1) { back() }

    // Pull-to-refresh: listeners re-open but the last data stays on screen meanwhile (no flicker,
    // forms keep what was typed).
    val tickState = androidx.compose.runtime.rememberUpdatedState(refreshTick)
    val ticks = remember { androidx.compose.runtime.snapshotFlow { tickState.value } }
    val newProducts by remember { ticks.flatMapLatest { repo.observeProducts(ShopKind.NEW) } }.collectAsState(initial = null)
    val usedProducts by remember { ticks.flatMapLatest { repo.observeProducts(ShopKind.USED) } }.collectAsState(initial = null)
    val config by remember { ticks.flatMapLatest { repo.observeConfig() } }.collectAsState(initial = ShopConfig())
    val adminOrders by remember(isAdmin) {
        if (isAdmin) ticks.flatMapLatest { repo.observeOrders() } else kotlinx.coroutines.flow.flowOf(null)
    }.collectAsState(initial = null)
    val myOrders by remember(currentUserId) {
        if (currentUserId.isNotBlank()) ticks.flatMapLatest { repo.observeOrders(buyerUid = currentUserId) } else kotlinx.coroutines.flow.flowOf(null)
    }.collectAsState(initial = null)

    // 2nd hand: orders for this user's own items (buyers pay the seller directly).
    val sellerOrders by remember(currentUserId) {
        if (currentUserId.isNotBlank()) ticks.flatMapLatest { repo.observeOrders(sellerUid = currentUserId) } else kotlinx.coroutines.flow.flowOf(null)
    }.collectAsState(initial = null)
    val mySaleOrders = sellerOrders?.map { list -> list.filter { it.kind == ShopKind.USED } }

    fun productsOf(kind: ShopKind) = (if (kind == ShopKind.NEW) newProducts else usedProducts)?.getOrNull().orEmpty()
    fun find(id: String, kind: ShopKind) = productsOf(kind).firstOrNull { it.id == id }
    val pendingCount = adminOrders?.getOrNull()?.count { it.status == OrderStatus.PENDING } ?: 0

    Box(modifier = modifier.fillMaxSize().background(ShopBg).testTag("shop_screen")) {
        when (route) {
            ShopRoute.Home -> ShopHome(
                config = config,
                isAdmin = isAdmin,
                pendingCount = pendingCount,
                newCount = productsOf(ShopKind.NEW).count { it.isAvailable },
                usedCount = productsOf(ShopKind.USED).count { it.isAvailable },
                myOrderCount = myOrders?.getOrNull()?.size ?: 0,
                showSales = productsOf(ShopKind.USED).any { it.sellerUid == currentUserId && currentUserId.isNotBlank() } ||
                    mySaleOrders?.getOrNull().orEmpty().isNotEmpty(),
                salePendingCount = mySaleOrders?.getOrNull().orEmpty().count { it.status == OrderStatus.PENDING },
                onSales = { go(ShopRoute.SellerOrders) },
                appUpdateActive = appUpdateActive,
                onAppUpdateClick = onAppUpdateClick,
                onOpen = { go(ShopRoute.Market(it)) },
                onOrderBox = { go(ShopRoute.OrderBox) },
                onMyOrders = { go(ShopRoute.MyOrders) },
                onSettings = { go(ShopRoute.Settings) }
            )
            is ShopRoute.Market -> MarketScreen(
                kind = route.kind,
                result = if (route.kind == ShopKind.NEW) newProducts else usedProducts,
                config = config,
                canPost = route.kind == ShopKind.USED || isAdmin,
                onBack = { back() },
                onOpen = { go(ShopRoute.Detail(it.id, it.kind)) },
                onBuy = { go(ShopRoute.Checkout(it.id, it.kind, 1)) },
                onPost = { go(ShopRoute.Sell(route.kind)) }
            )
            is ShopRoute.Detail -> {
                val p = find(route.productId, route.kind)
                val stillLoading = (if (route.kind == ShopKind.NEW) newProducts else usedProducts) == null
                if (p == null && stillLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.CircularProgressIndicator(color = ShopOrange)
                    }
                } else if (p == null) {
                    Missing(onBack = { back() })
                } else ProductDetail(
                    product = p,
                    canManage = isAdmin || (p.kind == ShopKind.USED && p.sellerUid == currentUserId),
                    repo = repo,
                    onBack = { back() },
                    onBuy = { qty -> go(ShopRoute.Checkout(p.id, p.kind, qty)) },
                    onEdit = { go(ShopRoute.Sell(p.kind, p.id)) }
                )
            }
            is ShopRoute.Checkout -> {
                val p = find(route.productId, route.kind)
                if (p == null) Missing(onBack = { back() }) else CheckoutScreen(
                    product = p,
                    initialQty = route.qty,
                    config = config,
                    defaultName = displayName,
                    defaultPhone = defaultPhone,
                    isOnline = isOnline,
                    onBack = { back() },
                    onPlace = { order ->
                        repo.placeOrder(order.copy(buyerUid = currentUserId)).onSuccess { id ->
                            stack.removeAt(stack.lastIndex)
                            go(ShopRoute.Done(id, ShopRules.total(order.unitPrice, order.quantity, order.deliveryArea)))
                        }.map { }
                    }
                )
            }
            is ShopRoute.Done -> OrderDone(route.orderId, route.total, onMyOrders = {
                stack.clear(); stack.add(ShopRoute.Home); go(ShopRoute.MyOrders)
            }, onContinue = { stack.clear(); stack.add(ShopRoute.Home) })
            is ShopRoute.Sell -> SellForm(
                kind = route.kind,
                editing = route.editId?.let { find(it, route.kind) },
                currentUserId = currentUserId,
                displayName = displayName,
                defaultPhone = defaultPhone,
                isAdmin = isAdmin,
                repo = repo,
                onBack = { back() },
                onSaved = { back() }
            )
            ShopRoute.OrderBox -> OrderBoxScreen(adminOrders, repo, onBack = { back() })
            ShopRoute.SellerOrders -> OrderBoxScreen(mySaleOrders, repo, onBack = { back() }, title = "🏷️ আমার বিক্রির অর্ডার")
            ShopRoute.MyOrders -> MyOrdersScreen(myOrders, repo, onBack = { back() })
            ShopRoute.Settings -> ShopSettingsScreen(config, currentUserId, repo, onBack = { back() })
        }
    }
}

// ─────────────────────────────── Home ───────────────────────────────

@Composable
private fun ShopHome(
    config: ShopConfig,
    isAdmin: Boolean,
    pendingCount: Int,
    newCount: Int,
    usedCount: Int,
    myOrderCount: Int,
    showSales: Boolean = false,
    salePendingCount: Int = 0,
    onSales: () -> Unit = {},
    appUpdateActive: Boolean,
    onAppUpdateClick: () -> Unit,
    onOpen: (ShopKind) -> Unit,
    onOrderBox: () -> Unit,
    onMyOrders: () -> Unit,
    onSettings: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("🛍️", fontSize = 26.sp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("Shop", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = ShopInk)
                Text("নতুন ও পুরনো — সব এক জায়গায়", style = MaterialTheme.typography.bodySmall, color = ShopMuted)
            }
            ChatboxUpdateBadge(appUpdateActive = appUpdateActive, onUpdateClick = onAppUpdateClick)
            IconButton(onClick = onMyOrders, modifier = Modifier.testTag("shop_my_orders")) {
                BadgeBox(myOrderCount, ShopMuted) { Icon(Icons.AutoMirrored.Rounded.ReceiptLong, contentDescription = "আমার অর্ডার", tint = ShopInk) }
            }
            if (showSales) {
                IconButton(onClick = onSales, modifier = Modifier.testTag("shop_my_sales")) {
                    BadgeBox(salePendingCount, Color(0xFFE53935)) { Text("🏷️", fontSize = 20.sp) }
                }
            }
            if (isAdmin) {
                IconButton(onClick = onOrderBox, modifier = Modifier.testTag("shop_order_box")) {
                    BadgeBox(pendingCount, Color(0xFFE53935)) { Icon(Icons.Rounded.Inbox, contentDescription = "Order Box", tint = ShopOrange) }
                }
            }
        }
        if (config.bannerText.isNotBlank()) {
            Surface(color = ShopOrange, modifier = Modifier.fillMaxWidth()) {
                Text("📢 ${config.bannerText}", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            MarketCard(
                emoji = "🛒", title = "New Shopping", subtitle = "অরিজিনাল নতুন পণ্য · অ্যাডমিন যাচাই করা",
                count = newCount, colors = listOf(Color(0xFFFF7A2F), ShopOrange), tag = "shop_open_new"
            ) { onOpen(ShopKind.NEW) }
            MarketCard(
                emoji = "♻️", title = "2nd Hand Shopping", subtitle = "পুরনো জিনিস কিনুন — নিজের জিনিসও বিক্রি করুন",
                count = usedCount, colors = listOf(Color(0xFF20C3A6), UsedTeal), tag = "shop_open_used"
            ) { onOpen(ShopKind.USED) }

            Surface(shape = RoundedCornerShape(18.dp), color = Color.White) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("কেনাকাটার নিয়ম", fontWeight = FontWeight.SemiBold, color = ShopInk)
                    InfoLine("🚚", "ডেলিভারি চার্জ: ঢাকার ভিতরে ${ShopRules.taka(DeliveryArea.INSIDE_DHAKA.charge)} · ঢাকার বাইরে ${ShopRules.taka(DeliveryArea.OUTSIDE_DHAKA.charge)}")
                    InfoLine("💳", "পেমেন্ট: bKash · Nagad · Cash on Delivery")
                    InfoLine("📦", "অর্ডার করলে অ্যাডমিন ফোন করে কনফার্ম করে ডেলিভারি দেবেন")
                }
            }
            if (isAdmin) {
                OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth().testTag("shop_settings")) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("শপ সেটিং (bKash / Nagad নম্বর, ব্যানার)")
                }
            }
        }
    }
}

@Composable
private fun MarketCard(emoji: String, title: String, subtitle: String, count: Int, colors: List<Color>, tag: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Row(
            Modifier.background(Brush.linearGradient(colors)).padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.22f)) {
                    Text("$count টি পণ্য · দেখুন →", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                }
            }
            Text(emoji, fontSize = 52.sp)
        }
    }
}

@Composable
private fun InfoLine(icon: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(icon)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = ShopMuted)
    }
}

@Composable
private fun BadgeBox(count: Int, color: Color, content: @Composable () -> Unit) {
    Box {
        content()
        if (count > 0) {
            Surface(shape = CircleShape, color = color, modifier = Modifier.align(Alignment.TopEnd).padding(start = 12.dp)) {
                Text(if (count > 99) "99+" else "$count", color = Color.White, fontSize = 9.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
            }
        }
    }
}

// ─────────────────────────────── Market (Daraz-style) ───────────────────────────────

@Composable
private fun ShopTopBar(title: String, color: Color, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(color).padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("shop_back")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
private fun MarketScreen(
    kind: ShopKind,
    result: Result<List<ShopProduct>>?,
    config: ShopConfig,
    canPost: Boolean,
    onBack: () -> Unit,
    onOpen: (ShopProduct) -> Unit,
    onBuy: (ShopProduct) -> Unit,
    onPost: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    var sort by remember { mutableStateOf("new") }
    val all = result?.getOrNull().orEmpty().filter { it.status == "active" || it.status == "sold" }
    val shown = all
        .filter { category == null || it.category == category }
        .filter { query.isBlank() || it.title.contains(query.trim(), true) || it.description.contains(query.trim(), true) || it.category.contains(query.trim(), true) }
        .let { list ->
            when (sort) {
                "low" -> list.sortedBy { it.price }
                "high" -> list.sortedByDescending { it.price }
                "off" -> list.sortedByDescending { it.discountPercent }
                else -> list
            }
        }
        .sortedBy { if (it.isAvailable) 0 else 1 }
    val flash = all.filter { it.isAvailable && it.discountPercent > 0 }.sortedByDescending { it.discountPercent }.take(10)
    val color = kindColor(kind)

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.background(color)) {
            ShopTopBar(kind.label, color, onBack)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(60) },
                singleLine = true,
                placeholder = { Text("পণ্য খুঁজুন…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, contentDescription = "Clear") } },
                shape = RoundedCornerShape(14.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                    focusedBorderColor = Color.White, unfocusedBorderColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp).testTag("shop_search")
            )
        }
        Box(Modifier.weight(1f)) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 90.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize().testTag("shop_grid")
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    PromoBanner(kind, config.bannerText)
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            CategoryChip("🏷️", "সব", category == null, color) { category = null }
                        }
                        items(ShopCategories.ALL) { c ->
                            CategoryChip(ShopCategories.EMOJI[c] ?: "🛍️", c, category == c, color) { category = if (category == c) null else c }
                        }
                    }
                }
                if (flash.isNotEmpty() && query.isBlank() && category == null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("⚡ Flash Sale", fontWeight = FontWeight.Bold, color = ShopOrange, fontSize = 17.sp)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(flash, key = { "f_" + it.id }) { p -> FlashCard(p) { onOpen(p) } }
                            }
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("new" to "নতুন আগে", "low" to "দাম: কম → বেশি", "high" to "দাম: বেশি → কম", "off" to "বেশি ছাড়").forEach { (k, l) ->
                            FilterChip(
                                selected = sort == k, onClick = { sort = k }, label = { Text(l, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = kindSoft(kind), selectedLabelColor = color)
                            )
                        }
                    }
                }
                when {
                    result == null -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = color) }
                    }
                    result.isFailure -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Text("পণ্য লোড হয়নি: ${friendlyFirestoreMessage(result.exceptionOrNull()!!)}", color = Color(0xFFC62828), modifier = Modifier.padding(16.dp))
                    }
                    shown.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("📭", fontSize = 44.sp)
                            Text(if (all.isEmpty()) "এখনো কোনো পণ্য নেই" else "কিছু পাওয়া যায়নি", color = ShopMuted)
                        }
                    }
                    else -> items(shown, key = { it.id }) { p -> ProductCard(p, onOpen = { onOpen(p) }, onBuy = { onBuy(p) }) }
                }
            }
            if (canPost) {
                ExtendedFloatingActionButton(
                    onClick = onPost,
                    containerColor = color,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text(if (kind == ShopKind.NEW) "পণ্য যোগ করুন" else "বিক্রি করুন") },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("shop_post_button")
                )
            }
        }
    }
}

@Composable
private fun PromoBanner(kind: ShopKind, banner: String) {
    val slides = if (kind == ShopKind.NEW) listOf(
        Triple("🔥", "মেগা ডিল", "প্রতিদিন নতুন অফার"),
        Triple("🚚", "দ্রুত ডেলিভারি", "ঢাকায় ৭০৳ · সারাদেশে ১২০৳"),
        Triple("💯", "অরিজিনাল পণ্য", "অ্যাডমিন যাচাই করা")
    ) else listOf(
        Triple("♻️", "পুরনো জিনিস, নতুন মালিক", "কম দামে ভালো জিনিস"),
        Triple("💰", "আপনার জিনিস বিক্রি করুন", "নিচের \"বিক্রি করুন\" বাটন চাপুন"),
        Triple("🤝", "নিরাপদ লেনদেন", "অ্যাডমিন মাঝখানে থেকে ডেলিভারি দেন")
    )
    var index by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(3_500)
            index = (index + 1) % slides.size
        }
    }
    val (e, t, s) = slides[index]
    Surface(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.background(Brush.horizontalGradient(if (kind == ShopKind.NEW) listOf(Color(0xFFFF8A3D), Color(0xFFF5317F)) else listOf(Color(0xFF1FC8A9), Color(0xFF2B7BE4))))
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(t, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(if (index == 0 && banner.isNotBlank()) banner else s, color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    slides.indices.forEach { i ->
                        Box(Modifier.size(if (i == index) 16.dp else 6.dp, 6.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i == index) 1f else 0.5f)))
                    }
                }
            }
            Text(e, fontSize = 46.sp)
        }
    }
}

@Composable
private fun CategoryChip(emoji: String, label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(74.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(4.dp)
    ) {
        Surface(shape = CircleShape, color = if (selected) color else Color.White, border = BorderStroke(1.dp, if (selected) color else Color(0xFFE5E5EA)), modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) { Text(emoji, fontSize = 22.sp) }
        }
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 10.sp, color = if (selected) color else ShopInk, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 12.sp)
    }
}

@Composable
private fun ProductImage(url: String?, modifier: Modifier) {
    if (url.isNullOrBlank()) {
        Box(modifier.background(Color(0xFFEDEDF0)), contentAlignment = Alignment.Center) { Text("🛍️", fontSize = 36.sp) }
    } else {
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.background(Color(0xFFEDEDF0)))
    }
}

@Composable
private fun PriceLine(p: ShopProduct, big: Boolean = false) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(ShopRules.taka(p.price), color = ShopOrange, fontWeight = FontWeight.Bold, fontSize = if (big) 26.sp else 16.sp)
        if (p.discountPercent > 0) {
            Spacer(Modifier.width(6.dp))
            Text(ShopRules.taka(p.oldPrice), color = ShopMuted, textDecoration = TextDecoration.LineThrough, fontSize = if (big) 14.sp else 11.sp)
            Spacer(Modifier.width(4.dp))
            Text("-${p.discountPercent}%", color = ShopInk, fontSize = if (big) 14.sp else 11.sp)
        }
    }
}

@Composable
private fun ProductCard(p: ShopProduct, onOpen: () -> Unit, onBuy: () -> Unit) {
    Surface(onClick = onOpen, shape = RoundedCornerShape(14.dp), color = Color.White, modifier = Modifier.testTag("shop_product_${p.id}")) {
        Column {
            Box {
                ProductImage(p.images.firstOrNull(), Modifier.fillMaxWidth().aspectRatio(1f))
                if (p.discountPercent > 0) {
                    Surface(color = ShopOrange, shape = RoundedCornerShape(bottomEnd = 10.dp)) {
                        Text("-${p.discountPercent}%", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
                if (p.kind == ShopKind.USED && p.condition.isNotBlank()) {
                    Surface(color = UsedTeal, shape = RoundedCornerShape(topStart = 10.dp), modifier = Modifier.align(Alignment.BottomEnd)) {
                        Text(ShopCategories.conditionLabel(p.condition), color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
                if (!p.isAvailable) {
                    Box(Modifier.matchParentSizeCompat().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                        Text("SOLD OUT", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(p.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = ShopInk, lineHeight = 16.sp)
                PriceLine(p)
                if (p.location.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = ShopMuted, modifier = Modifier.size(12.dp))
                        Text(p.location, fontSize = 10.sp, color = ShopMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Button(
                    onClick = onBuy,
                    enabled = p.isAvailable,
                    colors = ButtonDefaults.buttonColors(containerColor = kindColor(p.kind)),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(34.dp).testTag("shop_buy_${p.id}")
                ) { Text("Buy", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** matchParentSize without needing BoxScope at the call site. */
private fun Modifier.matchParentSizeCompat(): Modifier = this.fillMaxWidth().aspectRatio(1f)

@Composable
private fun FlashCard(p: ShopProduct, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = Color.White, modifier = Modifier.width(120.dp)) {
        Column {
            Box {
                ProductImage(p.images.firstOrNull(), Modifier.fillMaxWidth().aspectRatio(1f))
                Surface(color = ShopOrange, shape = RoundedCornerShape(bottomEnd = 10.dp)) {
                    Text("-${p.discountPercent}%", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                }
            }
            Column(Modifier.padding(6.dp)) {
                Text(ShopRules.taka(p.price), color = ShopOrange, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(ShopRules.taka(p.oldPrice), color = ShopMuted, textDecoration = TextDecoration.LineThrough, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun Missing(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ShopTopBar("পণ্য", ShopOrange, onBack)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("এই পণ্যটি আর নেই", color = ShopMuted) }
    }
}

// ─────────────────────────────── Product detail ───────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProductDetail(
    product: ShopProduct,
    canManage: Boolean,
    repo: ShopRepository,
    onBack: () -> Unit,
    onBuy: (Long) -> Unit,
    onEdit: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var qty by remember(product.id) { mutableLongStateOf(1L) }
    var confirmDelete by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val color = kindColor(product.kind)
    val maxQty = minOf(ShopRules.MAX_QTY, product.stock.coerceAtLeast(1L))

    Column(Modifier.fillMaxSize()) {
        ShopTopBar(product.kind.label, color, onBack) {
            if (canManage) {
                TextButton(onClick = onEdit) { Text("এডিট", color = Color.White) }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            val images = product.images.ifEmpty { listOf("") }
            val pager = rememberPagerState { images.size }
            Box {
                HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().aspectRatio(1f).testTag("shop_detail_pager")) { i ->
                    ProductImage(images[i], Modifier.fillMaxSize())
                }
                if (images.size > 1) {
                    Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.5f), modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                        Text("${pager.currentPage + 1}/${images.size}", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
                    }
                }
            }
            Column(Modifier.fillMaxWidth().background(Color.White).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PriceLine(product, big = true)
                Text(product.title, style = MaterialTheme.typography.titleMedium, color = ShopInk)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tag("${ShopCategories.EMOJI[product.category] ?: "🛍️"} ${product.category}", ShopMuted)
                    if (product.kind == ShopKind.USED && product.condition.isNotBlank()) Tag(ShopCategories.conditionLabel(product.condition), UsedTeal)
                    Tag(if (product.isAvailable) (if (product.kind == ShopKind.NEW) "স্টকে আছে ${product.stock}টি" else "পাওয়া যাচ্ছে") else "বিক্রি শেষ", if (product.isAvailable) Color(0xFF2E7D32) else Color(0xFFC62828))
                }
            }
            if (product.deleteAtMs > 0L) {
                Surface(color = Color(0xFFE8F5E9), modifier = Modifier.fillMaxWidth().testTag("detail_auto_delete")) {
                    Text(
                        "✅ বিক্রি হয়ে গেছে — এই পোস্ট ${fmtTime(product.deleteAtMs)}-এ সব জায়গা থেকে মুছে যাবে।",
                        color = Color(0xFF2E7D32), fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().background(Color.White).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocalShipping, contentDescription = null, tint = color)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("ডেলিভারি", fontWeight = FontWeight.SemiBold, color = ShopInk)
                        Text("ঢাকার ভিতরে ${ShopRules.taka(70)} · ঢাকার বাইরে ${ShopRules.taka(120)}", fontSize = 12.sp, color = ShopMuted)
                    }
                }
                if (product.kind == ShopKind.USED) {
                    // 2nd hand: the buyer pays the seller's own bKash / Nagad (or cash on delivery).
                    val methods = ShopRules.paymentOptions(product, ShopConfig())
                    Text("💳 " + methods.joinToString(" · ") { it.label }, fontSize = 12.sp, color = ShopMuted)
                    if (product.sellerBkash.isNotBlank()) {
                        CopyableNumber(label = "🩷 bKash", number = product.sellerBkash, numberTag = "detail_seller_bkash", copyTag = "detail_copy_bkash", big = false)
                    }
                    if (product.sellerNagad.isNotBlank()) {
                        CopyableNumber(label = "🧡 Nagad", number = product.sellerNagad, numberTag = "detail_seller_nagad", copyTag = "detail_copy_nagad", big = false)
                    }
                    HorizontalDivider()
                    Text("বিক্রেতা: ${product.sellerName.ifBlank { "Chatbox user" }}" + if (product.location.isNotBlank()) " · ${product.location}" else "", fontSize = 13.sp, color = ShopInk)
                    Text(
                        if (methods.size > 1) "অর্ডার করলে বিক্রেতা নিজে যোগাযোগ করে ডেলিভারি দেবেন। bKash / Nagad-এ টাকা যাবে সরাসরি বিক্রেতার নম্বরে।"
                        else "অর্ডার করলে বিক্রেতা নিজে যোগাযোগ করে ডেলিভারি দেবেন। পেমেন্ট: Cash on Delivery।",
                        fontSize = 11.sp, color = ShopMuted
                    )
                    if (canManage && methods.size == 1) {
                        Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFFFFF3E0)) {
                            Text(
                                "⚠️ আপনার bKash / Nagad নম্বর দেওয়া নেই — উপরে \"এডিট\" চেপে যোগ করুন, তাহলে ক্রেতা আপনার নম্বরে টাকা পাঠাতে পারবে।",
                                fontSize = 12.sp, color = Color(0xFFE65100),
                                modifier = Modifier.padding(10.dp).testTag("detail_missing_pay_numbers")
                            )
                        }
                    }
                } else {
                    Text("💳 bKash · Nagad · Cash on Delivery", fontSize = 12.sp, color = ShopMuted)
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().background(Color.White).padding(16.dp)) {
                Text("পণ্যের বিবরণ", fontWeight = FontWeight.SemiBold, color = ShopInk)
                Spacer(Modifier.height(6.dp))
                Text(product.description.ifBlank { "বিবরণ দেওয়া হয়নি।" }, color = ShopInk, style = MaterialTheme.typography.bodyMedium)
            }
            if (canManage) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().background(Color.White).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        scope.launch {
                            repo.setProductStatus(product.id, if (product.status == "active") "sold" else "active")
                                .onFailure { msg = friendlyFirestoreMessage(it) }
                        }
                    }, modifier = Modifier.weight(1f)) { Text(if (product.status == "active") "Sold out করুন" else "আবার চালু করুন") }
                    OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.weight(1f)) { Text("মুছে ফেলুন", color = Color(0xFFC62828)) }
                }
            }
            msg?.let { Text(it, color = Color(0xFFC62828), modifier = Modifier.padding(16.dp)) }
            Spacer(Modifier.height(16.dp))
        }
        Surface(shadowElevation = 8.dp, color = Color.White) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                QtyStepper(qty, maxQty, enabled = product.isAvailable && product.kind == ShopKind.NEW) { qty = it }
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = { onBuy(qty) },
                    enabled = product.isAvailable,
                    colors = ButtonDefaults.buttonColors(containerColor = color),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(50.dp).testTag("shop_detail_buy")
                ) { Text(if (product.isAvailable) "Buy Now · ${ShopRules.taka(ShopRules.subtotal(product.price, qty))}" else "বিক্রি শেষ", fontWeight = FontWeight.Bold) }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("পণ্যটি মুছবেন?") },
            text = { Text(product.title) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch { repo.deleteProduct(product.id).onSuccess { onBack() }.onFailure { msg = friendlyFirestoreMessage(it) } }
                }) { Text("মুছুন", color = Color(0xFFC62828)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("না") } }
        )
    }
}

@Composable
private fun Tag(text: String, color: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = color.copy(alpha = 0.1f)) {
        Text(text, color = color, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
private fun QtyStepper(qty: Long, max: Long, enabled: Boolean, onChange: (Long) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { onChange((qty - 1).coerceAtLeast(1)) }, enabled = enabled && qty > 1, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(38.dp)) { Text("−") }
        Text("$qty", modifier = Modifier.width(34.dp).testTag("shop_qty"), fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        OutlinedButton(onClick = { onChange((qty + 1).coerceAtMost(max)) }, enabled = enabled && qty < max, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(38.dp)) { Text("+") }
    }
}

// ─────────────────────────────── Checkout ───────────────────────────────

@Composable
private fun CheckoutScreen(
    product: ShopProduct,
    initialQty: Long,
    config: ShopConfig,
    defaultName: String,
    defaultPhone: String,
    isOnline: Boolean,
    onBack: () -> Unit,
    onPlace: suspend (ShopOrder) -> Result<Unit>
) {
    val scope = rememberCoroutineScope()
    var qty by remember { mutableLongStateOf(initialQty.coerceIn(1L, ShopRules.MAX_QTY)) }
    var name by remember { mutableStateOf(defaultName) }
    var phone by remember { mutableStateOf(defaultPhone) }
    var address by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var area by remember { mutableStateOf(DeliveryArea.INSIDE_DHAKA) }
    var method by remember { mutableStateOf(PaymentMethod.COD) }
    var trx by remember { mutableStateOf("") }
    var errors by remember { mutableStateOf<List<String>>(emptyList()) }
    var sending by remember { mutableStateOf(false) }
    val color = kindColor(product.kind)
    val subtotal = ShopRules.subtotal(product.price, qty)
    val total = ShopRules.total(product.price, qty, area)
    val maxQty = if (product.kind == ShopKind.NEW) minOf(ShopRules.MAX_QTY, product.stock.coerceAtLeast(1L)) else 1L

    Column(Modifier.fillMaxSize().imePadding()) {
        ShopTopBar("অর্ডার ফর্ম", color, onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Section {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProductImage(product.images.firstOrNull(), Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(product.title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = ShopInk)
                        Text(ShopRules.taka(product.price), color = ShopOrange, fontWeight = FontWeight.Bold)
                    }
                    QtyStepper(qty, maxQty, enabled = maxQty > 1) { qty = it }
                }
            }
            Section(title = "আপনার তথ্য") {
                OutlinedTextField(name, { name = it.take(80) }, label = { Text("নাম *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("checkout_name"))
                OutlinedTextField(
                    phone, { phone = it.take(15) }, label = { Text("মোবাইল নম্বর *") }, singleLine = true,
                    placeholder = { Text("01XXXXXXXXX") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth().testTag("checkout_phone")
                )
                OutlinedTextField(address, { address = it.take(300) }, label = { Text("পূর্ণ ঠিকানা *") }, minLines = 2, placeholder = { Text("বাসা, রোড, এলাকা, থানা, জেলা") }, modifier = Modifier.fillMaxWidth().testTag("checkout_address"))
            }
            Section(title = "ডেলিভারি এলাকা") {
                DeliveryArea.entries.forEach { a ->
                    ChoiceRow(selected = area == a, title = a.label, trailing = ShopRules.taka(a.charge), tag = "checkout_area_${a.key}") { area = a }
                }
            }
            Section(title = "পেমেন্ট মেথড") {
                val payOptions = remember(product, config) { ShopRules.paymentOptions(product, config) }
                LaunchedEffect(payOptions) { if (method !in payOptions) method = PaymentMethod.COD }
                if (product.kind == ShopKind.USED) {
                    Text(
                        if (payOptions.size > 1) "bKash / Nagad-এ টাকা যাবে সরাসরি বিক্রেতা ${product.sellerName.ifBlank { "" }}-এর নম্বরে।"
                        else "বিক্রেতা bKash / Nagad নম্বর দেননি — Cash on Delivery-তে কিনুন।",
                        fontSize = 12.sp, color = UsedTeal
                    )
                }
                payOptions.forEach { m ->
                    ChoiceRow(
                        selected = method == m,
                        title = when (m) { PaymentMethod.BKASH -> "🩷 bKash"; PaymentMethod.NAGAD -> "🧡 Nagad"; PaymentMethod.COD -> "💵 Cash on Delivery" },
                        trailing = if (m == PaymentMethod.COD) "পণ্য হাতে পেয়ে টাকা" else "আগে পেমেন্ট",
                        tag = "checkout_pay_${m.key}"
                    ) { method = m }
                }
                if (method.needsTrxId) {
                    val number = ShopRules.payNumber(product, config, method)
                    Surface(shape = RoundedCornerShape(12.dp), color = if (method == PaymentMethod.BKASH) Color(0xFFFCE4EC) else Color(0xFFFFF3E0)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (number.isNotBlank()) {
                                Text(
                                    (if (product.kind == ShopKind.USED) "বিক্রেতার " else "") + "${method.label} নম্বরে মোট ${ShopRules.taka(total)} Send Money করুন:",
                                    fontSize = 13.sp, color = ShopInk
                                )
                                CopyableNumber(label = method.label, number = number, numberTag = "checkout_pay_number", copyTag = "checkout_copy_number")
                                Text("তারপর পাওয়া Transaction ID নিচে লিখুন।", fontSize = 12.sp, color = ShopMuted)
                            } else {
                                Text(
                                    (if (product.kind == ShopKind.USED) "বিক্রেতা" else "অ্যাডমিন") + " এখনো ${method.label} নম্বর দেননি — Cash on Delivery বেছে নিন।",
                                    fontSize = 13.sp, color = Color(0xFFC62828)
                                )
                            }
                        }
                    }
                    OutlinedTextField(trx, { trx = it.take(40) }, label = { Text("Transaction ID *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("checkout_trx"))
                }
                OutlinedTextField(note, { note = it.take(300) }, label = { Text("নোট (ঐচ্ছিক)") }, modifier = Modifier.fillMaxWidth())
            }
            Section(title = "অর্ডার সারাংশ") {
                SumRow("পণ্যের দাম (${qty}টি)", ShopRules.taka(subtotal))
                SumRow("ডেলিভারি চার্জ (${area.label})", ShopRules.taka(area.charge))
                HorizontalDivider()
                SumRow("মোট", ShopRules.taka(total), bold = true)
            }
            errors.forEach { Text("• $it", color = Color(0xFFC62828), fontSize = 13.sp) }
            Spacer(Modifier.height(8.dp))
        }
        Surface(shadowElevation = 8.dp, color = Color.White) {
            Button(
                onClick = {
                    val errs = ShopRules.validateOrder(name, phone, address, method, trx).toMutableList()
                    if (method.needsTrxId && ShopRules.payNumber(product, config, method).isBlank()) {
                        errs += "${method.label} এখন চালু নেই — Cash on Delivery বেছে নিন"
                    }
                    if (!isOnline) errs += "ইন্টারনেট নেই"
                    errors = errs
                    if (errs.isNotEmpty()) return@Button
                    sending = true
                    scope.launch {
                        onPlace(
                            ShopOrder(
                                productId = product.id, productTitle = product.title, productImage = product.images.firstOrNull().orEmpty(),
                                kind = product.kind, unitPrice = product.price, quantity = qty, deliveryArea = area,
                                deliveryCharge = area.charge, total = total, customerName = name.trim(),
                                customerPhone = ShopRules.normalizePhone(phone) ?: phone, address = address.trim(), note = note.trim(),
                                paymentMethod = method, trxId = if (method.needsTrxId) trx.trim() else "",
                                sellerUid = product.sellerUid, sellerName = product.sellerName, sellerPhone = product.sellerPhone
                            )
                        ).onFailure { errors = listOf("অর্ডার যায়নি: ${friendlyFirestoreMessage(it)}") }
                        sending = false
                    }
                },
                enabled = !sending,
                colors = ButtonDefaults.buttonColors(containerColor = color),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(12.dp).height(52.dp).testTag("checkout_submit")
            ) {
                if (sending) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                else Text("Submit · ${ShopRules.taka(total)}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}

/** Copies a bKash / Nagad number to the clipboard and confirms with a toast. */
internal fun copyPayNumber(context: Context, label: String, number: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText(label, number))
    Toast.makeText(context, "$label নম্বর কপি হয়েছে: $number", Toast.LENGTH_SHORT).show()
}

/**
 * A payment number the buyer can copy — tap the copy button (or long-press the
 * number to select it) and paste it straight into the bKash / Nagad app.
 */
@Composable
private fun CopyableNumber(label: String, number: String, numberTag: String, copyTag: String, big: Boolean = true) {
    val context = LocalContext.current
    val cleanLabel = label.replace("🩷", "").replace("🧡", "").trim()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { copyPayNumber(context, cleanLabel, number) }
            .padding(vertical = 2.dp)
    ) {
        Column(Modifier.weight(1f)) {
            if (!big) Text(label, fontSize = 11.sp, color = ShopMuted)
            SelectionContainer {
                Text(
                    number,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (big) 20.sp else 16.sp,
                    color = ShopInk,
                    modifier = Modifier.testTag(numberTag)
                )
            }
        }
        OutlinedButton(
            onClick = { copyPayNumber(context, cleanLabel, number) },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            modifier = Modifier.height(34.dp).testTag(copyTag)
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = "নম্বর কপি করুন", modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("কপি", fontSize = 13.sp)
        }
    }
}

@Composable
private fun Section(title: String? = null, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            title?.let { Text(it, fontWeight = FontWeight.SemiBold, color = ShopInk) }
            content()
        }
    }
}

@Composable
private fun ChoiceRow(selected: Boolean, title: String, trailing: String, tag: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (selected) ShopOrange else Color(0xFFE5E5EA)),
        color = if (selected) ShopOrangeSoft else Color.White,
        modifier = Modifier.fillMaxWidth().testTag(tag)
    ) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = onClick)
            Text(title, modifier = Modifier.weight(1f), color = ShopInk)
            Text(trailing, color = ShopMuted, fontSize = 12.sp, modifier = Modifier.padding(end = 8.dp))
        }
    }
}

@Composable
private fun SumRow(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), color = if (bold) ShopInk else ShopMuted, fontWeight = if (bold) FontWeight.Bold else null)
        Text(value, color = if (bold) ShopOrange else ShopInk, fontWeight = if (bold) FontWeight.Bold else null, fontSize = if (bold) 18.sp else 14.sp)
    }
}

@Composable
private fun OrderDone(orderId: String, total: Long, onMyOrders: () -> Unit, onContinue: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp).testTag("shop_order_done"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("✅", fontSize = 64.sp)
        Text("অর্ডার সফল হয়েছে!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = ShopInk)
        Spacer(Modifier.height(6.dp))
        Text("অর্ডার নম্বর #${orderId.take(8).uppercase()} · মোট ${ShopRules.taka(total)}", color = ShopMuted)
        Text("অ্যাডমিন শিগগিরই ফোন করে কনফার্ম করবেন।", color = ShopMuted)
        Spacer(Modifier.height(20.dp))
        Button(onClick = onMyOrders, colors = ButtonDefaults.buttonColors(containerColor = ShopOrange)) { Text("আমার অর্ডার দেখুন") }
        TextButton(onClick = onContinue) { Text("আরও কেনাকাটা করুন") }
    }
}

// ─────────────────────────────── Sell / post form ───────────────────────────────

@Composable
private fun SellForm(
    kind: ShopKind,
    editing: ShopProduct?,
    currentUserId: String,
    displayName: String,
    defaultPhone: String,
    isAdmin: Boolean,
    repo: ShopRepository,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(editing?.title.orEmpty()) }
    var price by remember { mutableStateOf(editing?.price?.takeIf { it > 0 }?.toString().orEmpty()) }
    var oldPrice by remember { mutableStateOf(editing?.oldPrice?.takeIf { it > 0 }?.toString().orEmpty()) }
    var stock by remember { mutableStateOf((editing?.stock ?: 10L).toString()) }
    var category by remember { mutableStateOf(editing?.category ?: ShopCategories.ALL.first()) }
    var condition by remember { mutableStateOf(editing?.condition?.ifBlank { null } ?: "good") }
    var location by remember { mutableStateOf(editing?.location.orEmpty()) }
    var phone by remember { mutableStateOf(editing?.sellerPhone?.ifBlank { null } ?: defaultPhone) }
    var bkash by remember { mutableStateOf(editing?.sellerBkash.orEmpty()) }
    var nagad by remember { mutableStateOf(editing?.sellerNagad.orEmpty()) }
    var description by remember { mutableStateOf(editing?.description.orEmpty()) }
    val existingImages = remember { mutableStateListOf<String>().apply { addAll(editing?.images.orEmpty()) } }
    val newImages = remember { mutableStateListOf<Uri>() }
    var saving by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val color = kindColor(kind)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        val room = ShopRules.MAX_IMAGES - existingImages.size - newImages.size
        newImages.addAll(uris.take(room.coerceAtLeast(0)))
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ShopTopBar(if (editing != null) "পণ্য এডিট" else if (kind == ShopKind.NEW) "নতুন পণ্য যোগ করুন" else "আপনার জিনিস বিক্রি করুন", color, onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Section(title = "ছবি (সর্বোচ্চ ${ShopRules.MAX_IMAGES}টি)") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    existingImages.forEach { url -> Thumb(model = url) { existingImages.remove(url) } }
                    newImages.forEach { uri -> Thumb(model = uri) { newImages.remove(uri) } }
                    if (existingImages.size + newImages.size < ShopRules.MAX_IMAGES) {
                        Surface(onClick = { picker.launch("image/*") }, shape = RoundedCornerShape(12.dp), color = kindSoft(kind), modifier = Modifier.size(84.dp).testTag("sell_add_photo")) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = color)
                                Text("ছবি", color = color, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            Section(title = "পণ্যের তথ্য") {
                OutlinedTextField(title, { title = it.take(120) }, label = { Text("পণ্যের নাম *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("sell_title"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(price, { price = it.filter(Char::isDigit).take(9) }, label = { Text("দাম (৳) *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f).testTag("sell_price"))
                    if (kind == ShopKind.NEW) {
                        OutlinedTextField(oldPrice, { oldPrice = it.filter(Char::isDigit).take(9) }, label = { Text("আগের দাম") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    }
                }
                if (kind == ShopKind.NEW) {
                    OutlinedTextField(stock, { stock = it.filter(Char::isDigit).take(6) }, label = { Text("স্টক (কয়টি আছে)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                } else {
                    Text("অবস্থা", fontSize = 12.sp, color = ShopMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ShopCategories.CONDITIONS.forEach { (k, l) ->
                            FilterChip(selected = condition == k, onClick = { condition = k }, label = { Text(l) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = kindSoft(kind), selectedLabelColor = color))
                        }
                    }
                }
                Text("ক্যাটাগরি", fontSize = 12.sp, color = ShopMuted)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShopCategories.ALL.forEach { c ->
                        FilterChip(selected = category == c, onClick = { category = c }, label = { Text("${ShopCategories.EMOJI[c]} $c", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = kindSoft(kind), selectedLabelColor = color))
                    }
                }
                OutlinedTextField(description, { description = it.take(3000) }, label = { Text("পণ্যের বিবরণ") }, placeholder = { Text("যেমন: কতদিন ব্যবহার, কোনো সমস্যা আছে কি না, সাথে কী কী পাবেন (বক্স, চার্জার)…") }, minLines = 4, modifier = Modifier.fillMaxWidth().testTag("sell_description"))
            }
            Section(title = if (kind == ShopKind.USED) "আপনার যোগাযোগ" else "অন্যান্য") {
                OutlinedTextField(location, { location = it.take(80) }, label = { Text("এলাকা / জেলা") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (kind == ShopKind.USED) {
                    OutlinedTextField(phone, { phone = it.take(15) }, label = { Text("আপনার মোবাইল নম্বর *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth().testTag("sell_phone"))
                }
            }
            if (kind == ShopKind.USED) {
                Section(title = "টাকা নেওয়ার নম্বর (আপনার)") {
                    Text("ক্রেতা bKash / Nagad-এ টাকা পাঠালে সরাসরি আপনার নম্বরে যাবে। অন্তত একটা দিন।", fontSize = 12.sp, color = ShopMuted)
                    OutlinedTextField(bkash, { bkash = it.take(15) }, label = { Text("🩷 আপনার bKash নম্বর") }, placeholder = { Text("01XXXXXXXXX") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth().testTag("sell_bkash"))
                    OutlinedTextField(nagad, { nagad = it.take(15) }, label = { Text("🧡 আপনার Nagad নম্বর") }, placeholder = { Text("01XXXXXXXXX") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth().testTag("sell_nagad"))
                    Text("অর্ডার এলে Shop-এর \"🏷️ আমার বিক্রি\" বাটনে দেখবেন — ক্রেতার নাম, নম্বর, ঠিকানা আর TrxID সহ।", fontSize = 11.sp, color = ShopMuted)
                }
            }
            error?.let { Text(it, color = Color(0xFFC62828)) }
        }
        Surface(shadowElevation = 8.dp, color = Color.White) {
            Button(
                onClick = {
                    val p = price.toLongOrNull() ?: 0L
                    val sellerPhone = if (kind == ShopKind.USED) ShopRules.normalizePhone(phone) else ShopRules.normalizePhone(phone).orEmpty()
                    error = when {
                        title.trim().length < 3 -> "পণ্যের নাম লিখুন"
                        p <= 0L -> "দাম লিখুন"
                        existingImages.isEmpty() && newImages.isEmpty() -> "অন্তত একটা ছবি দিন"
                        kind == ShopKind.USED && sellerPhone == null -> "সঠিক মোবাইল নম্বর দিন"
                        kind == ShopKind.USED -> ShopRules.validateSellerPayNumbers(bkash, nagad)
                        else -> null
                    }
                    if (error != null) return@Button
                    saving = true
                    scope.launch {
                        val urls = existingImages.toMutableList()
                        for ((i, uri) in newImages.withIndex()) {
                            progress = "ছবি আপলোড হচ্ছে ${i + 1}/${newImages.size}…"
                            val r = repo.uploadPhoto(uri)
                            val url = r.getOrNull()
                            if (url == null) {
                                error = "ছবি আপলোড হয়নি: ${r.exceptionOrNull()?.message ?: ""}"
                                saving = false
                                progress = ""
                                return@launch
                            }
                            urls += url
                        }
                        progress = "সেভ হচ্ছে…"
                        val product = ShopProduct(
                            id = editing?.id.orEmpty(),
                            kind = kind,
                            title = title.trim(),
                            price = p,
                            oldPrice = if (kind == ShopKind.NEW) (oldPrice.toLongOrNull() ?: 0L).takeIf { it > p } ?: 0L else 0L,
                            category = category,
                            description = description.trim(),
                            images = urls,
                            stock = if (kind == ShopKind.NEW) (stock.toLongOrNull() ?: 1L) else 1L,
                            condition = if (kind == ShopKind.USED) condition else "",
                            location = location.trim(),
                            sellerUid = editing?.sellerUid ?: currentUserId,
                            sellerName = editing?.sellerName ?: displayName.ifBlank { if (isAdmin) "Chatbox Shop" else "Chatbox user" },
                            sellerPhone = sellerPhone.orEmpty(),
                            sellerBkash = if (kind == ShopKind.USED) bkash.trim().takeIf { it.isNotEmpty() }?.let { ShopRules.normalizePhone(it) }.orEmpty() else "",
                            sellerNagad = if (kind == ShopKind.USED) nagad.trim().takeIf { it.isNotEmpty() }?.let { ShopRules.normalizePhone(it) }.orEmpty() else "",
                            status = editing?.status ?: "active"
                        )
                        repo.saveProduct(product)
                            .onSuccess { onSaved() }
                            .onFailure { error = "সেভ হয়নি: ${friendlyFirestoreMessage(it)}" }
                        saving = false
                        progress = ""
                    }
                },
                enabled = !saving,
                colors = ButtonDefaults.buttonColors(containerColor = color),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(12.dp).height(52.dp).testTag("sell_submit")
            ) {
                Text(if (saving) progress.ifBlank { "অপেক্ষা করুন…" } else if (editing != null) "সেভ করুন" else "পোস্ট করুন", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Thumb(model: Any, onRemove: () -> Unit) {
    Box(Modifier.size(84.dp)) {
        AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)))
        Surface(onClick = onRemove, shape = CircleShape, color = Color.Black.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.padding(3.dp))
        }
    }
}

// ─────────────────────────────── Admin Order Box ───────────────────────────────

private fun fmtTime(ms: Long) = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(ms))

@Composable
private fun OrderBoxScreen(result: Result<List<ShopOrder>>?, repo: ShopRepository, onBack: () -> Unit, title: String = "📥 Order Box") {
    var filter by remember { mutableStateOf<OrderStatus?>(OrderStatus.PENDING) }
    val all = result?.getOrNull().orEmpty()
    val shown = all.filter { filter == null || it.status == filter }
    Column(Modifier.fillMaxSize().testTag("shop_order_box_screen")) {
        ShopTopBar(title, ShopOrange, onBack)
        val todayStart = remember { java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0) }.timeInMillis }
        Row(Modifier.fillMaxWidth().background(Color.White).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("নতুন", all.count { it.status == OrderStatus.PENDING }.toString(), Color(0xFFE53935), Modifier.weight(1f))
            MiniStat("আজ", all.count { it.createdAtMs >= todayStart }.toString(), ShopOrange, Modifier.weight(1f))
            MiniStat("বিক্রি", ShopRules.taka(all.filter { it.status == OrderStatus.DELIVERED }.sumOf { it.total }), Color(0xFF2E7D32), Modifier.weight(1.4f))
        }
        Row(Modifier.fillMaxWidth().background(Color.White).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOf<OrderStatus?>(null) + OrderStatus.entries).forEach { s ->
                val n = if (s == null) all.size else all.count { it.status == s }
                FilterChip(selected = filter == s, onClick = { filter = s }, label = { Text("${s?.label ?: "সব"} ($n)", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ShopOrangeSoft, selectedLabelColor = ShopOrange))
            }
        }
        when {
            result == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ShopOrange) }
            result.isFailure -> Text("অর্ডার দেখা যাচ্ছে না: ${friendlyFirestoreMessage(result.exceptionOrNull()!!)}\nAdmin ট্যাবে গিয়ে Verify চাপুন।", color = Color(0xFFC62828), modifier = Modifier.padding(16.dp))
            shown.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("কোনো অর্ডার নেই", color = ShopMuted) }
            else -> LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(shown, key = { it.id }) { o -> AdminOrderCard(o, repo) }
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, color: Color, modifier: Modifier) {
    Surface(shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.08f), modifier = modifier) {
        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
            Text(label, color = ShopMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun StatusPill(s: OrderStatus) {
    val c = when (s) {
        OrderStatus.PENDING -> Color(0xFFE53935)
        OrderStatus.CONFIRMED -> Color(0xFF1E88E5)
        OrderStatus.SHIPPED -> Color(0xFF8E24AA)
        OrderStatus.DELIVERED -> Color(0xFF2E7D32)
        OrderStatus.CANCELLED -> Color(0xFF757575)
    }
    Surface(shape = CircleShape, color = c.copy(alpha = 0.12f)) {
        Text(s.label, color = c, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

@Composable
private fun AdminOrderCard(o: ShopOrder, repo: ShopRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var err by remember { mutableStateOf<String?>(null) }
    fun set(s: OrderStatus) { scope.launch { repo.setOrderStatus(o, s).onFailure { err = friendlyFirestoreMessage(it) } } }
    fun dial(n: String) { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$n")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, border = BorderStroke(1.dp, if (o.status == OrderStatus.PENDING) ShopOrange.copy(alpha = 0.5f) else Color(0xFFE5E5EA)), modifier = Modifier.testTag("order_${o.id}")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("#${o.id.take(8).uppercase()}", fontWeight = FontWeight.Bold, color = ShopInk)
                Spacer(Modifier.width(6.dp))
                Tag(if (o.kind == ShopKind.NEW) "New" else "2nd Hand", kindColor(o.kind))
                Spacer(Modifier.weight(1f))
                StatusPill(o.status)
            }
            Text(fmtTime(o.createdAtMs), fontSize = 11.sp, color = ShopMuted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProductImage(o.productImage, Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(o.productTitle, maxLines = 2, overflow = TextOverflow.Ellipsis, color = ShopInk, fontSize = 13.sp)
                    Text("${ShopRules.taka(o.unitPrice)} × ${o.quantity} + ডেলিভারি ${ShopRules.taka(o.deliveryCharge)}", fontSize = 11.sp, color = ShopMuted)
                }
                Text(ShopRules.taka(o.total), color = ShopOrange, fontWeight = FontWeight.Bold)
            }
            HorizontalDivider()
            Text("👤 ${o.customerName}", color = ShopInk, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { dial(o.customerPhone) }) {
                Icon(Icons.Rounded.Call, contentDescription = null, tint = Color(0xFF2E7D32), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(o.customerPhone, color = Color(0xFF2E7D32), fontWeight = FontWeight.SemiBold)
            }
            Text("📍 ${o.address} (${o.deliveryArea.label})", fontSize = 13.sp, color = ShopInk)
            Text(
                "💳 ${o.paymentMethod.label}" + if (o.trxId.isNotBlank()) " · TrxID: ${o.trxId}" else "",
                fontSize = 13.sp, color = if (o.paymentMethod.needsTrxId) Color(0xFFAD1457) else ShopInk, fontWeight = FontWeight.Medium
            )
            if (o.note.isNotBlank()) Text("📝 ${o.note}", fontSize = 12.sp, color = ShopMuted)
            if (o.kind == ShopKind.USED && (o.sellerName.isNotBlank() || o.sellerPhone.isNotBlank())) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(enabled = o.sellerPhone.isNotBlank()) { dial(o.sellerPhone) }) {
                    Text("🏷️ বিক্রেতা: ${o.sellerName} ${o.sellerPhone}", fontSize = 12.sp, color = UsedTeal)
                }
            }
            err?.let { Text(it, color = Color(0xFFC62828), fontSize = 12.sp) }
            if (o.status == OrderStatus.SHIPPED) {
                Text("ডেলিভারি সম্পন্ন করলে পোস্টটি ১ ঘণ্টা পর সব জায়গা থেকে মুছে যাবে।", fontSize = 11.sp, color = ShopMuted)
            } else if (o.status == OrderStatus.DELIVERED) {
                Text("✅ ডেলিভারি হয়েছে — পোস্টটি ডেলিভারির ১ ঘণ্টা পর নিজে থেকে মুছে যাবে।", fontSize = 11.sp, color = Color(0xFF2E7D32))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                when (o.status) {
                    OrderStatus.PENDING -> {
                        Button(onClick = { set(OrderStatus.CONFIRMED) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E88E5)), modifier = Modifier.weight(1f).testTag("order_confirm_${o.id}")) { Text("কনফার্ম") }
                        OutlinedButton(onClick = { set(OrderStatus.CANCELLED) }, modifier = Modifier.weight(1f)) { Text("বাতিল") }
                    }
                    OrderStatus.CONFIRMED -> {
                        Button(onClick = { set(OrderStatus.SHIPPED) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8E24AA)), modifier = Modifier.weight(1f)) { Text("ডেলিভারিতে পাঠান") }
                        OutlinedButton(onClick = { set(OrderStatus.CANCELLED) }, modifier = Modifier.weight(1f)) { Text("বাতিল") }
                    }
                    OrderStatus.SHIPPED -> Button(onClick = { set(OrderStatus.DELIVERED) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)), modifier = Modifier.weight(1f)) { Text("ডেলিভারি সম্পন্ন ✓") }
                    else -> TextButton(onClick = { set(OrderStatus.PENDING) }) { Text("আবার নতুন হিসেবে খুলুন", fontSize = 12.sp) }
                }
            }
        }
    }
}

// ─────────────────────────────── Customer: my orders ───────────────────────────────

@Composable
private fun MyOrdersScreen(result: Result<List<ShopOrder>>?, repo: ShopRepository, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        ShopTopBar("আমার অর্ডার", ShopOrange, onBack)
        val list = result?.getOrNull()
        when {
            result == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ShopOrange) }
            list == null -> Text("অর্ডার লোড হয়নি", color = Color(0xFFC62828), modifier = Modifier.padding(16.dp))
            list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("এখনো কোনো অর্ডার নেই", color = ShopMuted) }
            else -> LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.id }) { o ->
                    Surface(shape = RoundedCornerShape(16.dp), color = Color.White) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("#${o.id.take(8).uppercase()}", fontWeight = FontWeight.Bold, color = ShopInk, modifier = Modifier.weight(1f))
                                StatusPill(o.status)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ProductImage(o.productImage, Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(o.productTitle, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = ShopInk)
                                    Text("${o.quantity}টি · ${o.paymentMethod.label} · ${fmtTime(o.createdAtMs)}", fontSize = 11.sp, color = ShopMuted)
                                }
                                Text(ShopRules.taka(o.total), color = ShopOrange, fontWeight = FontWeight.Bold)
                            }
                            OrderTimeline(o.status)
                            if (o.status == OrderStatus.PENDING) {
                                TextButton(onClick = { scope.launch { repo.setOrderStatus(o.id, OrderStatus.CANCELLED) } }) { Text("অর্ডার বাতিল করুন", color = Color(0xFFC62828)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderTimeline(s: OrderStatus) {
    if (s == OrderStatus.CANCELLED) {
        Text("❌ অর্ডারটি বাতিল হয়েছে", color = ShopMuted, fontSize = 12.sp)
        return
    }
    val steps = listOf(OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.SHIPPED, OrderStatus.DELIVERED)
    val at = steps.indexOf(s)
    Row(verticalAlignment = Alignment.CenterVertically) {
        steps.forEachIndexed { i, step ->
            val done = i <= at
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(if (done) Color(0xFF2E7D32) else Color(0xFFD1D1D6)))
                Text(listOf("অর্ডার", "কনফার্ম", "পথে", "পৌঁছেছে")[i], fontSize = 10.sp, color = if (done) ShopInk else ShopMuted)
            }
            if (i < steps.lastIndex) Box(Modifier.weight(0.6f).height(2.dp).background(if (i < at) Color(0xFF2E7D32) else Color(0xFFD1D1D6)))
        }
    }
}

// ─────────────────────────────── Admin settings ───────────────────────────────

@Composable
private fun ShopSettingsScreen(config: ShopConfig, uid: String, repo: ShopRepository, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var bkash by remember(config) { mutableStateOf(config.bkashNumber) }
    var nagad by remember(config) { mutableStateOf(config.nagadNumber) }
    var banner by remember(config) { mutableStateOf(config.bannerText) }
    var msg by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    Column(Modifier.fillMaxSize().imePadding()) {
        ShopTopBar("শপ সেটিং", ShopOrange, onBack)
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Section(title = "পেমেন্ট নম্বর (কাস্টমার এই নম্বরে টাকা পাঠাবে)") {
                OutlinedTextField(bkash, { bkash = it.take(15) }, label = { Text("bKash নম্বর") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth().testTag("shop_bkash"))
                OutlinedTextField(nagad, { nagad = it.take(15) }, label = { Text("Nagad নম্বর") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth().testTag("shop_nagad"))
            }
            Section(title = "ব্যানার") {
                OutlinedTextField(banner, { banner = it.take(160) }, label = { Text("যেমন: ঈদ অফার — সব পণ্যে ১০% ছাড়!") }, modifier = Modifier.fillMaxWidth())
            }
            msg?.let { (t, e) -> Text(t, color = if (e) Color(0xFFC62828) else Color(0xFF2E7D32)) }
            Button(onClick = {
                scope.launch {
                    repo.saveConfig(uid, ShopConfig(bkash, nagad, banner))
                        .onSuccess { msg = "সেভ হয়েছে ✓" to false }
                        .onFailure { msg = "সেভ হয়নি: ${friendlyFirestoreMessage(it)}" to true }
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = ShopOrange), modifier = Modifier.fillMaxWidth().testTag("shop_settings_save")) { Text("সেভ করুন") }
        }
    }
}
