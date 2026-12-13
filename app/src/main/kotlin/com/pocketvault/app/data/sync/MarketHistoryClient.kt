package com.pocketvault.app.data.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

@Serializable
data class CachedMarketHistory(
    val fetchedAtEpochMs: Long = 0L,
    /** symbol -> (ISO date YYYY-MM-DD -> adjusted close price in USD) */
    val seriesBySymbol: Map<String, Map<String, Double>> = emptyMap(),
)

/**
 * Privacy-first historical market price fetcher for reconstructing historical investment values.
 * Only public ticker symbols (e.g. VTI, AAPL, SPY) are requested over HTTPS from Yahoo Finance's
 * public chart endpoint — zero account info, balances, share counts, or personal data ever leave the device.
 */
class MarketHistoryClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun fetchDailyHistory(
        symbols: Collection<String>,
        startDate: LocalDate,
        endDate: LocalDate = LocalDate.now(),
    ): Map<String, Map<LocalDate, Double>> = withContext(Dispatchers.IO) {
        val normalized = symbols
            .mapNotNull { normalizeYahooSymbol(it) }
            .plus(BENCHMARK_SYMBOL)
            .distinct()
            .take(35)

        // Pad start by 7 days so weekends/holidays at the boundary still have a prior close
        val period1 = startDate.minusDays(7).atStartOfDay(ZoneOffset.UTC).toEpochSecond()
        val period2 = endDate.plusDays(2).atStartOfDay(ZoneOffset.UTC).toEpochSecond()

        coroutineScope {
            normalized.map { symbol ->
                async {
                    val series = runCatching { fetchSingleSymbol(symbol, period1, period2) }
                        .getOrElse { emptyMap() }
                    symbol to series
                }
            }.awaitAll()
                .filter { (_, map) -> map.size >= 2 }
                .toMap()
        }
    }

    private fun fetchSingleSymbol(
        symbol: String,
        period1: Long,
        period2: Long,
    ): Map<LocalDate, Double> {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$symbol" +
            "?period1=$period1&period2=$period2&interval=1d"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) PocketVault")
            .header("Accept", "application/json")
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyMap()
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return emptyMap()
            return parseYahooChartJson(body)
        }
    }

    fun parseYahooChartJson(rawJson: String): Map<LocalDate, Double> {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return emptyMap()
        val resultArr = root["chart"]?.jsonObject?.get("result")?.jsonArray
            ?: return emptyMap()
        val first = resultArr.firstOrNull()?.jsonObject ?: return emptyMap()
        val timestamps = first["timestamp"]?.jsonArray ?: return emptyMap()
        val indicators = first["indicators"]?.jsonObject ?: return emptyMap()

        // Prefer adjclose (total return including splits & reinvested dividends), fallback to close
        val adjCloses = indicators["adjclose"]?.jsonArray
            ?.firstOrNull()?.jsonObject
            ?.get("adjclose")?.jsonArray
        val rawCloses = indicators["quote"]?.jsonArray
            ?.firstOrNull()?.jsonObject
            ?.get("close")?.jsonArray

        val out = sortedMapOf<LocalDate, Double>()
        for (i in 0 until timestamps.size) {
            val ts = timestamps[i].jsonPrimitive.longOrNull ?: continue
            val price = adjCloses?.getOrNull(i)?.jsonPrimitive?.doubleOrNull
                ?.takeIf { it > 0.0 && it.isFinite() }
                ?: rawCloses?.getOrNull(i)?.jsonPrimitive?.doubleOrNull
                    ?.takeIf { it > 0.0 && it.isFinite() }
                ?: continue
            val date = Instant.ofEpochSecond(ts).atZone(ZoneOffset.UTC).toLocalDate()
            out[date] = price
        }
        return out
    }

    companion object {
        const val BENCHMARK_SYMBOL = "SPY"

        private val cashSymbols = setOf(
            "CASH",
            "USD",
            "MMF",
            "CORE",
            "SWVXX",
            "SNAXX",
            "SWGXX",
            "SNOXX",
            "SPAXX",
            "FDRXX",
            "SPRXX",
            "FZFXX",
            "VMFXX",
            "VUSXX",
            "TTTXX",
            "FCASH",
            "QACDS",
        )

        fun isCashOrMoneyMarket(symbol: String, name: String = "", assetClass: String = ""): Boolean {
            val sym = symbol.trim().uppercase()
            if (sym.isEmpty() || sym in cashSymbols) return true
            if (assetClass.equals("Cash", ignoreCase = true)) return true
            val lowerName = name.lowercase()
            if (lowerName.contains("money market") || lowerName.contains("cash sweep") || lowerName.contains("bank sweep")) {
                return true
            }
            if (sym.length == 5 && sym.endsWith("XX") && lowerName.contains("cash")) return true
            return false
        }

        fun normalizeYahooSymbol(raw: String): String? {
            val cleaned = raw.trim().uppercase().removePrefix("$")
            if (cleaned.isEmpty() || cleaned.length > 10) return null
            if (cleaned in cashSymbols) return null
            // Skip numeric CUSIPs (e.g. 037833100) or strings with spaces
            if (cleaned.any { it.isWhitespace() }) return null
            if (cleaned.all { it.isDigit() }) return null
            if (cleaned.length == 9 && cleaned.first().isDigit()) return null
            val yahooFormatted = cleaned.replace('.', '-')
            if (!yahooFormatted.matches(Regex("^[A-Z0-9^][A-Z0-9\\-]{0,9}$"))) return null
            return yahooFormatted
        }
    }
}
