package com.tifloacosta.nativeprototype

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class CatalogItem(
    val id: String,
    val title: String,
    val language: String,
    val category: String,
    val categories: List<String>,
    val summary: String,
    val url: String,
    val isNew: Boolean = false,
    val newsDate: String = "",
    val folderPath: List<String> = emptyList(),
    val searchText: String = "",
    val readerUrl: String = "",
    val playlistItemId: String? = null,
    val body: String = "",
    val sourceName: String = "",
    val publishedAt: String = ""
)

data class Catalog(val news: List<CatalogItem> = emptyList(), val resources: List<CatalogItem> = emptyList(), val videos: List<CatalogItem> = emptyList())

data class CatalogLoad(val catalog: Catalog, val status: String = "", val lastUpdatedMillis: Long? = null)

object CatalogLogic {
    fun newsCategories(items: List<CatalogItem>): List<String> =
        items.flatMap { it.categories }.filter { it.isNotBlank() }.distinct().sorted()
    fun resourceCategories(items: List<CatalogItem>): List<String> =
        items.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()

    // News index 0 = choose; 1 = all; 2+ = one category.
    fun newsForCategory(items: List<CatalogItem>, categories: List<String>, selected: Int): List<CatalogItem> {
        if (selected == 0) return emptyList()
        val filtered = if (selected == 1) items
            else categories.getOrNull(selected - 2)?.let { key -> items.filter { key in it.categories } }.orEmpty()
        // ISO 8601 UTC: ordenar por fecha real, no por el identificador de la noticia.
        return filtered.sortedWith(compareByDescending<CatalogItem> { it.newsDate }.thenBy { it.id })
    }

    // Resources index 0 = choose; 1+ = a chosen category.
    fun resourcesForCategory(items: List<CatalogItem>, categories: List<String>, selected: Int): List<CatalogItem> {
        val key = categories.getOrNull(selected - 1) ?: return emptyList()
        return items.filter { it.category == key }
    }

    fun resourceChildren(items: List<CatalogItem>, path: List<String>): List<String> =
        items.asSequence().map { it.folderPath }
            .filter { it.size > path.size && it.take(path.size) == path }
            .map { it[path.size] }.distinct().sortedWith(compareByDescending<String> { it.matches(Regex("20[0-9]{2}")) }
                .thenByDescending { it.toIntOrNull() ?: 0 }.thenBy { it }).toList()

    fun resourceDocuments(items: List<CatalogItem>, path: List<String>): List<CatalogItem> {
        val documents = items.filter { it.folderPath == path }
        val year = path.firstOrNull()?.toIntOrNull()
        return if (year != null && documents.all(::isPill)) documents.sortedWith(
            compareByDescending<CatalogItem> { pillOrder(it, year) }.thenBy { it.title }.thenBy { it.id }
        ) else documents
    }

    private fun pillOrder(item: CatalogItem, year: Int): Int {
        if (year >= 2026) return pillEdition(item) ?: 0
        val fields = item.id.split("-")
        val index = fields.indexOf(year.toString())
        if (index >= 0 && index + 2 < fields.size) {
            val month = fields[index + 1].toIntOrNull()
            val day = fields[index + 2].toIntOrNull()
            if (month != null && day != null && month in 1..12 && day in 1..31) return month * 100 + day
        }
        return pillEdition(item) ?: 0
    }

    private fun normalizedSearch(value: String): String =
        java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

    fun matchesQuery(item: CatalogItem, query: String): Boolean {
        val terms = normalizedSearch(query).trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (terms.isEmpty()) return false
        val haystack = normalizedSearch(listOf(item.title, item.summary, item.category,
            item.folderPath.joinToString(" "), item.searchText).joinToString(" "))
        return terms.all { haystack.contains(it) }
    }

    private fun isPill(item: CatalogItem) = item.category in setOf("Píldoras", "Pills")

    private fun metadataYears(item: CatalogItem): List<Int> =
        listOf(item.id, item.url, item.readerUrl, item.newsDate, item.publishedAt).asSequence()
            .flatMap { Regex("(?<![0-9])20[0-9]{2}(?![0-9])").findAll(it).map { m -> m.value.toInt() } }
            .distinct().toList()

    private fun pillEdition(item: CatalogItem): Int? =
        Regex("[0-9]+").findAll(item.title).lastOrNull()?.value
            ?.takeIf { it.length <= 3 }?.toIntOrNull()

    internal fun pillYear(item: CatalogItem, all: List<CatalogItem>): Int? {
        val ownYears = metadataYears(item)
        if (ownYears.isNotEmpty()) return ownYears.singleOrNull()
        val edition = pillEdition(item) ?: return null
        return all.filter { isPill(it) && pillEdition(it) == edition }
            .flatMap(::metadataYears).distinct().singleOrNull()
    }

    fun resourceTree(items: List<CatalogItem>, all: List<CatalogItem>): List<CatalogItem> =
        items.map { item ->
            if (!isPill(item)) item
            else if (item.folderPath.firstOrNull()?.matches(Regex("20[0-9]{2}")) == true) item
            else pillYear(item, all)?.let { item.copy(folderPath = listOf(it.toString()) + item.folderPath) } ?: item
        }

    fun categoryLabel(key: String): String = when(key) {
        "apple" -> "Apple"
        "android" -> "Android"
        "windows" -> "Windows"
        "jaws" -> "JAWS"
        "nvda" -> "NVDA"
        "apps-accesibles" -> "Apps accesibles"
        "programas-accesibles" -> "Programas accesibles"
        "gafas-inteligentes" -> "Gafas inteligentes"
        "productos-disponibles" -> "Productos disponibles"
        "proyectos-prototipos" -> "Proyectos y prototipos"
        "tecnologia-accesibilidad" -> "Tecnología y accesibilidad"
        "ia-accesibilidad" -> "Inteligencia artificial y accesibilidad"
        "braille" -> "Braille y comunicación accesible"
        "movilidad" -> "Movilidad, orientación y autonomía"
        "sordoceguera" -> "Tecnología para personas sordociegas"
        "tecnologia-general" -> "Tecnología general"
        else -> key.replace("-", " ").replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }
}

object CatalogRepository {
    private const val CATALOG_URL = "https://tifloacosta.com/mobile-content.json"
    private const val CACHE_FILE = "native-prototype-catalog.json"

    private fun parse(jsonText: String): Catalog {
        val root = JSONObject(jsonText)
        require(root.optInt("schemaVersion") == 1) { "Versión de catálogo desconocida" }

        fun records(key: String): List<CatalogItem> {
            val data = root.optJSONArray(key) ?: return emptyList()
            return (0 until data.length()).mapNotNull { i ->
                val o = data.optJSONObject(i) ?: return@mapNotNull null
                val categories = o.optJSONArray("categories")?.let { a ->
                    (0 until a.length()).map { index -> a.optString(index) }
                } ?: listOfNotNull(o.optString("category").takeIf { it.isNotBlank() })
                CatalogItem(
                    id = o.optString("id"), title = o.optString("title"),
                    language = o.optString("lang", "es"),
                    category = o.optString("category"), categories = categories,
                    summary = listOf("summary", "excerpt", "description", "body")
                        .firstNotNullOfOrNull { field -> o.optString(field).takeIf { it.isNotBlank() } }.orEmpty(),
                    url = listOf("originalUrl", "openUrl", "url")
                        .firstNotNullOfOrNull { field -> o.optString(field).takeIf { it.isNotBlank() } }.orEmpty(),
                    isNew = o.optBoolean("isNew", false),
                    newsDate = o.optString("newsDate").ifBlank { o.optString("publishedAt", "") },
                    folderPath = o.optJSONArray("folderPath")?.let { parts ->
                        (0 until parts.length()).map { parts.optString(it).trim() }
                            .filter { it.isNotEmpty() }
                    }.orEmpty(),
                    searchText = o.optString("searchText"),
                    readerUrl = o.optString("openUrl"),
                    body = o.optString("body"),
                    sourceName = o.optString("sourceName"),
                    publishedAt = o.optString("publishedAt")
                )
            }
        }
        return Catalog(records("news"), records("resources"), records("videos"))
    }

    suspend fun load(context: Context): CatalogLoad = withContext(Dispatchers.IO) {
        val cache = context.getFileStreamPath(CACHE_FILE)
        try {
            val connection = URL(CATALOG_URL).openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.setRequestProperty("Accept", "application/json")
            val bytes = try {
                check(connection.responseCode == 200) { "Catálogo no disponible" }
                connection.inputStream.use { it.readBytes() }
            } finally { connection.disconnect() }
            val json = bytes.toString(Charsets.UTF_8)
            val catalog = parse(json)
            // Cache only after successful schema validation.
            val atomic = AtomicFile(cache)
            val output = atomic.startWrite()
            try { output.write(bytes); atomic.finishWrite(output) }
            catch (error: Exception) { atomic.failWrite(output); throw error }
            CatalogLoad(catalog, lastUpdatedMillis = cache.lastModified().takeIf { it > 0 })
        } catch (error: CancellationException) { throw error }
        catch (error: Exception) {
            if (cache.isFile || java.io.File(cache.path + ".bak").isFile) {
                try {
                    CatalogLoad(parse(AtomicFile(cache).openRead().use { it.readBytes().toString(Charsets.UTF_8) }), "Sin conexión. Se muestra el catálogo guardado.", cache.lastModified().takeIf { it > 0 })
                } catch (_: Exception) {
                    CatalogLoad(Catalog(), "No se pudo cargar el catálogo.")
                }
            } else {
                CatalogLoad(Catalog(), "No se pudo cargar el catálogo. Comprueba la conexión.")
            }
        }
    }
}
