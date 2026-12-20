package kz.damdi.customer.core

import kotlinx.serialization.Serializable
import retrofit2.http.*

@Serializable
data class User(
    val id: String,
    val email: String,
    val role: String,
    val fullName: String,
    val phone: String? = null,
    val mustChangePassword: Boolean = false,
    val lockedUntil: String? = null,
)

@Serializable data class Session(val token: String, val user: User)

@Serializable data class Point(val lat: Double, val lng: Double)

@Serializable data class Hours(val day: Int, val opens: String, val closes: String)

@Serializable
data class Restaurant(
    val id: String,
    val name: String,
    val cuisine: String,
    val description: String? = null,
    val address: String,
    val lat: Double,
    val lng: Double,
    val avgPrepMinutes: Int,
    val imageUrl: String? = null,
    val phone: String? = null,
    val openingHours: List<Hours> = emptyList(),
    val active: Boolean,
    val acceptingOrders: Boolean,
    val openNow: Boolean,
    val opensAt: String? = null,
) {
    val open
        get() = active && acceptingOrders && openNow

    val point
        get() = Point(lat, lng)
}

@Serializable
data class Nutrition(
    val weightGrams: Int? = null,
    val kcal: Int? = null,
    val proteinG: Int? = null,
    val fatG: Int? = null,
    val carbsG: Int? = null,
)

@Serializable data class Rating(val count: Int, val average: Double? = null)

@Serializable
data class Dish(
    val id: String,
    val name: String,
    val description: String? = null,
    val priceMinor: Long,
    val imageUrl: String? = null,
    val available: Boolean,
    val nutrition: Nutrition? = null,
    val rating: Rating? = null,
)

@Serializable data class Category(val id: String, val name: String, val items: List<Dish>)

@Serializable
data class Menu(val restaurant: Restaurant, val categories: List<Category>) {
    val dishes
        get() = categories.flatMap { it.items }
}

@Serializable data class Line(val menuItemId: String, val quantity: Int)

@Serializable
data class Address(
    val street: String = "",
    val building: String = "",
    val apartment: String? = null,
    val entrance: String? = null,
    val floor: String? = null,
    val intercom: String? = null,
)

@Serializable
data class Pricing(
    val restaurantId: String,
    val items: List<Line>,
    val dropoffLat: Double,
    val dropoffLng: Double,
)

@Serializable
data class Quote(
    val itemsTotalMinor: Long,
    val deliveryFeeMinor: Long,
    val totalMinor: Long,
    val distanceKm: Double,
)

@Serializable
data class Purchase(
    val restaurantId: String,
    val items: List<Line>,
    val dropoffLat: Double,
    val dropoffLng: Double,
    val address: Address,
    val contactPhone: String,
    val comment: String,
    val paymentMethod: String,
    val expectedTotalMinor: Long,
)

@Serializable
data class Item(
    val menuItemId: String,
    val name: String,
    val unitPriceMinor: Long,
    val quantity: Int,
)

@Serializable data class Change(val to: String, val at: String, val reason: String? = null)

@Serializable
data class Order(
    val id: String,
    val restaurantId: String,
    val restaurantName: String,
    val pickupLat: Double,
    val pickupLng: Double,
    val dropoffLat: Double,
    val dropoffLng: Double,
    val dropoffAddress: String,
    val address: Address? = null,
    val contactPhone: String? = null,
    val comment: String? = null,
    val courierId: String? = null,
    val status: String,
    val itemsTotalMinor: Long,
    val deliveryFeeMinor: Long,
    val totalMinor: Long,
    val paymentMethod: String,
    val paymentStatus: String,
    val prepMinutes: Int,
    val createdAt: String,
    val items: List<Item>,
    val history: List<Change> = emptyList(),
) {
    val done
        get() = status in listOf("DELIVERED", "CANCELLED")

    val drop
        get() = Point(dropoffLat, dropoffLng)

    val pickup
        get() = Point(pickupLat, pickupLng)
}

@Serializable
data class Tracking(
    val courierName: String? = null,
    val courierLocation: Point? = null,
    val pickup: Point,
    val dropoff: Point,
)

@Serializable
data class Road(
    val distanceMeters: Double,
    val durationSeconds: Double,
    val coordinates: List<List<Double>>,
    val approximate: Boolean,
)

@Serializable data class Label(val label: String? = null)

@Serializable data class Photo(val id: String, val status: String, val downloadUrl: String? = null)

@Serializable data class Stars(val menuItemId: String, val stars: Int)

@Serializable data class RatingRequest(val ratings: List<Stars>)

@Serializable data class RateDish(val menuItemId: String, val name: String, val stars: Int? = null)

@Serializable
data class Ratings(
    val orderId: String,
    val restaurantName: String,
    val canRate: Boolean,
    val rateUntil: String,
    val dishes: List<RateDish>,
)

@Serializable
data class Message(val id: String, val author: String, val text: String, val createdAt: String)

@Serializable
data class Chat(val status: String = "BOT", val messages: List<Message> = emptyList())

@Serializable data class Invalid(val field: String, val message: String)

@Serializable
data class Problem(
    val status: Int? = null,
    val title: String? = null,
    val detail: String? = null,
    val errors: List<Invalid>? = null,
    val lockedUntil: String? = null,
)

interface Api {
    @POST("api/auth/login") suspend fun login(@Body body: Map<String, String>): Session

    @POST("api/auth/register") suspend fun register(@Body body: Map<String, String>): Session

    @GET("api/auth/me") suspend fun me(): User

    @PATCH("api/auth/me") suspend fun edit(@Body body: Map<String, String>): User

    @POST("api/auth/password") suspend fun password(@Body body: Map<String, String>): Session

    @GET("api/restaurants") suspend fun restaurants(@Query("lang") language: String): List<Restaurant>

    @GET("api/restaurants/{id}/menu") suspend fun menu(@Path("id") id: String, @Query("lang") language: String): Menu

    @POST("api/orders/quote") suspend fun quote(@Body body: Pricing): Quote

    @POST("api/orders")
    suspend fun buy(@Header("Idempotency-Key") key: String, @Body body: Purchase): Order

    @GET("api/orders/my") suspend fun orders(): List<Order>

    @GET("api/orders/{id}") suspend fun order(@Path("id") id: String): Order

    @POST("api/orders/{id}/transitions")
    suspend fun cancel(@Path("id") id: String, @Body body: Map<String, String>): Order

    @GET("api/orders/my/to-rate") suspend fun pending(): List<Ratings>

    @GET("api/orders/{id}/ratings") suspend fun ratings(@Path("id") id: String): Ratings

    @POST("api/orders/{id}/ratings")
    suspend fun rate(@Path("id") id: String, @Body body: RatingRequest): Ratings

    @GET("api/deliveries/{id}/tracking") suspend fun track(@Path("id") id: String): Tracking

    @GET("api/deliveries/{id}/photos") suspend fun photos(@Path("id") id: String): List<Photo>

    @GET("api/routes")
    suspend fun route(
        @Query("fromLat") a: Double,
        @Query("fromLng") b: Double,
        @Query("toLat") c: Double,
        @Query("toLng") d: Double,
    ): Road

    @GET("api/geocode/reverse")
    suspend fun reverse(@Query("lat") lat: Double, @Query("lng") lng: Double): Label

    @GET("api/support/conversation") suspend fun chat(): Chat

    @POST("api/support/messages") suspend fun send(@Body body: Map<String, String>): Chat
}
