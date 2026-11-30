package com.splitstay.app.booking.data

import com.google.firebase.Timestamp

enum class BookingStatus {
    PENDING,
    APPROVED,
    REJECTED,
    CANCELLED,
    COMPLETED
}

enum class MoveOutRequestStatus {
    NONE,
    PENDING,
    APPROVED,
    REJECTED
}

enum class ExtensionRequestStatus {
    NONE,
    PENDING,
    APPROVED,
    REJECTED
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
    val moveInDate: String = "",

    // Original move-out request
    val requestedMoveOutDate: String = "",
    val moveOutRequestStatus: String = MoveOutRequestStatus.NONE.name,
    val moveOutRequestedAt: Timestamp? = null,
    val approvedMoveOutDate: String = "",

    // Extension request
    val requestedExtensionMoveOutDate: String = "",
    val requestedExtensionDays: Int = 0,
    val extensionRequestStatus: String = ExtensionRequestStatus.NONE.name,
    val extensionRequestedAt: Timestamp? = null,
    val extensionApprovedAt: Timestamp? = null,

    // Early vacancy confirmation by owner
    val actualVacatedDate: String = "",
    val earlyVacancyConfirmedAt: Timestamp? = null,

    // Date and timestamp when the bed becomes available
    val bedAvailableFrom: String = "",
    val bedAvailableAt: Timestamp? = null,

    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)