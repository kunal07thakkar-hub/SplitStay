
package com.splitstay.app.booking.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splitstay.app.booking.data.Booking
import com.splitstay.app.booking.data.MoveOutRequestStatus
import com.splitstay.app.booking.data.ExtensionRequestStatus
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerBookingRequestsScreen(
    viewModel: BookingViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.observeOwnerBookings()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Booking Requests") },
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
                text = "Manage student bookings, move-outs and stay extensions.",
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
                        text = "No booking requests found yet.",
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
                            OwnerBookingCard(
                                booking = booking,
                                isSubmitting = state.isSubmitting,
                                onApprove = {
                                    viewModel.approveBooking(booking.id)
                                },
                                onReject = {
                                    viewModel.rejectBooking(booking.id)
                                },
                                onApproveMoveOut = {
                                    viewModel.approveMoveOutRequest(booking.id)
                                },
                                onRejectMoveOut = {
                                    viewModel.rejectMoveOutRequest(booking.id)
                                },
                                onApproveExtension = {
                                    viewModel.approveExtensionRequest(booking.id)
                                },
                                onRejectExtension = {
                                    viewModel.rejectExtensionRequest(booking.id)
                                },
                                onConfirmVacated = {
                                    viewModel.confirmStudentVacated(
                                        bookingId = booking.id,
                                        actualVacatedDate = LocalDate.now().toString()
                                    )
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
private fun OwnerBookingCard(
    booking: Booking,
    isSubmitting: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onApproveMoveOut: () -> Unit,
    onRejectMoveOut: () -> Unit,
    onApproveExtension: () -> Unit,
    onRejectExtension: () -> Unit,
    onConfirmVacated: () -> Unit
) {
    val isPending = booking.status == "PENDING"
    val hasPendingMoveOut =
        booking.moveOutRequestStatus == MoveOutRequestStatus.PENDING.name
    val hasPendingExtension =
        booking.extensionRequestStatus == ExtensionRequestStatus.PENDING.name

    val approvedMoveOutDate = runCatching {
        LocalDate.parse(booking.approvedMoveOutDate)
    }.getOrNull()

    val canConfirmEarlyVacancy =
        booking.status == "APPROVED" &&
                booking.actualVacatedDate.isBlank() &&
                booking.moveOutRequestStatus == MoveOutRequestStatus.APPROVED.name &&
                approvedMoveOutDate != null &&
                !LocalDate.now().isAfter(approvedMoveOutDate)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = booking.studentName.ifBlank { "Student" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = booking.status,
                    color = when (booking.status) {
                        "APPROVED" -> MaterialTheme.colorScheme.primary
                        "REJECTED" -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.tertiary
                    },
                    fontWeight = FontWeight.Bold
                )
            }

            Text("Email: ${booking.studentEmail}")
            Text("Mobile: ${booking.studentPhone}")
            Text("Property: ${booking.propertyName}")
            Text("Room: ${booking.roomNumber}")
            Text("Bed: ${booking.bedNumber}")
            Text("Monthly rent: ₹${booking.monthlyRent.toInt()}")
            Text("Move-in date: ${booking.moveInDate.ifBlank { "Not recorded" }}")

            if (isPending) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onApprove,
                        enabled = !isSubmitting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Approve")
                    }

                    OutlinedButton(
                        onClick = onReject,
                        enabled = !isSubmitting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Reject")
                    }
                }
            }

            if (booking.status == "APPROVED") {
                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    "Move-out request: ${booking.moveOutRequestStatus}",
                    fontWeight = FontWeight.Bold
                )

                if (booking.requestedMoveOutDate.isNotBlank()) {
                    Text("Requested move-out date: ${booking.requestedMoveOutDate}")
                }

                if (booking.approvedMoveOutDate.isNotBlank()) {
                    Text("Approved move-out date: ${booking.approvedMoveOutDate}")
                    Text(
                        "Bed expected to be available from: " +
                                booking.bedAvailableFrom.ifBlank {
                                    runCatching {
                                        LocalDate.parse(booking.approvedMoveOutDate)
                                            .plusDays(1)
                                            .toString()
                                    }.getOrDefault("Not set")
                                }
                    )
                }

                if (hasPendingMoveOut) {
                    Text(
                        "The student is waiting for your move-out decision.",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = onApproveMoveOut,
                            enabled = !isSubmitting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Approve Move-out")
                        }

                        OutlinedButton(
                            onClick = onRejectMoveOut,
                            enabled = !isSubmitting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reject")
                        }
                    }
                }

                if (booking.moveOutRequestStatus == MoveOutRequestStatus.APPROVED.name) {
                    Text(
                        "Extension request: ${booking.extensionRequestStatus}",
                        fontWeight = FontWeight.SemiBold
                    )

                    if (booking.requestedExtensionMoveOutDate.isNotBlank()) {
                        Text(
                            "Proposed extended move-out date: " +
                                    booking.requestedExtensionMoveOutDate
                        )
                    }

                    if (booking.requestedExtensionDays > 0) {
                        Text(
                            "Additional days requested: ${booking.requestedExtensionDays}"
                        )
                    }

                    if (hasPendingExtension) {
                        Text(
                            "The student has requested an extension. " +
                                    "The current approved move-out date remains unchanged " +
                                    "until you approve this request.",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = onApproveExtension,
                                enabled = !isSubmitting,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Approve Extension")
                            }

                            OutlinedButton(
                                onClick = onRejectExtension,
                                enabled = !isSubmitting,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Reject")
                            }
                        }
                    }

                    if (booking.extensionRequestStatus ==
                        ExtensionRequestStatus.APPROVED.name
                    ) {
                        Text(
                            "Extension approved. New move-out date: " +
                                    booking.approvedMoveOutDate,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (booking.extensionRequestStatus ==
                        ExtensionRequestStatus.REJECTED.name
                    ) {
                        Text(
                            "The latest extension request was rejected. " +
                                    "The previous approved move-out date is unchanged.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (booking.actualVacatedDate.isNotBlank()) {
                    Text(
                        "Early vacancy confirmed on: ${booking.actualVacatedDate}",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Bed availability date: ${booking.bedAvailableFrom}"
                    )
                } else if (canConfirmEarlyVacancy) {
                    OutlinedButton(
                        onClick = onConfirmVacated,
                        enabled = !isSubmitting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Confirm Student Vacated Today")
                    }
                    Text(
                        "Use this only after the student has actually vacated. " +
                                "The bed becomes available the next calendar day.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
