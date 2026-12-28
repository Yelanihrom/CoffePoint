package ru.coffeepoint.feature.station.component

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.coffeepoint.feature.station.model.VisitTimeWindow
import ru.coffeepoint.feature.station.model.visitDayNumbers
import ru.coffeepoint.shared.component.AppTimePickerDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisitHoursEditor(
    visitDays: String, visitTimeFrom: String, visitTimeTo: String,
    overrides: Map<Int, VisitTimeWindow>,
    onDayToggled: (Int) -> Unit,
    onTimeFromChanged: (String) -> Unit, onTimeToChanged: (String) -> Unit,
    onDayTimeChanged: (Int, String, String) -> Unit, onResetDayTime: (Int) -> Unit,
    enabled: Boolean = true
) {
    var editing by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    val defaults = VisitTimeWindow(visitTimeFrom, visitTimeTo)
    val active = visitDayNumbers(visitDays)
    editing?.let { (day, from) ->
        val window = overrides[day] ?: defaults
        AppTimePickerDialog(
            value = if (from) window.from else window.to,
            onDismiss = { editing = null },
            onSave = { value ->
                if (enabled) {
                    if (day == 0) {
                        if (from) onTimeFromChanged(value) else onTimeToChanged(value)
                    } else onDayTimeChanged(day, if (from) value else window.from, if (from) window.to else value)
                }
                editing = null
            }
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Часы посещения", style = MaterialTheme.typography.titleMedium)
        Text("Время по умолчанию", style = MaterialTheme.typography.bodyMedium)
        VisitHoursPair(defaults, enabled, "default", { editing = 0 to true }, { editing = 0 to false })
        (1..7).forEach { day ->
            val title = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")[day - 1]
            BoxWithConstraints(Modifier.fillMaxWidth().testTag("visit-day-$day")) {
                val stacked = maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f
                val timeFields: @Composable (Modifier) -> Unit = { modifier ->
                    VisitHoursPair(overrides[day] ?: defaults, enabled, "day-$day",
                        { editing = day to true }, { editing = day to false }, modifier = modifier, compact = true,
                        dayTitle = title)
                }
                val reset: @Composable () -> Unit = {
                    Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                        if (day in overrides) {
                            TooltipBox(
                                positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                                tooltip = { PlainTooltip { Text("Вернуть общее время") } },
                                state = rememberTooltipState()
                            ) {
                                IconButton(onClick = { onResetDayTime(day) }, enabled = enabled) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Общее время: $title")
                                }
                            }
                        }
                    }
                }
                Column {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(day in active, { onDayToggled(day) }, enabled = enabled)
                        Text(title, Modifier.width(28.dp), style = MaterialTheme.typography.bodyMedium)
                        when {
                            day !in active -> Text("Недоступно", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            stacked -> Spacer(Modifier.weight(1f))
                            else -> timeFields(Modifier.weight(1f))
                        }
                        reset()
                    }
                    if (day in active && stacked) timeFields(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun VisitHoursPair(
    window: VisitTimeWindow, enabled: Boolean, tag: String, onFrom: () -> Unit, onTo: () -> Unit,
    modifier: Modifier = Modifier, compact: Boolean = false, dayTitle: String = ""
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
        listOf(Triple("С", window.from, onFrom), Triple("До", window.to, onTo)).forEachIndexed { index, (label, time, click) ->
            OutlinedButton(onClick = click, enabled = enabled,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("visit-$tag-$index")
                    .semantics { contentDescription = "$dayTitle $label $time".trim() },
                contentPadding = PaddingValues(horizontal = if (compact) 4.dp else 8.dp)) {
                if (!compact) {
                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (compact) time else "$label $time", maxLines = 1, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
