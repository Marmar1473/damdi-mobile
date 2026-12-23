package kz.damdi.courier.core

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
    val restaurantAddress:String,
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
    val courierEarningsMinor: Long? = null,
) {
    val done
        get() = status in listOf("DELIVERED", "CANCELLED")

    val drop
        get() = Point(dropoffLat, dropoffLng)

    val pickup
        get() = Point(pickupLat, pickupLng)
}

@Serializable
data class Road(
    val distanceMeters: Double,
    val durationSeconds: Double,
    val coordinates: List<List<Double>>,
    val approximate: Boolean,
)

@Serializable data class Invalid(val field: String, val message: String)

@Serializable
data class Problem(
    val status: Int? = null,
    val title: String? = null,
    val detail: String? = null,
    val errors: List<Invalid>? = null,
    val lockedUntil: String? = null,
)

@Serializable data class RestaurantContact(val phone:String?=null, val name:String="", val id:String="")
@Serializable data class MenuName(val id:String, val name:String)
@Serializable data class MenuSection(val items:List<MenuName>)
@Serializable data class DeliveryMenu(val restaurant:RestaurantContact, val categories:List<MenuSection>)

@Serializable
data class CourierStats(
    val from: String, val to: String, val delivered: Long,
    val earningsMinor: Long, val averageMinor: Long, val daily: List<StatsDay>,
)

@Serializable
data class StatsDay(val day: String, val delivered: Long, val earningsMinor: Long)

@Serializable data class Message(val id: String, val author: String, val text: String)
@Serializable data class Conversation(val status: String, val messages: List<Message>)

interface Api {
    @GET("api/support/conversation") suspend fun chat(): Conversation
    @POST("api/support/messages") suspend fun message(@Body body: Map<String, String>): Conversation
    @PATCH("api/couriers/me/vehicle") suspend fun vehicle(@Body body: Map<String, String>): Courier

    @GET("api/analytics/courier")
    suspend fun stats(@Query("days") days: Int): CourierStats

    @GET("api/restaurants")
    suspend fun restaurants(@Query("lang") language: String): List<RestaurantContact>

    @GET("api/restaurants/{id}/menu")
    suspend fun menu(@Path("id") id: String, @Query("lang") language: String): DeliveryMenu

    @GET("api/restaurants/{id}")
    suspend fun restaurant(@Path("id") id: String, @Query("lang") language: String): RestaurantContact
    @POST("api/auth/login") suspend fun login(@Body body: Map<String, String>): Session

    @GET("api/auth/me") suspend fun me(): User
    @POST("api/auth/password") suspend fun password(@Body body: Map<String, String>): Session
    @GET("api/deliveries/{id}/photos") suspend fun photos(@Path("id") id: String): List<Photo>

    @GET("api/routes")
    suspend fun route(
        @Query("fromLat") a: Double,
        @Query("fromLng") b: Double,
        @Query("toLat") c: Double,
        @Query("toLng") d: Double,
    ): Road
    @GET("api/couriers/me") suspend fun profile():Courier
    @PATCH("api/couriers/me/availability") suspend fun online(@Body body:Map<String,Boolean>):Courier
    @PUT("api/couriers/me/location") suspend fun locate(@Body body:Fix)
    @GET("api/orders/courier") suspend fun orders(@Query("active") active:Boolean):List<Order>
    @GET("api/orders/available") suspend fun available():List<Order>
    @GET("api/deliveries/offers") suspend fun offers(@Query("background") background:Boolean):List<Offer>
    @POST("api/deliveries/offers/{id}/{answer}") suspend fun answer(@Path("id") id:String,@Path("answer") answer:String)
    @POST("api/deliveries/{id}/claim") suspend fun claim(@Path("id") id:String)
    @POST("api/deliveries/{id}/give-back") suspend fun release(@Path("id") id:String,@Body body:Map<String,String>)
    @POST("api/orders/{id}/transitions") suspend fun pickup(@Path("id") id:String,@Body body:Map<String,String>)
    @POST("api/deliveries/{id}/photos/upload-url") suspend fun upload(@Path("id") id:String,@Body body:Map<String,String>):TargetUrl
}
@Serializable data class Courier(val available:Boolean,val vehicle:String,val active:Boolean,val location:Fix?=null)
@Serializable data class Fix(val lat:Double,val lng:Double,val heading:Float?=null)
@Serializable data class Photo(val status:String,val reason:String?=null)
@Serializable data class TargetUrl(val method:String,val url:String,val headers:Map<String,String>,val photoId:String)
@Serializable data class Offer(val offerId:String,val orderId:String,val restaurantName:String,
    val restaurantAddress:String,val dropoffAddress:String,val distanceKm:Double,val cashToCollectMinor:Long,
    val secondsLeft:Long,val expiresAt:String,val pickupLat:Double,val pickupLng:Double,val dropoffLat:Double,val dropoffLng:Double)

// Present translated labels without changing the dispatch order or its captured prices.
internal fun Order.localized(menu: DeliveryMenu?): Order {
    if (done || menu == null || menu.restaurant.id != restaurantId) return this
    val names = menu.categories.flatMap { it.items }.associate { it.id to it.name }
    return copy(
        restaurantName = menu.restaurant.name.ifBlank { restaurantName },
        items = items.map { item ->
            val name = names[item.menuItemId]?.takeIf { it.isNotBlank() }
            if (name == null) item else item.copy(name = name)
        },
    )
}
