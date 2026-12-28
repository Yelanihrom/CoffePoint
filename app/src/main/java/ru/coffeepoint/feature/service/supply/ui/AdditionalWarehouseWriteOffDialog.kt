package ru.coffeepoint.feature.service.supply.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Card
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import ru.coffeepoint.feature.service.supply.model.combineWarehouseWriteOff
import ru.coffeepoint.feature.warehouse.model.WarehouseItemType
import ru.coffeepoint.shared.component.*

@Composable
fun AdditionalWarehouseWriteOffDialog(
    quantities: Map<String, Int>, available: Map<String, Int>, baseWriteOff: Map<String, Int>,
    onDismiss: () -> Unit, onApply: (Map<String, Int>) -> Unit
) {
    val types = WarehouseItemType.entries.filter { it != WarehouseItemType.Sugar }
    var inputs by remember { mutableStateOf(types.associate { it.code to (quantities[it.code] ?: 0).toString() }) }
    val parsed = inputs.mapValues { it.value.toIntOrNull()?.takeIf { number -> number >= 0 } }
    val validInput = parsed.values.all { it != null }
    val additional = parsed.mapValues { it.value ?: 0 }
    val total = combineWarehouseWriteOff(baseWriteOff, additional)
    val short = types.filter { type ->
        (additional[type.code] ?: 0) > 0 &&
            ((baseWriteOff[type.code] ?: 0).toLong() + additional.getValue(type.code) > (available[type.code] ?: 0))
    }.map { it.code }.toSet()
    AppDialog(
        wide = true,
        onDismissRequest = onDismiss,
        title = { Text("Дополнительное списание") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                types.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { type ->
                            val input = inputs.getValue(type.code)
                            val quantity = parsed[type.code]
                            val invalid = quantity == null || type.code in short
                            Card(Modifier.weight(1f).fillMaxHeight().testTag("additional-${type.code}"), shape = RoundedCornerShape(8.dp)) {
                                Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Image(painterResource(type.iconRes), contentDescription = null, modifier = Modifier.size(24.dp))
                                        Text(type.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    AppNumberStepper(input, { inputs = inputs + (type.code to it) },
                                        onMinus = { inputs = inputs + (type.code to (checkNotNull(quantity) - 1).toString()) },
                                        onPlus = { inputs = inputs + (type.code to (checkNotNull(quantity) + 1).toString()) },
                                        canDecrease = quantity != null && quantity > 0,
                                        canIncrease = quantity != null && quantity < Int.MAX_VALUE, isError = invalid)
                                    Text("Склад: ${available[type.code] ?: 0}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                if (!validInput || total == null) Text("Введите допустимое количество", color = MaterialTheme.colorScheme.error)
                if (short.isNotEmpty()) Text("Не хватает остатков на складе", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { AppDialogButton("Применить", { onApply(additional.filterValues { it > 0 }) },
            enabled = validInput && total != null && short.isEmpty()) },
        dismissButton = { AppDialogButton("Отменить", onDismiss, style = DialogButtonStyle.Secondary) }
    )
}
