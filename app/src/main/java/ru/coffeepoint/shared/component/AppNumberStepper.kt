package ru.coffeepoint.shared.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun AppNumberStepper(
    value: String,
    onValueChange: (String) -> Unit,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    canDecrease: Boolean,
    canIncrease: Boolean,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    enabled: Boolean = true,
    allowSigned: Boolean = false
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center) {
        CounterButton("-", onMinus, enabled = enabled && canDecrease)
        AppNumberInput(value, onValueChange,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            isError = isError, enabled = enabled, allowSigned = allowSigned)
        CounterButton("+", onPlus, enabled = enabled && canIncrease)
    }
}
