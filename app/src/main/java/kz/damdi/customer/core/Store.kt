package kz.damdi.customer.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties.*
import android.util.Base64
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.util.UUID
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.*
import kotlinx.serialization.json.Json
import kz.damdi.customer.BuildConfig
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@Serializable data class Entry(val dish: Dish, val count: Int)

@Serializable
data class Basket(val restaurant: Restaurant? = null, val rows: List<Entry> = emptyList()) {
    val total
        get() = rows.sumOf { it.count * it.dish.priceMinor }

    fun change(r: Restaurant, d: Dish, delta: Int): Basket {
        val base = if (restaurant?.id == r.id) rows else emptyList()
        val old = base.find { it.dish.id == d.id }
        if (delta > 0 && (!d.available || !r.open || old == null && base.size >= 50)) return this
        val count = ((old?.count ?: 0) + delta).coerceIn(0, 50)
        val next =
            if (old == null) base + Entry(d, count)
            else base.map { if (it == old) it.copy(count = count) else it }
        return Basket(r, next.filter { it.count > 0 }).let {
            if (it.rows.isEmpty()) Basket() else it
        }
    }

    fun reconcile(m: Menu): Basket {
        if (m.restaurant.id != restaurant?.id) return this
        val catalog = m.dishes.associateBy { it.id }
        return Basket(
            m.restaurant,
            rows.map { it.copy(dish = catalog[it.dish.id] ?: it.dish.copy(available = false)) },
        )
    }
}

@Serializable
data class Attempt(val purchase: Purchase, val key: String = UUID.randomUUID().toString())

@Serializable
data class Snapshot(
    val session: Session? = null,
    val owner: String? = null,
    val shops: List<Restaurant>? = null,
    val menus: Map<String, Menu> = emptyMap(),
    val orders: List<Order>? = null,
    val basket: Basket = Basket(),
    val attempt: Attempt? = null,
    val theme: Int = 0,
    val dismissed: Set<String> = emptySet(),
    val seen: String? = null,
    val checkoutPhone: String? = null,
    val catalogueLanguage: String = "ru",
) {
    fun sanitized() =
        copy(
            shops = shops?.map { it.copy(imageUrl = null) },
            menus =
                menus.mapValues { (_, m) ->
                    m.copy(
                        restaurant = m.restaurant.copy(imageUrl = null),
                        categories =
                            m.categories.map { c ->
                                c.copy(items = c.items.map { it.copy(imageUrl = null) })
                            },
                    )
                },
            basket =
                basket.copy(
                    restaurant = basket.restaurant?.copy(imageUrl = null),
                    rows = basket.rows.map { it.copy(dish = it.dish.copy(imageUrl = null)) },
                ),
        )

    fun withOrder(o: Order) =
        copy(
            orders =
                (listOf(o) + orders.orEmpty().filterNot { it.id == o.id }).sortedByDescending {
                    it.createdAt
                }
        )
}

val json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}
private val Context.store by preferencesDataStore("customer")

interface CustomerStore {
    suspend fun load(): Snapshot

    suspend fun save(data: Snapshot)

    fun api(token: () -> String?): Api

    fun offline(): Boolean
}

@dagger.Module
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
abstract class StoreModule {
    @dagger.Binds abstract fun bind(s: Store): CustomerStore
}

@Singleton
class Store @Inject constructor(@ApplicationContext private val context: Context) : CustomerStore {
    override fun offline() =
        context.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork == null

    private val field = stringPreferencesKey(BuildConfig.API)
    private val key by lazy {
        val alias = "customer-cache"
        val provider = "AndroidKeyStore"
        KeyStore.getInstance(provider).apply { load(null) }.getKey(alias, null) as? SecretKey
            ?: KeyGenerator.getInstance(KEY_ALGORITHM_AES, provider)
                .apply {
                    init(
                        KeyGenParameterSpec.Builder(alias, PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
                            .setBlockModes(BLOCK_MODE_GCM)
                            .setEncryptionPaddings(ENCRYPTION_PADDING_NONE)
                            .build()
                    )
                }
                .generateKey()
    }

    private fun cipher() = Cipher.getInstance("AES/GCM/NoPadding")

    override suspend fun load() =
        withContext(Dispatchers.IO) {
            val raw = context.store.data.first()[field] ?: return@withContext Snapshot()
            val bytes = Base64.decode(raw, Base64.NO_WRAP)
            val plain =
                cipher().run {
                    init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
                    doFinal(bytes, 12, bytes.size - 12)
                }
            json.decodeFromString<Snapshot>(plain.decodeToString())
        }

    override suspend fun save(data: Snapshot) =
        withContext(Dispatchers.IO) {
            val plain = json.encodeToString(data.sanitized()).encodeToByteArray()
            context.store.edit {
                it[field] =
                    cipher().run {
                        init(Cipher.ENCRYPT_MODE, key)
                        Base64.encodeToString(iv + doFinal(plain), Base64.NO_WRAP)
                    }
            }
            Unit
        }

    override fun api(token: () -> String?): Api {
        val client =
            OkHttpClient.Builder()
                .readTimeout(35, java.util.concurrent.TimeUnit.SECONDS)
                .followRedirects(false)
                .addInterceptor { chain ->
                    val req =
                        chain
                            .request()
                            .newBuilder()
                            .header("X-Request-Id", UUID.randomUUID().toString())
                    token()?.let { req.header("Authorization", "Bearer $it") }
                    val request = req.build()
                    // Retry a transient gateway failure once, only for reads.
                    if (request.method != "GET") return@addInterceptor chain.proceed(request)
                    try {
                        val response = chain.proceed(request)
                        if (response.code !in 502..504 || response.header("Retry-After") != null)
                            return@addInterceptor response
                        response.close()
                    } catch (e: java.io.IOException) {
                        if (chain.call().isCanceled() || e is javax.net.ssl.SSLException ||
                            e is java.io.InterruptedIOException) throw e
                    }
                    try {
                        Thread.sleep(800)
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw java.io.InterruptedIOException("Retry interrupted")
                    }
                    if (chain.call().isCanceled()) throw java.io.IOException("Canceled")
                    chain.proceed(request)
                }
                .build()
        return Retrofit.Builder()
            .baseUrl(BuildConfig.API)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(Api::class.java)
    }
}
