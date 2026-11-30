package com.splitstay.app.booking.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splitstay.app.booking.data.Booking
import com.splitstay.app.booking.data.formatBookingDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentBookingsScreen(
    viewModel: BookingViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    var bookingToCancel by remember {
        mutableStateOf<Booking?>(null)
    }

    LaunchedEffect(Unit) {
        viewModel.observeStudentBookings()
    }

    if (bookingToCancel != null) {
        AlertDialog(
            onDismissRequest = {
                if (!state.isSubmitting) {
                    bookingToCancel = null
                }
            },
            title = {
                Text("Cancel booking?")
            },
            text = {
                Text(
                    "Are you sure you want to cancel this booking request? " +
                            "The reserved bed will become available again."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !state.isSubmitting,
                    onClick = {
                        bookingToCancel?.let { booking ->
                            viewModel.cancelBooking(booking.id)
                        }
                        bookingToCancel = null
                    }
                ) {
                    Text("Yes, cancel")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !state.isSubmitting,
                    onClick = {
                        bookingToCancel = null
                    }
                ) {
                    Text("Keep booking")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("My Bookings")
                },
                navigationIcon = {
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Text("Back")
                    }
                }
            )
        }
    ) { paddingValues ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
        ) {
            Text(
                text = "Your booking requests and their latest status",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            state.message?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            state.error?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            when {
                state.isLoading && state.bookings.isEmpty() -> {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(24.dp)
                    )
                }

                state.bookings.isEmpty() -> {
                    Text(
                        text = "You haven't made any booking requests yet.",
                        modifier = Modifier.padding(top = 24.dp),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(
                            items = state.bookings,
                            key = { it.id }
                        ) { booking ->
                            StudentBookingCard(
                                booking = booking,
                                isSubmitting = state.isSubmitting,
                                onCancelClick = {
                                    bookingToCancel = booking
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
private fun StudentBookingCard(
    booking: Booking,
    isSubmitting: Boolean,
    onCancelClick: () -> Unit
) {
    val statusColor = when (booking.status) {
        "APPROVED" -> MaterialTheme.colorScheme.primary
        "REJECTED" -> MaterialTheme.colorScheme.error
        "CANCELLED" -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.tertiary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = 2.dp
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = booking.propertyName.ifBlank {
                    "Property booking"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = booking.status,
                color = statusColor,
                fontWeight = FontWeight.Bold
            )

            Text("Room: ${booking.roomNumber}")
            Text("Bed: ${booking.bedNumber}")

            if (booking.moveInDate.isNotBlank()) {
                Text("Move-in: ${formatBookingDate(booking.moveInDate)}")
            }

            if (booking.moveOutDate.isNotBlank()) {
                Text("Move-out: ${formatBookingDate(booking.moveOutDate)}")
            }

            Text(
                text = "Monthly rent: ₹${booking.monthlyRent.toInt()}",
                fontWeight = FontWeight.SemiBold
            )

            Text(
                text = when (booking.status) {
                    "APPROVED" ->
                        "Your booking has been approved."

                    "REJECTED" ->
                        "This booking request was rejected."

                    "CANCELLED" ->
                        "You cancelled this booking request. The bed is available again."

                    else ->
                        "Waiting for the property owner to respond."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )

            if (booking.status == "PENDING") {
                Button(
                    onClick = onCancelClick,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (isSubmitting) {
                            "Please wait..."
                        } else {
                            "Cancel Booking"
                        }
                    )
                }
            }
        }
    }
}