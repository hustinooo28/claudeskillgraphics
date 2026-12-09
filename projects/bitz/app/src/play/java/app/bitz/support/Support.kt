package app.bitz.support

import android.app.Activity
import android.content.Context
import app.bitz.data.Repo
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * "Support Bitz": one optional one-time purchase through Google Play Billing.
 *
 * - Nothing in Bitz is locked: it's a thank-you, not a feature unlock.
 * - Play handles the payment (cards, GCash and other methods Play offers in the user's country).
 *   Bitz never sees payment details; it only learns "purchased" or "not purchased".
 * - The product is created in Play Console as a one-time product with the id [PRODUCT_ID];
 *   its price (e.g. ₱49) is set there, not in code.
 * - Purchases are acknowledged right away (Play refunds unacknowledged ones after 3 days).
 */
object Support {
    const val PRODUCT_ID = "support_bitz"

    private val _state = MutableStateFlow<SupportState>(SupportState.Loading)
    val state: StateFlow<SupportState> = _state

    private var client: BillingClient? = null
    private var details: ProductDetails? = null

    private val listener = PurchasesUpdatedListener { result, purchases ->
        when (result.responseCode) {
            BillingResponseCode.OK -> purchases.orEmpty().filter { PRODUCT_ID in it.products }.forEach(::handle)
            BillingResponseCode.USER_CANCELED -> showProduct()
            BillingResponseCode.ITEM_ALREADY_OWNED -> refresh()
            else -> _state.value = SupportState.Failed("The purchase didn't go through. Nothing was charged. Try again later.")
        }
    }

    /** Connects to the Play Store app and restores an earlier purchase (new phone, reinstall). */
    fun connect(ctx: Context) {
        val existing = client
        if (existing != null && existing.isReady) { refresh(); return }
        val c = BillingClient.newBuilder(ctx.applicationContext)
            .setListener(listener)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
        client = c
        _state.value = SupportState.Loading
        c.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingResponseCode.OK) refresh() else _state.value = SupportState.Unavailable
            }
            override fun onBillingServiceDisconnected() { client = null }
        })
    }

    fun buy(activity: Activity) {
        val c = client ?: return
        val d = details ?: return
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()))
            .build()
        val r = c.launchBillingFlow(activity, params)
        if (r.responseCode != BillingResponseCode.OK && r.responseCode != BillingResponseCode.USER_CANCELED)
            _state.value = SupportState.Failed("Google Play couldn't open the purchase. Try again later.")
    }

    private fun refresh() {
        val c = client ?: return
        c.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build()) { result, list ->
            if (result.responseCode != BillingResponseCode.OK) { loadProduct(); return@queryPurchasesAsync }
            val mine = list.filter { PRODUCT_ID in it.products }
            val bought = mine.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
            when {
                bought.isNotEmpty() -> bought.forEach(::handle)
                mine.any { it.purchaseState == Purchase.PurchaseState.PENDING } -> _state.value = SupportState.Pending
                else -> {
                    // Refunded or never bought: only the thank-you goes away; nothing else changes.
                    Repo.settings { it.copy(supporter = false) }
                    loadProduct()
                }
            }
        }
    }

    private fun loadProduct() {
        val c = client ?: return
        val product = QueryProductDetailsParams.Product.newBuilder().setProductId(PRODUCT_ID).setProductType(ProductType.INAPP).build()
        c.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()) { result, res ->
            details = if (result.responseCode == BillingResponseCode.OK) res.productDetailsList.firstOrNull() else null
            showProduct()
        }
    }

    private fun showProduct() {
        val price = details?.oneTimePurchaseOfferDetails?.formattedPrice
        _state.value = if (price != null) SupportState.Ready(price) else SupportState.Unavailable
    }

    private fun handle(p: Purchase) {
        when (p.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> {
                if (p.isAcknowledged) thanks()
                else client?.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { r ->
                    if (r.responseCode == BillingResponseCode.OK) thanks()
                    else _state.value = SupportState.Failed("Payment received. Bitz will confirm it next time you open Settings.")
                }
            }
            Purchase.PurchaseState.PENDING -> _state.value = SupportState.Pending
            else -> showProduct()
        }
    }

    private fun thanks() {
        Repo.settings { it.copy(supporter = true) }
        _state.value = SupportState.Thanks
    }
}
