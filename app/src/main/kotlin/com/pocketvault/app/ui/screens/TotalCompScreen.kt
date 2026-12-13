package com.pocketvault.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pocketvault.app.data.VaultState
import com.pocketvault.app.data.importer.AdpPaystubSummary
import com.pocketvault.app.data.model.Transaction
import com.pocketvault.app.domain.analytics.FinanceAnalyticsEngine
import com.pocketvault.app.ui.components.MoneyFormat
import com.pocketvault.app.ui.theme.CoralAlert
import com.pocketvault.app.ui.theme.PositiveGreen
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val BenefitsBlue = Color(0xFF29B6F6)
private val RetirementPurple = Color(0xFF9575CD)

@Composable
fun TotalCompContent(
    state: VaultState,
    onUploadAdpPaystub: () -> Unit = {},
    onSaveAdpPaystub: (AdpPaystubSummary) -> Unit = {},
    onMarkAsTransfer: (Transaction) -> Unit = {},
) {
    val currentYear = remember { LocalDate.now().year }
    val availableYears = remember(state.transactions, state.adpPaystubsByYear, currentYear) {
        val txYears = state.transactions.map { it.postedDate.year }.toSet()
        (txYears + state.adpPaystubsByYear.keys + currentYear).sortedDescending()
    }
    var selectedYear by remember(availableYears) { mutableIntStateOf(availableYears.firstOrNull() ?: currentYear) }
    var showAllCashItems by remember { mutableStateOf(false) }
    var showEditAdpDialog by remember { mutableStateOf(false) }
    var transferCandidate by remember { mutableStateOf<Transaction?>(null) }
    val acctMap = remember(state.accounts) { state.accounts.associateBy { it.id } }
    val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }

    val summary = remember(state.transactions, state.accounts, state.categories, selectedYear) {
        FinanceAnalyticsEngine.computeTotalCompensation(
            transactions = state.transactions,
            accounts = state.accounts,
            categories = state.categories,
            year = selectedYear,
        )
    }

    val adpStub = state.adpPaystubsByYear[selectedYear]
    val yearLabel = if (selectedYear == currentYear) "$selectedYear YTD" else "$selectedYear"

    val effective401kCents = adpStub?.retirementYtdCents?.takeIf { it > 0L } ?: summary.employee401kCents
    val effectiveMatchCents = adpStub?.employerMatchYtdCents?.takeIf { it > 0L } ?: summary.employerMatchCents
    val effectiveTotalCompCents = if (adpStub != null && adpStub.grossYtdCents > 0L) {
        adpStub.grossYtdCents + effectiveMatchCents
    } else {
        summary.totalCompensationCents
    }
    val combined401kCents = effective401kCents + effectiveMatchCents
    val irs401kLimitCents = if (selectedYear >= 2026) 2_450_000L else 2_350_000L
    val irsProgress = (effective401kCents.toFloat() / irs401kLimitCents.toFloat()).coerceIn(0f, 1f)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Year selector chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(availableYears, key = { "comp_yr_$it" }) { yr ->
                    FilterChip(
                        selected = yr == selectedYear,
                        onClick = { selectedYear = yr },
                        label = { Text(if (yr == currentYear) "$yr YTD" else "$yr") },
                    )
                }
            }
        }

        // Import ADP Paystub PDF action bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(onClick = onUploadAdpPaystub) {
                    Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import ADP Paystub PDF")
                }
                OutlinedButton(onClick = { showEditAdpDialog = true }) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit")
                }
            }
        }

        // Hero Total Compensation Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (adpStub != null && adpStub.grossYtdCents > 0L) {
                            "Total Compensation ($yearLabel • Gross + Match)"
                        } else {
                            "Total Compensation ($yearLabel)"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                    Text(
                        text = MoneyFormat.format(effectiveTotalCompCents, wholeDollars = true),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = if (adpStub != null && adpStub.grossYtdCents > 0L) "Gross Pay" else "Cash / Payroll",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                            Text(
                                text = MoneyFormat.format(
                                    if (adpStub != null && adpStub.grossYtdCents > 0L) adpStub.grossYtdCents else summary.cashIncomeCents,
                                    wholeDollars = true,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "401(k) Contrib",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                            Text(
                                text = MoneyFormat.format(effective401kCents, wholeDollars = true),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Employer Match",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                            Text(
                                text = MoneyFormat.format(effectiveMatchCents, wholeDollars = true),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Total 401(k) Added (You + Match): ${MoneyFormat.format(combined401kCents)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    if (effective401kCents > 0L) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Employee 401(k) Limit Progress",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = "${MoneyFormat.format(effective401kCents, true)} / ${MoneyFormat.format(irs401kLimitCents, true)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { irsProgress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        // ADP Paystub Breakdown Card (Gross, Taxes, Benefits, Retirement, ADP RS Employer Match)
        if (adpStub != null) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "ADP Pay Statement ($yearLabel)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "As of ${adpStub.payDateIso}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AdpCategoryRow("Gross", adpStub.grossYtdCents, accentColor = null)
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        AdpCategoryRow("Taxes", adpStub.taxesYtdCents, accentColor = CoralAlert)
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        AdpCategoryRow("Benefits", adpStub.benefitsYtdCents, accentColor = BenefitsBlue)
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        AdpCategoryRow("Retirement", adpStub.retirementYtdCents, accentColor = RetirementPurple)
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        AdpCategoryRow("ADP RS Employer Match", adpStub.employerMatchYtdCents, accentColor = PositiveGreen)
                    }
                }
            }
        }

        // 401(k) Employee Contributions List
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "401(k) Contributions (${summary.employee401kItems.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = MoneyFormat.format(effective401kCents),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = PositiveGreen,
                )
            }
        }
        if (summary.employee401kItems.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Text(
                        text = if (adpStub != null && adpStub.retirementYtdCents > 0L) {
                            "YTD total loaded from ADP paystub (${MoneyFormat.format(adpStub.retirementYtdCents)}). Import ADP 401(k) account transactions to see individual contribution dates."
                        } else {
                            "No individual 401(k) contributions found for $yearLabel. Import your ADP paystub PDF above or import ADP 401(k) transactions."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        } else {
            items(summary.employee401kItems, key = { "emp401k_${it.id}" }) { tx ->
                CompEntryCard(
                    tx = tx,
                    accountLabel = acctMap[tx.accountId]?.shortAccountLabel,
                    dateFmt = dateFmt,
                )
            }
        }

        // Employer Match Contributions List
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Employer Match (${summary.employerMatchItems.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = MoneyFormat.format(effectiveMatchCents),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = PositiveGreen,
                )
            }
        }
        if (summary.employerMatchItems.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Text(
                        text = if (adpStub != null && adpStub.employerMatchYtdCents > 0L) {
                            "YTD Employer Match loaded from ADP paystub (${MoneyFormat.format(adpStub.employerMatchYtdCents)})."
                        } else {
                            "No employer match contributions found for $yearLabel."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        } else {
            items(summary.employerMatchItems, key = { "match_${it.id}" }) { tx ->
                CompEntryCard(
                    tx = tx,
                    accountLabel = acctMap[tx.accountId]?.shortAccountLabel,
                    dateFmt = dateFmt,
                )
            }
        }

        // Cash / Payroll Income List
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Payroll & Cash Income (${summary.cashIncomeItems.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = MoneyFormat.format(summary.cashIncomeCents),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = PositiveGreen,
                )
            }
        }
        if (summary.cashIncomeItems.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Text(
                        text = "No cash/payroll income recorded for $yearLabel.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        } else {
            val displayedCash = if (showAllCashItems) summary.cashIncomeItems else summary.cashIncomeItems.take(8)
            items(displayedCash, key = { "cash_${it.id}" }) { tx ->
                CompEntryCard(
                    tx = tx,
                    accountLabel = acctMap[tx.accountId]?.shortAccountLabel,
                    dateFmt = dateFmt,
                    onClick = { transferCandidate = tx },
                )
            }
            if (summary.cashIncomeItems.size > 8) {
                item {
                    TextButton(onClick = { showAllCashItems = !showAllCashItems }) {
                        Text(
                            if (showAllCashItems) {
                                "Show fewer payroll entries"
                            } else {
                                "Show all ${summary.cashIncomeItems.size} payroll entries"
                            },
                        )
                    }
                }
            }
        }
    }

    val txToTransfer = transferCandidate
    if (txToTransfer != null) {
        AlertDialog(
            onDismissRequest = { transferCandidate = null },
            title = { Text("Mark as Internal Transfer?") },
            text = {
                Text(
                    "Remove '${txToTransfer.merchant}' (${MoneyFormat.formatSigned(txToTransfer.amountCents)} on ${txToTransfer.postedDate}) from Income and Total Comp? Its value will stay included in your historical Net Worth from the beginning of recorded time.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onMarkAsTransfer(txToTransfer)
                        transferCandidate = null
                    },
                ) { Text("Mark as Transfer") }
            },
            dismissButton = {
                TextButton(onClick = { transferCandidate = null }) { Text("Cancel") }
            },
        )
    }

    if (showEditAdpDialog) {
        fun centsToField(c: Long): String = if (c > 0L) "%.2f".format(c / 100.0) else ""
        fun fieldToCents(s: String): Long = ((s.replace("$", "").replace(",", "").trim().toDoubleOrNull() ?: 0.0) * 100.0).toLong()

        var grossStr by remember(adpStub, selectedYear) { mutableStateOf(centsToField(adpStub?.grossYtdCents ?: 0L)) }
        var taxesStr by remember(adpStub, selectedYear) { mutableStateOf(centsToField(adpStub?.taxesYtdCents ?: 0L)) }
        var benefitsStr by remember(adpStub, selectedYear) { mutableStateOf(centsToField(adpStub?.benefitsYtdCents ?: 0L)) }
        var retirementStr by remember(adpStub, selectedYear) { mutableStateOf(centsToField(adpStub?.retirementYtdCents ?: 0L)) }
        var matchStr by remember(adpStub, selectedYear) { mutableStateOf(centsToField(adpStub?.employerMatchYtdCents ?: 0L)) }

        AlertDialog(
            onDismissRequest = { showEditAdpDialog = false },
            title = { Text("ADP Paystub Totals ($yearLabel)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = grossStr,
                        onValueChange = { grossStr = it },
                        label = { Text("Gross YTD ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = taxesStr,
                        onValueChange = { taxesStr = it },
                        label = { Text("Taxes YTD ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = benefitsStr,
                        onValueChange = { benefitsStr = it },
                        label = { Text("Benefits YTD ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = retirementStr,
                        onValueChange = { retirementStr = it },
                        label = { Text("Retirement / 401(k) YTD ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = matchStr,
                        onValueChange = { matchStr = it },
                        label = { Text("ADP RS Employer Match YTD ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveAdpPaystub(
                            AdpPaystubSummary(
                                year = selectedYear,
                                payDateIso = adpStub?.payDateIso ?: LocalDate.now().toString(),
                                fileName = adpStub?.fileName ?: "Manual ADP Entry",
                                grossYtdCents = fieldToCents(grossStr),
                                taxesYtdCents = fieldToCents(taxesStr),
                                benefitsYtdCents = fieldToCents(benefitsStr),
                                retirementYtdCents = fieldToCents(retirementStr),
                                employerMatchYtdCents = fieldToCents(matchStr),
                            ),
                        )
                        showEditAdpDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditAdpDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun AdpCategoryRow(
    label: String,
    amountCents: Long,
    accentColor: Color?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (accentColor != null) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accentColor),
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            text = MoneyFormat.format(amountCents),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun CompEntryCard(
    tx: Transaction,
    accountLabel: String?,
    dateFmt: DateTimeFormatter,
    onClick: (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tx.merchant,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = buildString {
                        append(tx.postedDate.format(dateFmt))
                        if (!accountLabel.isNullOrBlank()) append(" • $accountLabel")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (tx.rawDescription.isNotBlank() && !tx.rawDescription.equals(tx.merchant, ignoreCase = true)) {
                    Text(
                        text = tx.rawDescription,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "+${MoneyFormat.format(abs(tx.amountCents))}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = PositiveGreen,
            )
        }
    }
}
