package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.ZoneAndDetoxEngine
import com.example.domain.model.BlockRule
import com.example.domain.model.InstalledAppInfo
import com.example.domain.model.RuleType
import com.example.ui.UiState
import com.example.ui.components.InstalledAppPickerSheet
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

@Composable
fun RulesScreen(
    rulesState: UiState<List<BlockRule>>,
    installedApps: List<InstalledAppInfo>,
    prefilledApp: InstalledAppInfo?,
    onClearPrefilledApp: () -> Unit,
    onSaveRule: (BlockRule) -> Unit,
    onToggleRule: (String, Boolean) -> Unit,
    onDeleteRule: (String) -> Unit
) {
    val rules = (rulesState as? UiState.Success)?.data.orEmpty()
    var showCreateDialog by remember(prefilledApp) { mutableStateOf(prefilledApp != null) }
    var selectedFilter by remember { mutableStateOf<RuleType?>(null) }

    val displayedRules = remember(rules, selectedFilter) {
        if (selectedFilter == null) rules
        else rules.filter { it.ruleType == selectedFilter!!.name }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                modifier = Modifier.testTag("add_rule_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add blocking rule")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                ) {
                    Text("Rules & Detox", style = MaterialTheme.typography.displayMedium)
                    Text(
                        "Schedules, custom daily limits, and gradual reduction plans enforced in real time.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedFilter == null,
                        onClick = { selectedFilter = null },
                        label = { Text("All (${rules.size})") }
                    )
                    RuleType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedFilter == type,
                            onClick = { selectedFilter = type },
                            label = { Text(type.label) }
                        )
                    }
                }
            }

            if (displayedRules.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 680.dp),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("No rules configured yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Create a Daily Limit, Scheduled Block (like Sleep 10 PM – 7 AM), or Gradual Detox plan for any installed app.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { showCreateDialog = true },
                                modifier = Modifier.testTag("empty_create_rule_button")
                            ) {
                                Text("Create First Rule")
                            }
                        }
                    }
                }
            } else {
                items(displayedRules, key = { it.id }) { rule ->
                    RuleCard(
                        rule = rule,
                        onToggle = { enabled -> onToggleRule(rule.id, enabled) },
                        onDelete = { onDeleteRule(rule.id) }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateRuleDialog(
            installedApps = installedApps,
            initialApp = prefilledApp,
            onDismiss = {
                showCreateDialog = false
                onClearPrefilledApp()
            },
            onSave = { newRule ->
                onSaveRule(newRule)
                showCreateDialog = false
                onClearPrefilledApp()
            }
        )
    }
}

@Composable
private fun RuleCard(
    rule: BlockRule,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val type = RuleType.safeValueOf(rule.ruleType)
    val createdMs = rule.createdAt?.toDate()?.time ?: System.currentTimeMillis()
    val daysSince = TimeUnit.MILLISECONDS.toDays((System.currentTimeMillis() - createdMs).coerceAtLeast(0L)).toInt()

    val summary = when (type) {
        RuleType.DAILY_LIMIT -> "Daily cap: ${rule.dailyLimitMinutes} min/day"
        RuleType.SCHEDULE -> "Blocked ${ZoneAndDetoxEngine.formatTimeMinutes(rule.startTimeMinutes)} – ${ZoneAndDetoxEngine.formatTimeMinutes(rule.endTimeMinutes)}"
        RuleType.GRADUAL_REDUCTION -> {
            val todayCap = ZoneAndDetoxEngine.computeEffectiveGradualLimit(rule, daysSince)
            "Today's detox cap: ${todayCap}m (step -${rule.reductionStepMinutes}m/day → ${rule.reductionTargetMinutes}m)"
        }
    }

    val icon = when (type) {
        RuleType.DAILY_LIMIT -> Icons.Rounded.Timer
        RuleType.SCHEDULE -> Icons.Rounded.Schedule
        RuleType.GRADUAL_REDUCTION -> Icons.Rounded.TrendingDown
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .testTag("rule_card_${rule.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(42.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(9.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(rule.appName, style = MaterialTheme.typography.titleMedium)
                Text(
                    summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = rule.ruleEnabled,
                onCheckedChange = onToggle,
                modifier = Modifier.testTag("toggle_rule_${rule.id}")
            )
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_rule_${rule.id}")
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete rule")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateRuleDialog(
    installedApps: List<InstalledAppInfo>,
    initialApp: InstalledAppInfo?,
    onDismiss: () -> Unit,
    onSave: (BlockRule) -> Unit
) {
    var selectedApp by remember(initialApp) { mutableStateOf(initialApp ?: installedApps.firstOrNull()) }
    var showAppPicker by remember { mutableStateOf(false) }
    var ruleType by remember { mutableStateOf(RuleType.DAILY_LIMIT) }
    var dailyLimit by remember { mutableIntStateOf(30) }
    var startHour by remember { mutableIntStateOf(22) }
    var endHour by remember { mutableIntStateOf(7) }
    var reductionStart by remember { mutableIntStateOf(60) }
    var reductionTarget by remember { mutableIntStateOf(20) }
    var reductionStep by remember { mutableIntStateOf(5) }
    var selectedDays by remember { mutableStateOf(setOf(1, 2, 3, 4, 5, 6, 7)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Protection Rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { showAppPicker = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rule_pick_app_button")
                ) {
                    Text(selectedApp?.appName ?: "Choose Installed App")
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RuleType.entries.forEach { t ->
                        FilterChip(
                            selected = ruleType == t,
                            onClick = { ruleType = t },
                            label = { Text(t.label) },
                            modifier = Modifier.testTag("rule_type_${t.name}")
                        )
                    }
                }

                when (ruleType) {
                    RuleType.DAILY_LIMIT -> {
                        Text("Daily Limit: $dailyLimit minutes", style = MaterialTheme.typography.titleMedium)
                        Slider(
                            value = dailyLimit.toFloat(),
                            onValueChange = { dailyLimit = it.roundToInt() },
                            valueRange = 5f..180f
                        )
                    }
                    RuleType.SCHEDULE -> {
                        Text(
                            "Window: ${ZoneAndDetoxEngine.formatTimeMinutes(startHour * 60)} – ${ZoneAndDetoxEngine.formatTimeMinutes(endHour * 60)}",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text("Start Hour ($startHour:00)", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = startHour.toFloat(),
                            onValueChange = { startHour = it.roundToInt() },
                            valueRange = 0f..23f
                        )
                        Text("End Hour ($endHour:00)", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = endHour.toFloat(),
                            onValueChange = { endHour = it.roundToInt() },
                            valueRange = 0f..23f
                        )
                        val dayNames = listOf(1 to "M", 2 to "T", 3 to "W", 4 to "T", 5 to "F", 6 to "S", 7 to "S")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            dayNames.forEach { (d, label) ->
                                FilterChip(
                                    selected = d in selectedDays,
                                    onClick = {
                                        selectedDays = if (d in selectedDays && selectedDays.size > 1) selectedDays - d
                                        else selectedDays + d
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                    RuleType.GRADUAL_REDUCTION -> {
                        Text("Start: ${reductionStart}m -> Goal: ${reductionTarget}m (-${reductionStep}m/day)", style = MaterialTheme.typography.bodyMedium)
                        Text("Starting Daily Cap (${reductionStart}m)", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = reductionStart.toFloat(),
                            onValueChange = {
                                reductionStart = it.roundToInt()
                                if (reductionTarget >= reductionStart) reductionTarget = (reductionStart - 5).coerceAtLeast(5)
                            },
                            valueRange = 20f..180f
                        )
                        Text("Target Cap (${reductionTarget}m)", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = reductionTarget.toFloat(),
                            onValueChange = { reductionTarget = it.roundToInt().coerceAtMost(reductionStart) },
                            valueRange = 5f..120f
                        )
                        Text("Daily Reduction (-${reductionStep}m)", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = reductionStep.toFloat(),
                            onValueChange = { reductionStep = it.roundToInt() },
                            valueRange = 2f..20f
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedApp != null,
                onClick = {
                    val app = selectedApp ?: return@Button
                    onSave(
                        BlockRule(
                            packageName = app.packageName,
                            appName = app.appName,
                            ruleType = ruleType.name,
                            startTimeMinutes = startHour * 60,
                            endTimeMinutes = endHour * 60,
                            dailyLimitMinutes = dailyLimit,
                            reductionStartMinutes = reductionStart,
                            reductionTargetMinutes = reductionTarget,
                            reductionStepMinutes = reductionStep,
                            daysOfWeek = selectedDays.sorted(),
                            ruleEnabled = true
                        )
                    )
                },
                modifier = Modifier.testTag("save_rule_confirm_button")
            ) {
                Text("Save Rule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showAppPicker) {
        InstalledAppPickerSheet(
            apps = installedApps,
            selectedPackages = selectedApp?.let { setOf(it.packageName) } ?: emptySet(),
            multiSelect = false,
            title = "Choose Target App",
            onTogglePackage = { selectedApp = it },
            onDismiss = { showAppPicker = false }
        )
    }
}
