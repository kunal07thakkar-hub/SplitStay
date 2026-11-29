
package com.splitstay.app.reservation.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.splitstay.app.reservation.data.ReservationRequest
import com.splitstay.app.reservation.data.StaySettings
import java.time.LocalDate
import java.time.format.DateTimeParseException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentReservationRequestScreen(
    request: ReservationRequest,
    viewModel: ReservationViewModel,
    onBack: () -> Unit
) {
    var moveIn by remember {
        mutableStateOf(LocalDate.now().plusDays(1).toString())
    }

    var selectedDuration by remember {
        mutableStateOf(3)
    }

    var staySettings by remember {
        mutableStateOf<StaySettings?>(null)
    }

    var settingsLoading by remember {
        mutableStateOf(true)
    }

    val state by viewModel.uiState.collectAsState()

    LaunchedEffect(request.propertyId) {
        settingsLoading = true

        viewModel.loadSettings(request.propertyId) { settings ->
            staySettings = settings

            val availableDurations = settings.offeredDurationsMonths
                .filter {
                    it in settings.minimumStayMonths..settings.maximumStayMonths
                }
                .distinct()
                .sorted()

            selectedDuration = availableDurations.firstOrNull()
                ?: settings.minimumStayMonths

            settingsLoading = false
        }
    }

    val parsedMoveInDate = try {
        LocalDate.parse(moveIn)
    } catch (_: DateTimeParseException) {
        null
    }

    val settings = staySettings

    val minimumStay = settings?.minimumStayMonths ?: 1
    val maximumStay = settings?.maximumStayMonths ?: 12

    val availableDurations = settings
        ?.offeredDurationsMonths
        ?.filter { it in minimumStay..maximumStay }
        ?.distinct()
        ?.sorted()
        ?: emptyList()

    val validMoveInDate = parsedMoveInDate != null &&
            !parsedMoveInDate.isBefore(LocalDate.now())

    val validDuration = selectedDuration in minimumStay..maximumStay &&
            availableDurations.contains(selectedDuration)

    val checkoutDate = if (validMoveInDate && validDuration) {
        parsedMoveInDate?.plusMonths(selectedDuration.toLong())
    } else {
        null
    }

    val canSubmit = !settingsLoading &&
            settings != null &&
            validMoveInDate &&
            validDuration &&
            checkoutDate != null &&
            !state.isSubmitting

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("Reserve your stay")
                },
                navigationIcon = {
                    OutlinedButton(
                        onClick = onBack
                    ) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {

            Text(
                text = request.propertyName,
                style = MaterialTheme.typography.titleLarge
            )

            Text(
                text = "Room ${request.roomNumber} • Bed ${request.bedNumber}",
                style = MaterialTheme.typography.bodyLarge
            )

            Text(
                text = "Monthly rent: ₹${request.monthlyRent.toInt()}",
                style = MaterialTheme.typography.titleMedium
            )

            OutlinedTextField(
                value = moveIn,
                onValueChange = {
                    moveIn = it
                },
                label = {
                    Text("Move-in date (YYYY-MM-DD)")
                },
                supportingText = {
                    Text("Enter a date from today onwards.")
                },
                isError = moveIn.isNotBlank() && !validMoveInDate,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (moveIn.isNotBlank() && !validMoveInDate) {
                Text(
                    text = "Enter a valid date that is not in the past.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Text(
                text = "Select your stay duration",
                style = MaterialTheme.typography.titleMedium
            )

            if (settingsLoading) {
                Text("Loading available stay durations...")
            } else if (settings == null) {
                Text(
                    text = "Unable to load this property's stay settings. Please go back and try again.",
                    color = MaterialTheme.colorScheme.error
                )
            } else if (availableDurations.isEmpty()) {
                Text(
                    text = "The owner has not configured any valid stay durations yet.",
                    color = MaterialTheme.colorScheme.error
                )
            } else {
                Text(
                    text = "Choose one of the durations offered by the property owner.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableDurations.chunked(3).forEach { rowDurations ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowDurations.forEach { months ->
                                if (selectedDuration == months) {
                                    Button(
                                        onClick = {
                                            selectedDuration = months
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("$months months")
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = {
                                            selectedDuration = months
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("$months months")
                                    }
                                }
                            }

                            repeat(3 - rowDurations.size) {
                                Column(
                                    modifier = Modifier.weight(1f)
                                ) {}
                            }
                        }
                    }
                }

                Text(
                    text = "Minimum stay: $minimumStay months • Maximum stay: $maximumStay months",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "Planned checkout: ${checkoutDate?.toString() ?: "Not available"}",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = "Your request will remain pending until the owner confirms it. A confirmed reservation protects the selected dates. The bed becomes available again from the day after checkout.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            state.error?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error
                )
            }

            state.message?.let { message ->
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Button(
                enabled = canSubmit,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    viewModel.createRequest(
                        request.copy(
                            moveInDate = moveIn,
                            stayDurationMonths = selectedDuration
                        )
                    )
                }
            ) {
                Text(
                    if (state.isSubmitting) {
                        "Submitting..."
                    } else {
                        "Send reservation request"
                    }
                )
            }
        }
    }
}
