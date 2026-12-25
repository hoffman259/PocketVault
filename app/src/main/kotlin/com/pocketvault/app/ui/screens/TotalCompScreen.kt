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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.pocketvault.app.data.importer.TaxFormSummary
import com.pocketvault.app.data.model.Transaction
import com.pocketvault.app.data.model.VaultSettingsKeys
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
    onUploadTaxForm: () -> Unit = {},
    onSaveTaxForm: (TaxFormSummary) -> Unit = {},
    onDeleteTaxForm: (formId: String, label: String) -> Unit = { _, _ -> },
    onSaveFinishProsAnnualComp: (year: Int, annualCompCents: Long) -> Unit = { _, _ -> },
    onMarkAsTransfer: (Transaction) -> Unit = {},
    onMarkAsShoppingReturn: (Transaction) -> Unit = {},
    onSearch401kHistory: (year: Int) -> Unit = {},
) {
    val currentYear = remember { LocalDate.now().year }
    val availableYears = remember(state.transactions, state.adpPaystubsByYear, state.taxFormsByYear, currentYear) {
        val txYears = state.transactions.map { it.postedDate.year }.toSet()
        (txYears + state.adpPaystubsByYear.keys + state.taxFormsByYear.keys + currentYear)
            .filter { it >= 2025 }
            .sortedDescending()
    }
    var selectedYear by remember { mutableIntStateOf(availableYears.firstOrNull() ?: currentYear) }
    var showAllCashItems by remember { mutableStateOf(false) }
    var showAllFinishProsItems by remember { mutableStateOf(false) }
    var showEditAdpDialog by remember { mutableStateOf(false) }
    var showEditFinishProsDialog by remember { mutableStateOf(false) }
    var editingTaxForm by remember { mutableStateOf<TaxFormSummary?>(null) }
    var projectPostStubDeposits by remember { mutableStateOf(true) }
    var transferCandidate by remember { mutableStateOf<Transaction?>(null) }
    val acctMap = remember(state.accounts) { state.accounts.associateBy { it.id } }
    val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }

    val finishProsOverrides = remember(state.settings[VaultSettingsKeys.FINISH_PROS_ANNUAL_COMP]) {
        state.settings[VaultSettingsKeys.FINISH_PROS_ANNUAL_COMP]
            ?.split(";")
            ?.mapNotNull { entry ->
                val parts = entry.split("=")
                val y = parts.getOrNull(0)?.trim()?.toIntOrNull()
                val c = parts.getOrNull(1)?.trim()?.toLongOrNull()
                if (y != null && c != null) y to c else null
            }
            ?.toMap()
            ?: emptyMap()
    }
    val finishProsManualOverrideCents = finishProsOverrides[selectedYear]
        ?: if (selectedYear == 2026) 5_500_000L else 0L

    val summary = remember(state.transactions, state.accounts, state.categories, selectedYear) {
        FinanceAnalyticsEngine.computeTotalCompensation(
            transactions = state.transactions,
            accounts = state.accounts,
            categories = state.categories,
            year = selectedYear,
        )
    }

    val adpStub = state.adpPaystubsByYear[selectedYear]
    val yearTaxForms = state.taxFormsByYear[selectedYear].orEmpty()
    val taxFormsGrossCents = yearTaxForms.sumOf { it.grossWagesCents }
    val taxFormsTaxesCents = yearTaxForms.sumOf { it.totalTaxesCents }
    val taxForms401kCents = yearTaxForms.sumOf { it.retirement401kCents }
    val taxFormsBenefitsCents = yearTaxForms.sumOf { it.benefitsHsaCents }

    val projectedAdp = remember(
        adpStub,
        summary.cashIncomeItems,
        projectPostStubDeposits,
        selectedYear,
        state.adpPaystubsByYear,
        state.taxFormsByYear,
    ) {
        if (adpStub != null && adpStub.grossYtdCents > 0L) {
            FinanceAnalyticsEngine.projectAdpBreakdownWithPostStubDeposits(
                adpStub = adpStub,
                cashIncomeItems = summary.cashIncomeItems,
                includePostStubProjection = projectPostStubDeposits,
            )
        } else if (yearTaxForms.none { !FinanceAnalyticsEngine.isFinishProsTaxForm(it) && it.grossWagesCents > 0L }) {
            FinanceAnalyticsEngine.estimateAdpBreakdownFromPriorYear(
                year = selectedYear,
                cashIncomeItems = summary.cashIncomeItems,
                adpPaystubsByYear = state.adpPaystubsByYear,
                taxFormsByYear = state.taxFormsByYear,
            )
        } else {
            null
        }
    }
    val yearLabel = if (selectedYear == currentYear) "$selectedYear YTD" else "$selectedYear"

    val resolution = remember(summary, projectedAdp, yearTaxForms, finishProsManualOverrideCents) {
        FinanceAnalyticsEngine.resolveAnnualCompensation(
            summary = summary,
            projectedAdp = projectedAdp,
            yearTaxForms = yearTaxForms,
            finishProsManualOverrideCents = finishProsManualOverrideCents,
        )
    }
    val hasPrimaryTaxForms = resolution.hasPrimaryTaxForms
    val hasFinishProsTaxForms = resolution.hasFinishProsTaxForms
    val effective401kCents = resolution.effective401kCents
    val matchEstimate = resolution.matchEstimate
    val effectiveMatchCents = matchEstimate.totalMatchCents
    val effectiveGrossOrCashCents = resolution.primaryGrossOrCashCents
    val effectiveTotalCompCents = resolution.primaryTotalCompCents
    val finishProsAnnualCompCents = resolution.finishProsAnnualCompCents
    val householdTotalCompCents = resolution.householdTotalCompCents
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

        // Import ADP Paystub / W-2 / 1099 PDF action bar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(onClick = onUploadAdpPaystub) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ADP Paystub")
                    }
                    OutlinedButton(onClick = onUploadTaxForm) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("W-2 / 1099")
                    }
                    TextButton(onClick = { showEditAdpDialog = true }) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("Edit")
                    }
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
                        text = when {
                            hasPrimaryTaxForms -> "Primary Total Compensation ($yearLabel • W-2 / 1099)"
                            projectedAdp != null && projectedAdp.grossCents > 0L && projectedAdp.isEstimatedFromPriorYear ->
                                "Primary Total Compensation ($yearLabel • Est. Gross + Match)"
                            projectedAdp != null && projectedAdp.grossCents > 0L ->
                                "Primary Total Compensation ($yearLabel • Gross + Match)"
                            else -> "Primary Total Compensation ($yearLabel)"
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
                    if (finishProsAnnualCompCents > 0L || summary.finishProsTrackedCents > 0L) {
                        Text(
                            text = "Combined Household ($yearLabel incl. Finish Pros): ${MoneyFormat.format(householdTotalCompCents, wholeDollars = true)}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = when {
                                    hasPrimaryTaxForms -> "W-2 / 1099 Gross"
                                    projectedAdp != null && projectedAdp.grossCents > 0L && projectedAdp.isEstimatedFromPriorYear -> "Est. Gross Pay"
                                    projectedAdp != null && projectedAdp.grossCents > 0L -> "Gross Pay"
                                    else -> "Cash / Payroll"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                            Text(
                                text = MoneyFormat.format(effectiveGrossOrCashCents, wholeDollars = true),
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

        // Imported W-2 / 1099 Tax Forms Card for the selected year
        if (yearTaxForms.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Imported W-2 / 1099 Totals ($selectedYear)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        AdpCategoryRow("Gross Wages / 1099 Income", taxFormsGrossCents, accentColor = null)
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        AdpCategoryRow("Total Taxes Withheld", taxFormsTaxesCents, accentColor = CoralAlert)
                        if (taxFormsBenefitsCents > 0L) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            AdpCategoryRow("HSA / Benefits (Box 12 W)", taxFormsBenefitsCents, accentColor = BenefitsBlue)
                        }
                        if (taxForms401kCents > 0L) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            AdpCategoryRow("401(k) Deferrals (Box 12 D/AA)", taxForms401kCents, accentColor = RetirementPurple)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        val resolvedFpIds = resolution.finishProsTaxForms.map { it.id }.toSet()
                        yearTaxForms.forEach { form ->
                            val isFpForm = form.id in resolvedFpIds
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${form.formType} • ${form.payerName.ifBlank { form.fileName }}${if (isFpForm) " (Finish Pros)" else ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "Gross: ${MoneyFormat.format(form.grossWagesCents, true)} • Taxes: ${MoneyFormat.format(form.totalTaxesCents, true)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { editingTaxForm = form },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Edit ${form.formType}",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteTaxForm(form.id, "${form.formType} (${form.taxYear})") },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete ${form.formType}",
                                        tint = CoralAlert,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ADP Paystub Breakdown Card (Gross, Taxes, Benefits, Retirement, ADP RS Employer Match)
        if (projectedAdp != null && projectedAdp.grossCents > 0L) {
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
                                text = if (projectedAdp.isEstimatedFromPriorYear) {
                                    "Estimated Pay Breakdown ($yearLabel)"
                                } else {
                                    "ADP Pay Statement ($yearLabel)"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = if (projectedAdp.isEstimatedFromPriorYear) {
                                    "From ${projectedAdp.estimatedSourceLabel ?: "prior year"}"
                                } else {
                                    "Stub: ${adpStub?.payDateIso.orEmpty()}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AdpCategoryRow("Gross", projectedAdp.grossCents, accentColor = null)
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        AdpCategoryRow("Taxes", projectedAdp.taxesCents, accentColor = CoralAlert)
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        AdpCategoryRow("Benefits", projectedAdp.benefitsCents, accentColor = BenefitsBlue)
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        AdpCategoryRow("Retirement", projectedAdp.retirementCents, accentColor = RetirementPurple)
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        AdpCategoryRow("ADP RS Employer Match", effectiveMatchCents, accentColor = PositiveGreen)
                        if (projectedAdp.isEstimatedFromPriorYear) {
                            Text(
                                text = "Estimated from ${projectedAdp.estimatedSourceLabel ?: "prior year"} ratios applied to $yearLabel direct deposits. Upload an ADP paystub PDF above for exact YTD.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (projectedAdp.postStubDepositCount > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Includes +${MoneyFormat.format(projectedAdp.postStubEstimatedGrossCents, true)} est. gross from ${projectedAdp.postStubDepositCount} post-stub payroll deposit(s).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = { projectPostStubDeposits = false },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                ) {
                                    Text("Exact Stub Only", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        } else if (!projectPostStubDeposits) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Showing exact paystub YTD only (post-stub projection paused).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = { projectPostStubDeposits = true },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                ) {
                                    Text("Re-enable", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Finish Pros (Separate Earner) Compensation Section
        if (finishProsAnnualCompCents > 0L || summary.finishProsItems.isNotEmpty()) {
            item {
                val trackedCents = summary.finishProsTrackedCents
                val fpTaxesCents = resolution.finishProsTaxesWithheldCents
                val estNetAfterTaxCents = (finishProsAnnualCompCents - fpTaxesCents).coerceAtLeast(0L)
                val unlistedRemainderCents = (estNetAfterTaxCents - trackedCents).coerceAtLeast(0L)
                val trackedProgress = if (finishProsAnnualCompCents > 0L) {
                    (trackedCents.toFloat() / finishProsAnnualCompCents.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (hasFinishProsTaxForms) {
                                        "Finish Pros Compensation ($yearLabel • W-2)"
                                    } else {
                                        "Finish Pros Compensation ($yearLabel)"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = if (hasFinishProsTaxForms) {
                                        "From imported W-2 • Taxes withheld: ${MoneyFormat.format(fpTaxesCents, wholeDollars = true)}"
                                    } else {
                                        "Tracked separately • Assumed 16.76% tax withholding (no benefits or 401k)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                )
                            }
                            if (!hasFinishProsTaxForms) {
                                TextButton(
                                    onClick = { showEditFinishProsDialog = true },
                                ) {
                                    Text("Edit")
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = "Annual Total Comp",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = if (finishProsAnnualCompCents > 0L) {
                                        MoneyFormat.format(finishProsAnnualCompCents, wholeDollars = true)
                                    } else {
                                        "Not set"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Tracked Deposits",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = MoneyFormat.format(trackedCents, wholeDollars = true),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PositiveGreen,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (hasFinishProsTaxForms) "Taxes Withheld" else "Est. Taxes (16.76%)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = MoneyFormat.format(fpTaxesCents, wholeDollars = true),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = CoralAlert,
                                )
                            }
                        }
                        if (finishProsAnnualCompCents > 0L) {
                            LinearProgressIndicator(
                                progress = { trackedProgress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = if (hasFinishProsTaxForms) {
                                    "${summary.finishProsItems.size} deposit(s) tracked • Take-home after W-2 taxes: ${MoneyFormat.format(estNetAfterTaxCents, true)} (${MoneyFormat.format(unlistedRemainderCents, true)} unlisted/remaining)."
                                } else {
                                    "${summary.finishProsItems.size} deposit(s) tracked • Est. take-home: ${MoneyFormat.format(estNetAfterTaxCents, true)} (${MoneyFormat.format(unlistedRemainderCents, true)} unlisted/remaining)."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            }

            if (summary.finishProsItems.isNotEmpty()) {
                val displayedFp = if (showAllFinishProsItems) summary.finishProsItems else summary.finishProsItems.take(5)
                items(displayedFp, key = { "fp_${it.id}" }) { tx ->
                    CompEntryCard(
                        tx = tx,
                        accountLabel = acctMap[tx.accountId]?.shortAccountLabel,
                        dateFmt = dateFmt,
                        onClick = { transferCandidate = tx },
                    )
                }
                if (summary.finishProsItems.size > 5) {
                    item {
                        TextButton(onClick = { showAllFinishProsItems = !showAllFinishProsItems }) {
                            Text(
                                if (showAllFinishProsItems) {
                                    "Show fewer Finish Pros deposits"
                                } else {
                                    "Show all ${summary.finishProsItems.size} Finish Pros deposits"
                                },
                            )
                        }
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
                    modifier = Modifier.weight(1f),
                )
                if (state.isSimpleFinConnected) {
                    TextButton(
                        onClick = { onSearch401kHistory(selectedYear) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("Search History", style = MaterialTheme.typography.labelMedium)
                    }
                }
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
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                        modifier = Modifier.weight(1f),
                    )
                    if (state.isSimpleFinConnected) {
                        TextButton(
                            onClick = { onSearch401kHistory(selectedYear) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("Search History", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Text(
                        text = MoneyFormat.format(effectiveMatchCents),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = PositiveGreen,
                    )
                }
                if (matchEstimate.isProjectedFromPartialHistory && !matchEstimate.note.isNullOrBlank()) {
                    Text(
                        text = matchEstimate.note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
            title = { Text("Reclassify Income Item") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Choose how to handle '${txToTransfer.merchant}' (${MoneyFormat.formatSigned(txToTransfer.amountCents)} on ${txToTransfer.postedDate}):",
                    )
                    Text(
                        text = "• Shopping Return: removes from Income & Total Comp and reduces your Shopping spend.\n• Internal Transfer: removes from Income & Total Comp while keeping Net Worth intact.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            onMarkAsShoppingReturn(txToTransfer)
                            transferCandidate = null
                        },
                    ) { Text("Shopping Return") }
                    TextButton(
                        onClick = {
                            onMarkAsTransfer(txToTransfer)
                            transferCandidate = null
                        },
                    ) { Text("Transfer") }
                }
            },
            dismissButton = {
                TextButton(onClick = { transferCandidate = null }) { Text("Cancel") }
            },
        )
    }

    if (showEditFinishProsDialog && !hasFinishProsTaxForms) {
        var amountStr by remember(finishProsManualOverrideCents, selectedYear) {
            mutableStateOf(
                if (finishProsManualOverrideCents > 0L) "%.0f".format(finishProsManualOverrideCents / 100.0) else "55000",
            )
        }
        AlertDialog(
            onDismissRequest = { showEditFinishProsDialog = false },
            title = { Text("Finish Pros Annual Comp ($selectedYear)") },
            text = {
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it },
                    label = { Text("Annual Total Compensation ($)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cents = ((amountStr.replace("$", "").replace(",", "").trim().toDoubleOrNull() ?: 0.0) * 100.0).toLong()
                        onSaveFinishProsAnnualComp(selectedYear, cents)
                        showEditFinishProsDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditFinishProsDialog = false }) { Text("Cancel") }
            },
        )
    }

    val formToEdit = editingTaxForm
    if (formToEdit != null) {
        fun centsToField(c: Long): String = if (c > 0L) "%.2f".format(c / 100.0) else ""
        fun fieldToCents(s: String): Long = ((s.replace("$", "").replace(",", "").trim().toDoubleOrNull() ?: 0.0) * 100.0).toLong()

        val resolvedFpIds = resolution.finishProsTaxForms.map { it.id }.toSet()
        var isFinishProsEarner by remember(formToEdit.id) {
            mutableStateOf(formToEdit.isFinishPros ?: (formToEdit.id in resolvedFpIds))
        }
        var payerStr by remember(formToEdit.id) { mutableStateOf(formToEdit.payerName) }
        var grossStr by remember(formToEdit.id) { mutableStateOf(centsToField(formToEdit.grossWagesCents)) }
        var fedTaxStr by remember(formToEdit.id) { mutableStateOf(centsToField(formToEdit.federalTaxWithheldCents)) }
        var stateTaxStr by remember(formToEdit.id) { mutableStateOf(centsToField(formToEdit.stateTaxWithheldCents)) }
        var emp401kStr by remember(formToEdit.id) { mutableStateOf(centsToField(formToEdit.retirement401kCents)) }
        var hsaStr by remember(formToEdit.id) { mutableStateOf(centsToField(formToEdit.benefitsHsaCents)) }

        AlertDialog(
            onDismissRequest = { editingTaxForm = null },
            title = { Text("Edit ${formToEdit.formType} (${formToEdit.taxYear})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = !isFinishProsEarner,
                            onClick = { isFinishProsEarner = false },
                            label = { Text("Primary") },
                        )
                        FilterChip(
                            selected = isFinishProsEarner,
                            onClick = { isFinishProsEarner = true },
                            label = { Text("Finish Pros") },
                        )
                    }
                    OutlinedTextField(
                        value = payerStr,
                        onValueChange = { payerStr = it },
                        label = { Text("Employer / Payer Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = grossStr,
                        onValueChange = { grossStr = it },
                        label = { Text("Gross Wages / Total Comp ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = fedTaxStr,
                        onValueChange = { fedTaxStr = it },
                        label = { Text("Federal Tax Withheld ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = stateTaxStr,
                        onValueChange = { stateTaxStr = it },
                        label = { Text("State Tax Withheld ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = emp401kStr,
                        onValueChange = { emp401kStr = it },
                        label = { Text("401(k) Deferrals Box 12 D/AA ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = hsaStr,
                        onValueChange = { hsaStr = it },
                        label = { Text("HSA / Benefits Box 12 W ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val updatedGross = fieldToCents(grossStr)
                        onSaveTaxForm(
                            formToEdit.copy(
                                payerName = payerStr.trim().ifBlank { formToEdit.payerName },
                                grossWagesCents = updatedGross,
                                federalTaxWithheldCents = fieldToCents(fedTaxStr),
                                stateTaxWithheldCents = fieldToCents(stateTaxStr),
                                retirement401kCents = fieldToCents(emp401kStr),
                                benefitsHsaCents = fieldToCents(hsaStr),
                                isFinishPros = isFinishProsEarner,
                            ),
                        )
                        editingTaxForm = null
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingTaxForm = null }) { Text("Cancel") }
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
