package com.splitstay.app.reservation.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.splitstay.app.reservation.data.ReservationRequest
import java.time.LocalDate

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

    var duration by remember {
        mutableStateOf("3")
    }

    val state by viewModel.uiState.collectAsState()

    val checkout = runCatching {
        LocalDate.parse(moveIn)
            .plusMonths((duration.toIntOrNull() ?: 0).toLong())
            .toString()
    }.getOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reserve your stay") },
                navigationIcon = {
                    OutlinedButton(onClick = onBack) {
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            Text(
                request.propertyName,
                style = MaterialTheme.typography.titleLarge
            )

            Text("Room ${request.roomNumber} • Bed ${request.bedNumber}")

            Text("Monthly rent: ₹${request.monthlyRent.toInt()}")

            OutlinedTextField(
                value = moveIn,
                onValueChange = { moveIn = it },
                label = { Text("Move-in date (YYYY-MM-DD)") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = duration,
                onValueChange = {
                    duration = it.filter(Char::isDigit)
                },
                label = { Text("Stay duration (months)") },
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                "Planned checkout: ${
                    checkout ?: "Enter a valid date and duration"
                }"
            )

            Text(
                "A one-day cleaning buffer is added after checkout. " +
                        "This is a request only; the bed is protected only " +
                        "after the owner confirms it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            state.error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error
                )
            }

            state.message?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Button(
                enabled = !state.isSubmitting && checkout != null,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    viewModel.createRequest(
                        request.copy(
                            moveInDate = moveIn,
                            stayDurationMonths =
                                duration.toIntOrNull() ?: 0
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