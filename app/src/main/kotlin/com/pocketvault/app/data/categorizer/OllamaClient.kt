package com.pocketvault.app.data.categorizer

import com.pocketvault.app.data.importer.CsvExcelParser
import com.pocketvault.app.data.importer.ParsedRow
import com.pocketvault.app.data.importer.TransactionFingerprint
import com.pocketvault.app.data.model.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

@Serializable
private data class OllamaTagsResponse(
    val models: List<OllamaModelInfo> = emptyList(),
)

@Serializable
private data class OllamaModelInfo(
    val name: String,
)

@Serializable
private data class OllamaGenerateRequest(
    val model: String,
    val prompt: String,
    val stream: Boolean = false,
    val format: String = "json",
)

@Serializable
private data class OllamaGenerateResponse(
    val response: String = "",
)

@Serializable
private data class OllamaCategorySuggestion(
    val category_id: String = "",
)

@Serializable
private data class OllamaParsedStatementResponse(
    val transactions: List<OllamaParsedTx> = emptyList(),
)

@Serializable
private data class OllamaParsedTx(
    val date: String = "",
    val description: String = "",
    val amount: String = "",
)

/**
 * Optional local-network Ollama client (disabled by default).
 * Enforces that connections only go to private LAN hosts (192.168.x.x, 10.x.x.x, 172.16-31.x.x,
 * localhost, *.local) or HTTPS so financial text never accidentally leaves your home network.
 */
class OllamaClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun validateLocalEndpoint(baseUrl: String): Result<String> = runCatching {
        val normalized = baseUrl.trim().trimEnd('/')
        val url = normalized.toHttpUrlOrNull() ?: error("Invalid URL format")
        val host = url.host.lowercase()
        val isPrivateOrLocal = host == "localhost" ||
            host == "127.0.0.1" ||
            host == "10.0.2.2" ||
            host.endsWith(".local") ||
            host.startsWith("192.168.") ||
            host.startsWith("10.") ||
            Regex("^172\\.(1[6-9]|2\\d|3[0-1])\\..*").matches(host)

        require(isPrivateOrLocal || url.isHttps) {
            "Ollama endpoint must be a private LAN IP (e.g. http://192.168.1.50:11434) or HTTPS"
        }
        normalized
    }

    suspend fun listModels(baseUrl: String): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = validateLocalEndpoint(baseUrl).getOrThrow()
            val req = Request.Builder().url("$cleanBase/api/tags").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Ollama returned HTTP ${resp.code}")
                val parsed = json.decodeFromString<OllamaTagsResponse>(resp.body?.string().orEmpty())
                parsed.models.map { it.name }
            }
        }
    }

    suspend fun suggestCategory(
        baseUrl: String,
        model: String,
        merchant: String,
        rawDescription: String,
        amountCents: Long,
        categories: List<Category>,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = validateLocalEndpoint(baseUrl).getOrThrow()
            val catList = categories.joinToString("\n") { "- ${it.id}: ${it.name}" }
            val dollars = String.format("%.2f", amountCents / 100.0)
            val prompt = """
                You are a personal finance categorizer. Choose the single best category_id from the list below.
                Return ONLY valid JSON: {"category_id": "<id>"}

                Categories:
                $catList

                Transaction:
                Merchant: $merchant
                Description: $rawDescription
                Amount USD: $dollars
            """.trimIndent()

            val reqPayload = json.encodeToString(
                OllamaGenerateRequest.serializer(),
                OllamaGenerateRequest(model = model, prompt = prompt),
            )
            val request = Request.Builder()
                .url("$cleanBase/api/generate")
                .post(reqPayload.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("Ollama error HTTP ${resp.code}")
                val gen = json.decodeFromString<OllamaGenerateResponse>(resp.body?.string().orEmpty())
                val suggestion = json.decodeFromString<OllamaCategorySuggestion>(gen.response)
                val validIds = categories.map { it.id }.toSet()
                require(suggestion.category_id in validIds) {
                    "Ollama returned unknown category id: ${suggestion.category_id}"
                }
                suggestion.category_id
            }
        }
    }

    suspend fun parseMessyPdfText(
        baseUrl: String,
        model: String,
        rawPdfText: String,
    ): Result<List<ParsedRow>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = validateLocalEndpoint(baseUrl).getOrThrow()
            val clipped = rawPdfText.take(8_000)
            val prompt = """
                Extract all financial transactions from the statement text below.
                Use negative numbers for purchases/expenses and positive numbers for deposits/credits.
                Return ONLY valid JSON in this exact shape:
                {"transactions":[{"date":"YYYY-MM-DD","description":"Merchant Name","amount":"-42.50"}]}

                Statement text:
                $clipped
            """.trimIndent()

            val reqPayload = json.encodeToString(
                OllamaGenerateRequest.serializer(),
                OllamaGenerateRequest(model = model, prompt = prompt),
            )
            val request = Request.Builder()
                .url("$cleanBase/api/generate")
                .post(reqPayload.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("Ollama error HTTP ${resp.code}")
                val gen = json.decodeFromString<OllamaGenerateResponse>(resp.body?.string().orEmpty())
                val parsed = json.decodeFromString<OllamaParsedStatementResponse>(gen.response)
                parsed.transactions.mapNotNull { item ->
                    val date = CsvExcelParser.parseFlexibleDate(item.date) ?: return@mapNotNull null
                    val cents = CsvExcelParser.parseAmountCents(item.amount) ?: return@mapNotNull null
                    if (item.description.isBlank()) return@mapNotNull null
                    ParsedRow(
                        postedDate = date,
                        rawDescription = item.description.trim(),
                        merchant = TransactionFingerprint.cleanMerchant(item.description),
                        amountCents = cents,
                    )
                }
            }
        }
    }
}
