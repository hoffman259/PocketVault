package com.pocketvault.app.data.sync

import com.pocketvault.app.data.importer.TransactionFingerprint
import com.pocketvault.app.data.model.Account
import com.pocketvault.app.data.model.AccountType
import com.pocketvault.app.data.model.DefaultCategories
import com.pocketvault.app.data.model.Holding
import com.pocketvault.app.data.model.Transaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit

@Serializable
data class SimpleFinResponse(
    val errors: List<String> = emptyList(),
    val accounts: List<SimpleFinAccountDto> = emptyList(),
)

@Serializable
data class SimpleFinOrgDto(
    val domain: String? = null,
    val name: String? = null,
    @SerialName("sfin-url") val sfinUrl: String? = null,
)

@Serializable
data class SimpleFinAccountDto(
    val id: String,
    val name: String,
    val currency: String = "USD",
    val balance: String = "0",
    @SerialName("balance-date") val balanceDate: Long? = null,
    val org: SimpleFinOrgDto? = null,
    val transactions: List<SimpleFinTransactionDto> = emptyList(),
    val holdings: List<SimpleFinHoldingDto> = emptyList(),
)

@Serializable
data class SimpleFinTransactionDto(
    val id: String,
    val posted: Long,
    val amount: String,
    val description: String = "",
    val payee: String? = null,
    val memo: String? = null,
    val pending: Boolean = false,
)

@Serializable
data class SimpleFinHoldingDto(
    val id: String? = null,
    val symbol: String? = null,
    val description: String? = null,
    val shares: String? = null,
    @SerialName("cost_basis") val costBasis: String? = null,
    @SerialName("market_value") val marketValue: String? = null,
)

data class SimpleFinSyncPayload(
    val accounts: List<Account>,
    val transactions: List<Transaction>,
    val holdings: List<Holding>,
    val warnings: List<String>,
)

/**
 * Direct HTTPS client for SimpleFIN Bridge (https://bridge.simplefin.org).
 * Strictly enforces HTTPS and never sends credentials anywhere except the user's claimed Access URL.
 */
class SimpleFinClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Exchanges a Base64 SimpleFIN Setup Token for a permanent Access URL.
     */
    suspend fun claimSetupToken(setupToken: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleaned = setupToken.trim()
            val claimUrl = String(Base64.getDecoder().decode(cleaned), Charsets.UTF_8).trim()
            require(claimUrl.startsWith("https://")) {
                "SimpleFIN claim URL must use HTTPS"
            }
            val request = Request.Builder()
                .url(claimUrl)
                .post(ByteArray(0).toRequestBody(null))
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("SimpleFIN token claim failed (HTTP ${response.code}). Token may already be claimed.")
                }
                val accessUrl = response.body?.string()?.trim().orEmpty()
                require(accessUrl.startsWith("https://") && accessUrl.contains("@")) {
                    "Unexpected SimpleFIN access URL response"
                }
                accessUrl
            }
        }
    }

    /**
     * Fetches accounts, balances, transactions, and investment holdings from the SimpleFIN Access URL.
     */
    suspend fun fetchAccounts(
        accessUrl: String,
        lookbackDays: Long = 90,
    ): Result<SimpleFinSyncPayload> {
        val startEpoch = Instant.now().minusSeconds(lookbackDays * 86_400L).epochSecond
        return fetchAccountsWindow(accessUrl = accessUrl, startEpochSeconds = startEpoch, endEpochSeconds = null)
    }

    /**
     * Fetches a specific [startEpochSeconds]..[endEpochSeconds] window from SimpleFIN Bridge.
     * SimpleFIN caps individual requests to a 90-day range.
     */
    suspend fun fetchAccountsWindow(
        accessUrl: String,
        startEpochSeconds: Long,
        endEpochSeconds: Long? = null,
        accountIds: List<String> = emptyList(),
    ): Result<SimpleFinSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            require(accessUrl.startsWith("https://")) {
                "SimpleFIN Access URL must use HTTPS"
            }
            val parsed = accessUrl.toHttpUrlOrNull()
                ?: error("Invalid SimpleFIN Access URL")
            val username = parsed.username
            val password = parsed.password

            val urlBuilder = parsed.newBuilder()
                .username("")
                .password("")
                .addPathSegment("accounts")
                .addQueryParameter("start-date", startEpochSeconds.toString())
            if (endEpochSeconds != null) {
                urlBuilder.addQueryParameter("end-date", endEpochSeconds.toString())
            }
            accountIds.distinct().forEach { extId ->
                if (extId.isNotBlank()) {
                    urlBuilder.addQueryParameter("account", extId)
                }
            }
            val cleanUrl = urlBuilder.build()

            val request = Request.Builder()
                .url(cleanUrl)
                .header("Authorization", Credentials.basic(username, password))
                .header("Accept", "application/json")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("SimpleFIN sync failed (HTTP ${response.code})")
                }
                val body = response.body?.string().orEmpty()
                parseSyncJson(body)
            }
        }
    }

    /**
     * Walks backward in 85-day windows (safely under SimpleFIN's 90-day per-request cap)
     * up to [maxLookbackDays] to pull all available historical transactions from linked banks.
     * Stops early after 2 consecutive empty older windows to preserve SimpleFIN's daily quota.
     */
    suspend fun fetchFullHistory(
        accessUrl: String,
        maxLookbackDays: Long = 1095L,
        chunkDays: Long = 85L,
    ): Result<SimpleFinSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val nowEpoch = Instant.now().epochSecond
            val earliestLimitEpoch = nowEpoch - (maxLookbackDays * 86_400L)
            val chunkSeconds = chunkDays * 86_400L
            val overlapSeconds = 86_400L // 1-day overlap to avoid boundary misses

            var windowEnd: Long? = null
            var windowEndEpoch = nowEpoch
            var latestAccounts: List<Account> = emptyList()
            var latestHoldings: List<Holding> = emptyList()
            val allTransactions = mutableListOf<Transaction>()
            val seenTxKeys = mutableSetOf<String>()
            val allWarnings = mutableListOf<String>()
            var consecutiveEmptyChunks = 0
            var chunkIndex = 0

            while (windowEndEpoch > earliestLimitEpoch) {
                val windowStartEpoch = maxOf(earliestLimitEpoch, windowEndEpoch - chunkSeconds)
                val chunkResult = fetchAccountsWindow(
                    accessUrl = accessUrl,
                    startEpochSeconds = windowStartEpoch,
                    endEpochSeconds = windowEnd,
                )

                val payload = chunkResult.getOrElse { err ->
                    if (chunkIndex == 0) throw err
                    allWarnings += "Stopped backfill early at chunk ${chunkIndex + 1}: ${err.message}"
                    break
                }

                if (chunkIndex == 0) {
                    latestAccounts = payload.accounts
                    latestHoldings = payload.holdings
                }
                allWarnings += payload.warnings

                var addedInChunk = 0
                for (tx in payload.transactions) {
                    val dedupeKey = tx.externalId ?: tx.fingerprint
                    if (seenTxKeys.add(dedupeKey)) {
                        allTransactions += tx
                        addedInChunk++
                    }
                }

                if (chunkIndex > 0) {
                    if (addedInChunk == 0) {
                        consecutiveEmptyChunks++
                        if (consecutiveEmptyChunks >= 2) break
                    } else {
                        consecutiveEmptyChunks = 0
                    }
                }

                if (windowStartEpoch <= earliestLimitEpoch) break
                windowEndEpoch = windowStartEpoch + overlapSeconds
                windowEnd = windowEndEpoch
                chunkIndex++
            }

            SimpleFinSyncPayload(
                accounts = latestAccounts,
                transactions = allTransactions,
                holdings = latestHoldings,
                warnings = allWarnings.distinct(),
            )
        }
    }

    /**
     * Thoroughly walks backward in 85-day windows all the way to [startDate] for specific
     * [accountExternalIds] (e.g. 401(k) / retirement accounts) without stopping early on empty windows.
     */
    suspend fun fetchTargetedAccountHistory(
        accessUrl: String,
        accountExternalIds: List<String>,
        startDate: LocalDate,
        chunkDays: Long = 85L,
    ): Result<SimpleFinSyncPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val nowEpoch = Instant.now().epochSecond
            val earliestLimitEpoch = startDate.atStartOfDay(ZoneOffset.UTC).toEpochSecond()
            val chunkSeconds = chunkDays * 86_400L
            val overlapSeconds = 86_400L

            var windowEnd: Long? = null
            var windowEndEpoch = nowEpoch
            var latestAccounts: List<Account> = emptyList()
            var latestHoldings: List<Holding> = emptyList()
            val allTransactions = mutableListOf<Transaction>()
            val seenTxKeys = mutableSetOf<String>()
            val allWarnings = mutableListOf<String>()
            var chunkIndex = 0
            val maxChunks = 16

            while (windowEndEpoch > earliestLimitEpoch && chunkIndex < maxChunks) {
                val windowStartEpoch = maxOf(earliestLimitEpoch, windowEndEpoch - chunkSeconds)
                val chunkResult = fetchAccountsWindow(
                    accessUrl = accessUrl,
                    startEpochSeconds = windowStartEpoch,
                    endEpochSeconds = windowEnd,
                    accountIds = accountExternalIds,
                )

                val payload = chunkResult.getOrElse { err ->
                    if (chunkIndex == 0) throw err
                    allWarnings += "Stopped at chunk ${chunkIndex + 1}: ${err.message}"
                    break
                }

                if (chunkIndex == 0) {
                    latestAccounts = payload.accounts
                    latestHoldings = payload.holdings
                }
                allWarnings += payload.warnings

                for (tx in payload.transactions) {
                    val dedupeKey = tx.externalId ?: tx.fingerprint
                    if (seenTxKeys.add(dedupeKey)) {
                        allTransactions += tx
                    }
                }

                if (windowStartEpoch <= earliestLimitEpoch) break
                windowEndEpoch = windowStartEpoch + overlapSeconds
                windowEnd = windowEndEpoch
                chunkIndex++
            }

            SimpleFinSyncPayload(
                accounts = latestAccounts,
                transactions = allTransactions,
                holdings = latestHoldings,
                warnings = allWarnings.distinct(),
            )
        }
    }

    fun parseSyncJson(
        rawJson: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): SimpleFinSyncPayload {
        val dto = json.decodeFromString<SimpleFinResponse>(rawJson)
        val accounts = mutableListOf<Account>()
        val transactions = mutableListOf<Transaction>()
        val holdings = mutableListOf<Holding>()

        for (acctDto in dto.accounts) {
            val accountId = "sfin_${acctDto.id}"
            val institution = acctDto.org?.name?.takeIf { it.isNotBlank() }
                ?: acctDto.org?.domain
                ?: "Linked Institution"
            val type = inferAccountType(acctDto.name, institution, acctDto.holdings.isNotEmpty())
            val balanceCents = parseDollarsToCents(acctDto.balance)

            accounts += Account(
                id = accountId,
                externalId = acctDto.id,
                name = acctDto.name,
                institution = institution,
                type = type,
                balanceCents = balanceCents,
                currency = acctDto.currency.ifBlank { "USD" },
                lastSyncedEpochMs = nowEpochMs,
                isSample = false,
            )

            for (txDto in acctDto.transactions) {
                if (txDto.pending) continue
                val date = Instant.ofEpochSecond(txDto.posted).atZone(ZoneOffset.UTC).toLocalDate()
                val amountCents = parseDollarsToCents(txDto.amount)
                val rawDesc = listOfNotNull(txDto.payee, txDto.description, txDto.memo)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .joinToString(" - ")
                    .ifBlank { "Bank Transaction" }
                val merchant = TransactionFingerprint.cleanMerchant(txDto.payee?.ifBlank { null } ?: rawDesc)
                val fingerprint = TransactionFingerprint.compute(accountId, date, amountCents, rawDesc)

                transactions += Transaction(
                    id = "sfin_tx_${txDto.id}",
                    externalId = txDto.id,
                    fingerprint = fingerprint,
                    accountId = accountId,
                    postedDate = date,
                    amountCents = amountCents,
                    merchant = merchant,
                    rawDescription = rawDesc,
                    categoryId = DefaultCategories.UNCATEGORIZED,
                    isTransfer = false,
                    isRecurring = false,
                    notes = txDto.memo.orEmpty(),
                    importBatchId = null,
                    isSample = false,
                )
            }

            for (hDto in acctDto.holdings) {
                val symbol = hDto.symbol?.trim()?.takeIf { it.isNotEmpty() } ?: "HOLDING"
                val shares = hDto.shares?.toDoubleOrNull() ?: 0.0
                val marketVal = hDto.marketValue?.let { parseDollarsToCents(it) } ?: 0L
                val costBasis = hDto.costBasis?.let { parseDollarsToCents(it) }
                holdings += Holding(
                    id = hDto.id?.let { "sfin_h_$it" } ?: "sfin_h_${UUID.randomUUID()}",
                    accountId = accountId,
                    symbol = symbol,
                    name = hDto.description?.ifBlank { symbol } ?: symbol,
                    shares = shares,
                    costBasisCents = costBasis,
                    marketValueCents = marketVal,
                    assetClass = inferAssetClass(symbol, hDto.description.orEmpty()),
                    updatedEpochMs = nowEpochMs,
                    isSample = false,
                )
            }
        }

        return SimpleFinSyncPayload(
            accounts = accounts,
            transactions = transactions,
            holdings = holdings,
            warnings = dto.errors,
        )
    }

    companion object {
        fun parseDollarsToCents(raw: String): Long {
            val cleaned = raw.trim().replace("$", "").replace(",", "")
            if (cleaned.isEmpty()) return 0L
            return BigDecimal(cleaned)
                .multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .toLong()
        }

        fun inferAccountType(name: String, institution: String, hasHoldings: Boolean): AccountType {
            val nameLower = name.lowercase()
            val combined = "$name $institution".lowercase()
            return when {
                nameLower.contains("savor") || nameLower.contains("quicksilver") ||
                    nameLower.contains("venture") || nameLower.contains("sapphire") ||
                    nameLower.contains("freedom") || nameLower.contains("credit") ||
                    nameLower.contains("visa") || nameLower.contains("mastercard") ||
                    nameLower.contains("amex") || nameLower.contains("discover") ||
                    nameLower.contains("card") -> AccountType.CREDIT_CARD
                combined.contains("401k") || combined.contains("401(k)") ||
                    combined.contains("403b") || combined.contains("ira") ||
                    combined.contains("roth") || combined.contains("retirement") ||
                    combined.contains("adp") || combined.contains("alight") -> AccountType.RETIREMENT
                hasHoldings || combined.contains("529") || combined.contains("brokerage") ||
                    combined.contains("invest") || combined.contains("vanguard") ||
                    combined.contains("fidelity") || combined.contains("schwab") -> AccountType.INVESTMENT
                combined.contains("mortgage") || combined.contains("loan") ||
                    combined.contains("auto ") -> AccountType.LOAN
                combined.contains("saving") || combined.contains("money market") ||
                    combined.contains("hysa") -> AccountType.SAVINGS
                else -> AccountType.CHECKING
            }
        }

        fun inferAssetClass(symbol: String, description: String): String {
            val text = "$symbol $description".lowercase()
            return when {
                text.contains("bond") || text.contains("bnd") || text.contains("agg") ||
                    text.contains("treasury") || text.contains("tlt") -> "Bonds & Fixed Income"
                text.contains("intl") || text.contains("vxus") || text.contains("international") ||
                    text.contains("emerging") || text.contains("eafa") -> "International Equity"
                text.contains("cash") || text.contains("mmf") || text.contains("vmfxx") ||
                    text.contains("spaxx") || text.contains("money market") -> "Cash & Money Market"
                text.contains("reit") || text.contains("vnq") || text.contains("real estate") -> "Real Estate"
                else -> "US Equity"
            }
        }
    }
}
