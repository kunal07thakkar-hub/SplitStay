
package com.splitstay.app.booking.data

import com.google.firebase.Timestamp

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
    val status: String = BookingStatus.PENDING.name,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)
