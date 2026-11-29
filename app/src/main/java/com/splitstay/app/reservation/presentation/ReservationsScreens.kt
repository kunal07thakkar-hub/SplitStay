package com.splitstay.app.reservation.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splitstay.app.reservation.data.Reservation

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentReservationsScreen(
    viewModel: ReservationViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.observeStudentReservations()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My Reservations") },
                navigationIcon = {
                    OutlinedButton(onClick = onBack) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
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

            when {
                state.isLoading && state.reservations.isEmpty() -> {
                    Text("Loading reservations…")
                }

                state.reservations.isEmpty() -> {
                    Text("You have no reservation requests yet.")
                }

                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            state.reservations,
                            key = { it.id }
                        ) { item ->
                            ReservationCard(
                                item = item,
                                owner = false,
                                submitting = state.isSubmitting,
                                onConfirm = {},
                                onRejectOrCancel = {
                                    viewModel.cancel(item.id)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerReservationsScreen(
    viewModel: ReservationViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.observeOwnerReservations()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reservation Requests") },
                navigationIcon = {
                    OutlinedButton(onClick = onBack) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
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

            when {
                state.isLoading && state.reservations.isEmpty() -> {
                    Text("Loading reservation requests…")
                }

                state.reservations.isEmpty() -> {
                    Text("No reservation requests.")
                }

                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            state.reservations,
                            key = { it.id }
                        ) { item ->
                            ReservationCard(
                                item = item,
                                owner = true,
                                submitting = state.isSubmitting,
                                onConfirm = {
                                    viewModel.confirm(item.id)
                                },
                                onRejectOrCancel = {
                                    viewModel.reject(item.id)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReservationCard(
    item: Reservation,
    owner: Boolean,
    submitting: Boolean,
    onConfirm: () -> Unit,
    onRejectOrCancel: () -> Unit
) {
    val nextAvailableDate = runCatching {
        java.time.LocalDate.parse(item.plannedCheckoutDate)
            .plusDays(1)
            .toString()
    }.getOrDefault("Not available")

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                item.propertyName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Text("Room ${item.roomNumber} • Bed ${item.bedNumber}")
            Text("Move-in: ${item.moveInDate}")
            Text("Final checkout: ${item.plannedCheckoutDate}")

            if (item.status == "CONFIRMED") {
                Text("Expected available from: $nextAvailableDate")
            }

            Text(
                "Stay: ${item.stayDurationMonths} months • " +
                        "₹${item.monthlyRent.toInt()}/month"
            )

            Text(
                "Status: ${item.status}",
                fontWeight = FontWeight.SemiBold
            )

            if (owner) {
                Text("${item.studentName} • ${item.studentEmail}")
            }

            if (item.status == "PENDING") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (owner) {
                        Button(
                            onClick = onConfirm,
                            enabled = !submitting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Confirm")
                        }

                        OutlinedButton(
                            onClick = onRejectOrCancel,
                            enabled = !submitting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reject")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onRejectOrCancel,
                            enabled = !submitting,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Cancel request")
                        }
                    }
                }
            }
        }
    }
}