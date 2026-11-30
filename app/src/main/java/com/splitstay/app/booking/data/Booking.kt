package com.splitstay.app.booking.data

import com.google.firebase.Timestamp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class BookingStatus {
    PENDING,
    APPROVED,
    REJECTED,
    CANCELLED
}

data class Booking(
    val id: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val studentEmail: String = "",
    val studentPhone: String = "",
    val ownerId: String = "",
    val propertyId: String = "",
    val propertyName: String = "",
    val roomId: String = "",
    val roomNumber: String = "",
    val bedId: String = "",
    val bedNumber: String = "",
    val monthlyRent: Double = 0.0,
    val moveInDate: String = "",
    val moveOutDate: String = "",
    val status: String = BookingStatus.PENDING.name,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

fun formatBookingDate(value: String): String {
    return runCatching {
        LocalDate.parse(value).format(
            DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault())
        )
    }.getOrDefault(value)
}