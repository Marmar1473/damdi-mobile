package kz.damdi.customer.core

private val cuisines = listOf(
    listOf("Среднеазиатская кухня", "Орталық Азия асханасы", "Central Asian"),
    listOf("Здоровое питание", "Дұрыс тамақтану", "Healthy"),
    listOf("Японская кухня", "Жапон асханасы", "Japanese", "Японская", "Японский"),
    listOf("Бургеры", "Бургерлер", "Burgers"),
    listOf("Фастфуд", "Фастфуд", "Fast food"),
    listOf("Кофейня и фастфуд", "Кофехана және фастфуд", "Coffee shop and fast food"),
    listOf("Итальянская кухня", "Италия асханасы", "Italian"),
    listOf("Восточная кухня", "Шығыс асханасы", "Eastern"),
    listOf("Азиатская кухня", "Азия асханасы", "Asian"),
)

internal fun cuisineLabel(value: String, language: String): String {
    val row = cuisines.find { names -> names.any { it.equals(value.trim(), true) } } ?: return value
    return row[when (language) { "kk" -> 1; "en" -> 2; else -> 0 }]
}
