package tw.speakbible.app.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 贊助（Google Play 內購，可重複購買的一次性商品）。
 * App 本身免費、沒有廣告；贊助不解鎖任何功能，買完立刻「消耗」，所以可以再贊助一次。
 * 商品要先在 Play Console 建立：donate_50、donate_100。
 * 不是從 Google Play 安裝的版本（例如直接裝 APK）查不到商品，畫面上會說明。
 */
class Donations(private val context: Context) : PurchasesUpdatedListener {
    data class Item(val id: String, val price: String)
    sealed interface State {
        data object Loading : State
        data class Ready(val items: List<Item>) : State
        /** Play 商店不能用，或這個版本不是從 Play 安裝的。 */
        data object Unavailable : State
    }
    enum class Message { Thanks, Pending, Failed }

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state
    private val _message = MutableStateFlow<Message?>(null)
    val message: StateFlow<Message?> = _message
    fun clearMessage() { _message.value = null }

    private var details: Map<String, ProductDetails> = emptyMap()
    private var connecting = false

    private val client: BillingClient by lazy {
        BillingClient.newBuilder(context)
            .setListener(this)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
    }

    /** 打開「關於」頁時呼叫：連上 Play、查價格，並把之前沒處理完的贊助處理掉。 */
    fun load() {
        if (connecting || _state.value is State.Ready) return
        connecting = true
        _state.value = State.Loading
        runCatching {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(r: BillingResult) {
                    connecting = false
                    if (r.responseCode != BillingClient.BillingResponseCode.OK) { _state.value = State.Unavailable; return }
                    queryProducts()
                    finishOpenPurchases()
                }
                override fun onBillingServiceDisconnected() { connecting = false }
            })
        }.onFailure { connecting = false; _state.value = State.Unavailable }
    }

    private fun queryProducts() {
        val params = QueryProductDetailsParams.newBuilder().setProductList(
            IDS.map {
                QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.INAPP).build()
            },
        ).build()
        client.queryProductDetailsAsync(params) { r, result ->
            val list = if (r.responseCode == BillingClient.BillingResponseCode.OK) result.productDetailsList else emptyList()
            details = list.associateBy { it.productId }
            val items = IDS.mapNotNull { id ->
                val d = details[id] ?: return@mapNotNull null
                Item(id, d.oneTimePurchaseOfferDetails?.formattedPrice ?: return@mapNotNull null)
            }
            _state.value = if (items.isEmpty()) State.Unavailable else State.Ready(items)
        }
    }

    fun buy(activity: Activity, id: String) {
        val d = details[id] ?: return
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(
            listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()),
        ).build()
        val r = client.launchBillingFlow(activity, params)
        if (r.responseCode != BillingClient.BillingResponseCode.OK &&
            r.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) _message.value = Message.Failed
    }

    override fun onPurchasesUpdated(r: BillingResult, purchases: MutableList<Purchase>?) {
        when (r.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases.orEmpty().forEach { handle(it, announce = true) }
            BillingClient.BillingResponseCode.USER_CANCELED -> {}
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> finishOpenPurchases()
            else -> _message.value = Message.Failed
        }
    }

    /** 付款完成的贊助要「消耗」掉，才能再贊助；付款還在處理中的（例如超商代碼）先等。 */
    private fun handle(p: Purchase, announce: Boolean) {
        when (p.purchaseState) {
            Purchase.PurchaseState.PURCHASED ->
                client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { cr, _ ->
                    if (announce && cr.responseCode == BillingClient.BillingResponseCode.OK) _message.value = Message.Thanks
                }
            Purchase.PurchaseState.PENDING -> if (announce) _message.value = Message.Pending
            else -> {}
        }
    }

    private fun finishOpenPurchases() {
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { r, list ->
            if (r.responseCode == BillingClient.BillingResponseCode.OK) list.forEach { handle(it, announce = false) }
        }
    }

    companion object {
        /** Play Console 裡的商品 ID（建立後不能改）。 */
        val IDS = listOf("donate_50", "donate_100")
    }
}
