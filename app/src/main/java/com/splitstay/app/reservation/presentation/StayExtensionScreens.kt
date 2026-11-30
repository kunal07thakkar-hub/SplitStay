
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
import com.splitstay.app.reservation.data.Reservation
import com.splitstay.app.reservation.data.StayExtension
import java.time.LocalDate
import java.time.format.DateTimeParseException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentStayExtensionScreen(
    reservation: Reservation,
    viewModel: ReservationViewModel,
    onBack: () -> Unit
) {
    var checkoutDate by remember(reservation.id) {
        mutableStateOf(
            LocalDate.parse(reservation.plannedCheckoutDate)
                .plusDays(7)
                .toString()
        )
    }

    var additionalRent by remember {
        mutableStateOf("")
    }

    val state by viewModel.uiState.collectAsState()

    val parsedCheckout = try {
        LocalDate.parse(checkoutDate)
    } catch (_: DateTimeParseException) {
        null
    }

    val originalCheckout = try {
        LocalDate.parse(reservation.plannedCheckoutDate)
    } catch (_: DateTimeParseException) {
        null
    }

    val rent = additionalRent.toDoubleOrNull()

    val validInput = parsedCheckout != null &&
            originalCheckout != null &&
            parsedCheckout.isAfter(originalCheckout) &&
            rent != null &&
            rent >= 0.0 &&
            !state.isSubmitting

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Request stay extension") },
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
                "Current checkout: ${reservation.plannedCheckoutDate}",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                "Property: ${reservation.propertyName}"
            )

            Text(
                "Room ${reservation.roomNumber} • Bed ${reservation.bedNumber}"
            )

            OutlinedTextField(
                value = checkoutDate,
                onValueChange = { checkoutDate = it },
                label = {
                    Text("Requested checkout (YYYY-MM-DD)")
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            OutlinedTextField(
                value = additionalRent,
                onValueChange = {
                    additionalRent = it.filter { ch ->
                        ch.isDigit() || ch == '.'
                    }
                },
                label = {
                    Text("Additional rent (₹)")
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Text(
                "Your current checkout date will remain unchanged until the owner approves this request.",
                style = MaterialTheme.typography.bodySmall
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
                onClick = {
                    viewModel.requestExtension(
                        reservationId = reservation.id,
                        requestedCheckoutDate = checkoutDate,
                        additionalRent = rent ?: 0.0
                    )
                },
                enabled = validInput,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (state.isSubmitting) {
                        "Submitting..."
                    } else {
                        "Send extension request"
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentStayExtensionsScreen(
    viewModel: ReservationViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.observeStudentExtensions()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My extension requests") },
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
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            if (state.extensions.isEmpty() && !state.isLoading) {
                Text("You have no extension requests.")
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.extensions, key = { it.id }) {
                    ExtensionCard(
                        extension = it,
                        ownerView = false,
                        submitting = state.isSubmitting,
                        onApprove = {},
                        onReject = {}
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerStayExtensionsScreen(
    viewModel: ReservationViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.observeOwnerExtensions()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Stay extension requests") },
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
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            state.message?.let {
                Text(it, color = MaterialTheme.colorScheme.primary)
            }

            if (state.extensions.isEmpty() && !state.isLoading) {
                Text("No extension requests.")
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.extensions, key = { it.id }) {
                    ExtensionCard(
                        extension = it,
                        ownerView = true,
                        submitting = state.isSubmitting,
                        onApprove = {
                            viewModel.approveExtension(it.id)
                        },
                        onReject = {
                            viewModel.rejectExtension(it.id)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExtensionCard(
    extension: StayExtension,
    ownerView: Boolean,
    submitting: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Current checkout: ${extension.currentCheckoutDate}"
            )

            Text(
                "Requested checkout: ${extension.requestedCheckoutDate}"
            )

            Text(
                "Additional rent: ₹${extension.additionalRent}"
            )

            if (ownerView) {
                Text("Student ID: ${extension.studentId}")
            }

            Text(
                "Status: ${extension.status}",
                style = MaterialTheme.typography.titleSmall
            )

            if (ownerView && extension.status == "PENDING") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onApprove,
                        enabled = !submitting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Approve")
                    }

                    OutlinedButton(
                        onClick = onReject,
                        enabled = !submitting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Reject")
                    }
                }
            }
        }
    }
}
