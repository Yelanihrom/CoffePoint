package ru.coffeepoint.feature.service.component

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import ru.coffeepoint.shared.component.AppDialog
import ru.coffeepoint.shared.component.AppDialogButton

@Composable
fun ServiceKeyReminderDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Напоминание о ключе") },
        text = { Text("Убрать ключ от аппарата в тумбу") },
        confirmButton = { AppDialogButton("Подтвердить", onClick = onConfirm) }
    )
}
