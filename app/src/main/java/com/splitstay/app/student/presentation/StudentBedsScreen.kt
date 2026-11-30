package com.splitstay.app.student.presentation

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splitstay.app.room.data.Bed
import com.splitstay.app.room.data.BedStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentBedsScreen(
    propertyId: String,
    roomId: String,
    roomNumber: String,
    beds: List<Bed>,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    isSubmittingBooking: Boolean,
    bookingMessage: String?,
    bookingError: String?,
    onRequestBooking: (String, String, String) -> Unit,
    onClearBookingMessages: () -> Unit
) {
    var selectedBed by remember { mutableStateOf<Bed?>(null) }
    var datePickerStep by remember { mutableIntStateOf(0) }
    var moveInDate by remember { mutableStateOf<LocalDate?>(null) }
    var dateSelectionError by remember { mutableStateOf<String?>(null) }

    val today = remember { LocalDate.now() }

    if (selectedBed != null && datePickerStep in 1..2) {
        val bed = selectedBed!!

        key(datePickerStep) {
            val initialDate = if (datePickerStep == 1) {
                today
            } else {
                (moveInDate ?: today).plusDays(1)
            }

            val datePickerState = rememberDatePickerState(
                initialSelectedDateMillis = initialDate
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant()
                    .toEpochMilli()
            )

            DatePickerDialog(
                onDismissRequest = {
                    if (!isSubmittingBooking) {
                        datePickerStep = 0
                        selectedBed = null
                        dateSelectionError = null
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = !isSubmittingBooking &&
                                datePickerState.selectedDateMillis != null,
                        onClick = {
                            val selectedMillis =
                                datePickerState.selectedDateMillis

                            if (selectedMillis != null) {
                                val selectedDate = Instant
                                    .ofEpochMilli(selectedMillis)
                                    .atZone(ZoneOffset.UTC)
                                    .toLocalDate()

                                if (datePickerStep == 1) {
                                    if (selectedDate.isBefore(today)) {
                                        dateSelectionError =
                                            "Move-in date cannot be in the past."
                                    } else {
                                        moveInDate = selectedDate
                                        dateSelectionError = null
                                        datePickerStep = 2
                                    }
                                } else {
                                    val startDate = moveInDate

                                    if (
                                        startDate == null ||
                                        !selectedDate.isAfter(startDate)
                                    ) {
                                        dateSelectionError =
                                            "Move-out date must be after move-in date."
                                    } else {
                                        onRequestBooking(
                                            bed.id,
                                            startDate.toString(),
                                            selectedDate.toString()
                                        )

                                        datePickerStep = 0
                                        selectedBed = null
                                        dateSelectionError = null
                                    }
                                }
                            }
                        }
                    ) {
                        Text(
                            if (datePickerStep == 1) {
                                "Next"
                            } else {
                                "Submit request"
                            }
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isSubmittingBooking,
                        onClick = {
                            if (datePickerStep == 2) {
                                datePickerStep = 1
                                dateSelectionError = null
                            } else {
                                datePickerStep = 0
                                selectedBed = null
                            }
                        }
                    ) {
                        Text(
                            if (datePickerStep == 2) {
                                "Back"
                            } else {
                                "Cancel"
                            }
                        )
                    }
                }
            ) {
                Column {
                    Text(
                        text = if (datePickerStep == 1) {
                            "Choose your move-in date"
                        } else {
                            "Choose your move-out date"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(
                            horizontal = 24.dp,
                            vertical = 8.dp
                        )
                    )

                    if (dateSelectionError != null) {
                        Text(
                            text = dateSelectionError!!,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                    }

                    DatePicker(state = datePickerState)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bed availability") },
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
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = "Room $roomNumber",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusLegend(
                    "Available",
                    Color(0xFFDCFCE7),
                    Color(0xFF166534)
                )
                StatusLegend(
                    "Notice",
                    Color(0xFFFEF3C7),
                    Color(0xFF92400E)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusLegend(
                    "Locked",
                    Color(0xFFFFEDD5),
                    Color(0xFF9A3412)
                )
                StatusLegend(
                    "Occupied",
                    Color(0xFFE2E8F0),
                    Color(0xFF475569)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (bookingMessage != null) {
                Text(
                    text = bookingMessage,
                    color = Color(0xFF166534),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (bookingError != null) {
                Text(
                    text = bookingError,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (isSubmittingBooking) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator()
                    Text("Submitting booking request...")
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            when {
                isLoading && beds.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Loading bed availability...")
                    }
                }

                errorMessage != null && beds.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = errorMessage,
                            color = MaterialTheme.colorScheme.error
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(onClick = onRetry) {
                            Text("Try again")
                        }
                    }
                }

                beds.isEmpty() -> {
                    Text(
                        text = "No beds have been added to this room yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                else -> {
                    Text(
                        text = "${beds.size} beds listed",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(
                            items = beds,
                            key = { it.id }
                        ) { bed ->
                            BedResultCard(
                                bed = bed,
                                enabled = !isSubmittingBooking,
                                onRequestBooking = {
                                    onClearBookingMessages()
                                    selectedBed = bed
                                    moveInDate = null
                                    datePickerStep = 1
                                    dateSelectionError = null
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
private fun BedResultCard(
    bed: Bed,
    enabled: Boolean,
    onRequestBooking: () -> Unit
) {
    val status = bed.status.uppercase(Locale.ROOT)

    val (label, backgroundColor, contentColor) = when (status) {
        BedStatus.AVAILABLE.name ->
            Triple("Available", Color(0xFFDCFCE7), Color(0xFF166534))

        BedStatus.NOTICE.name ->
            Triple("Notice", Color(0xFFFEF3C7), Color(0xFF92400E))

        BedStatus.LOCKED.name ->
            Triple("Locked", Color(0xFFFFEDD5), Color(0xFF9A3412))

        BedStatus.OCCUPIED.name ->
            Triple("Occupied", Color(0xFFE2E8F0), Color(0xFF475569))

        else ->
            Triple("Unavailable", Color(0xFFE2E8F0), Color(0xFF475569))
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bed ${bed.bedNumber}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Surface(
                    color = backgroundColor,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = label,
                        color = contentColor,
                        modifier = Modifier.padding(
                            horizontal = 12.dp,
                            vertical = 6.dp
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "₹${String.format(Locale("en", "IN"), "%,.0f", bed.monthlyRent)} / month",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            if (status == BedStatus.AVAILABLE.name) {
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "This bed is currently marked as available.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onRequestBooking,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Request Booking")
                }
            }
        }
    }
}

@Composable
private fun StatusLegend(
    label: String,
    backgroundColor: Color,
    contentColor: Color
) {
    Surface(
        color = backgroundColor,
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = label,
            color = contentColor,
            modifier = Modifier.padding(
                horizontal = 10.dp,
                vertical = 6.dp
            ),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium
        )
    }
}