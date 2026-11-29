package com.splitstay.app.reservation.data

import com.google.firebase.Timestamp

enum class ReservationStatus {
    PENDING, CONFIRMED, REJECTED, CANCELLED
}

data class StaySettings(
    val propertyId: String = "",
    val ownerUid: String = "",
    val minimumStayMonths: Int = 1,
    val maximumStayMonths: Int = 12,
    val offeredDurationsMonths: List<Int> = listOf(1, 3, 6, 12)
)

data class Reservation(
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
    val plannedCheckoutDate: String = "",
    val blockedUntilDate: String = "",
    val stayDurationMonths: Int = 1,
    val status: String = ReservationStatus.PENDING.name,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class ReservationRequest(
    val propertyId: String,
    val propertyName: String,
    val roomId: String,
    val roomNumber: String,
    val bedId: String,
    val bedNumber: String,
    val monthlyRent: Double,
    val moveInDate: String,
    val stayDurationMonths: Int
)