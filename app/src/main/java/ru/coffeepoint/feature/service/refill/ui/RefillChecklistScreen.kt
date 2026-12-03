package ru.coffeepoint.feature.service.refill.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.coffeepoint.feature.service.component.ChecklistRow
import ru.coffeepoint.feature.service.component.ServiceKeyReminderDialog
import ru.coffeepoint.feature.service.refill.presentation.RefillChecklistViewModel
import ru.coffeepoint.feature.camera.model.PhotoType
import androidx.compose.runtime.LaunchedEffect
import ru.coffeepoint.feature.service.presentation.ServiceStationViewModel
import ru.coffeepoint.shared.component.BottomActionBar
import ru.coffeepoint.shared.component.SyncSendingErrorDialog
import ru.coffeepoint.shared.component.SyncSendingOverlay
import ru.coffeepoint.shared.component.savedLocallySyncMessage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefillChecklistScreen(
    stationId: Int,
    onBack: () -> Unit,
    onFinish: () -> Unit,
    onOpenCamera: (PhotoType) -> Unit,
    photoResult: Pair<String, String>?
) {

    val stationViewModel: ServiceStationViewModel = viewModel()

    stationViewModel.loadStation(stationId)

    val station = stationViewModel.station ?: return

    val viewModel: RefillChecklistViewModel = viewModel()

    val checklist by viewModel::checklist
    var showKeyReminder by rememberSaveable(stationId) { mutableStateOf(false) }

    if (showKeyReminder) {
        ServiceKeyReminderDialog(
            onDismiss = { showKeyReminder = false },
            onConfirm = {
                showKeyReminder = false
                viewModel.finishService(stationId, onFinish)
            }
        )
    }

    if (viewModel.isSaving) {
        SyncSendingOverlay()
    }

    if (viewModel.showSyncError) {
        SyncSendingErrorDialog(
            message = savedLocallySyncMessage(viewModel.syncErrorMessage),
            dismissText = "\u0413\u043e\u0442\u043e\u0432\u043e",
            retryText = "Повторить",
            onDismiss = {
                viewModel.dismissSyncError()
                onFinish()
            },
            onRetry = {
                viewModel.retrySync(stationId) {
                    onFinish()
                }
            }
        )
    }

    LaunchedEffect(photoResult) {

        photoResult ?: return@LaunchedEffect

        val type = when (photoResult.second) {

            "MACHINE" -> PhotoType.MACHINE

            else -> PhotoType.OVERVIEW

        }

        viewModel.setPhoto(
            stationId = stationId,
            photoType = type,
            path = photoResult.first
        )

    }
    Scaffold(

        topBar = {

            TopAppBar(

                title = {

                    Text("Шаг 2 из 2")

                },

                navigationIcon = {

                    IconButton(
                        onClick = onBack
                    ) {

                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null
                        )

                    }

                }

            )

        },
        bottomBar = {
            BottomActionBar(
                text = "Завершить обслуживание",
                enabled = !viewModel.isSaving && viewModel.canFinish(),
                onClick = {
                    showKeyReminder = true
                }
            )
        }

    ) { padding ->

        Column(

            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),

            verticalArrangement = Arrangement.spacedBy(16.dp)

        ) {

            Text(
                text = station.station.name
            )

            Card {

                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {

                    Text(
                        "Чек-лист",
                        fontWeight = FontWeight.Bold
                    )

                    checklist.forEachIndexed { index, item ->

                        ChecklistRow(

                            checked = item.checked,

                            title = item.title,

                            hint = item.description,

                            onCheckedChange = {

                                viewModel.toggleChecklist(
                                    index,
                                    it
                                )

                            }

                        )

                    }

                }

            }

        }

    }

}
