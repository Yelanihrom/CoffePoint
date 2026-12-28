package ru.coffeepoint.feature.station.component

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ru.coffeepoint.shared.component.*

@Composable
fun StationCommentDialog(
    stationId: Int, initialValue: String, enabled: Boolean = true, error: String? = null,
    onDismiss: () -> Unit, onSave: (String) -> Unit
) {
    var text by rememberSaveable(stationId) { mutableStateOf(initialValue) }
    AppDialog(
        onDismissRequest = { if (enabled) onDismiss() },
        title = { Text("Заметка для снабженца") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = text, onValueChange = { text = it }, enabled = enabled,
                    label = { Text("Заметка для снабженца") }, minLines = 3, maxLines = 6,
                    modifier = Modifier.fillMaxWidth().testTag("station-comment-input"))
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { AppDialogButton("Сохранить", { onSave(text) }, enabled = enabled) },
        dismissButton = { AppDialogButton("Отменить", onDismiss, enabled = enabled, style = DialogButtonStyle.Secondary) }
    )
}
