
package com.splitstay.app.reservation.data

import com.google.firebase.Timestamp

enum class ReservationStatus {
    PENDING,
    CONFIRMED,
    REJECTED,
    CANCELLED
}

enum class StayExtensionStatus {
    PENDING,
    APPROVED,
    REJECTED,
    CANCELLED
}

/**
 * Settlement policy remains UNCONFIGURED until the owner selects
 * a policy in the rent and settlement phase.
 */
enum class RentSettlementPolicy {
    UNCONFIGURED,
    FULL_NOTICE_PERIOD,
    PRORATED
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

    // Student details
    val studentId: String = "",
    val studentName: String = "",
    val studentEmail: String = "",
    val studentPhone: String = "",

    // Owner and property details
    val ownerId: String = "",
    val propertyId: String = "",
    val propertyName: String = "",
    val roomId: String = "",
    val roomNumber: String = "",
    val bedId: String = "",
    val bedNumber: String = "",

    // Booking and rent snapshot
    val monthlyRent: Double = 0.0,
    val moveInDate: String = "",
    val plannedCheckoutDate: String = "",
    val stayDurationMonths: Int = 1,
    val status: String = ReservationStatus.PENDING.name,

    // Actual occupancy dates
    // Empty means the actual event has not been recorded.
    val actualMoveInDate: String = "",
    val actualCheckoutDate: String = "",

    // Notice tracking
    val noticeGivenDate: String = "",
    val noticePeriodDaysSnapshot: Int = 0,

    // Financial snapshots at confirmation time
    val securityDepositSnapshot: Double = 0.0,
    val rentSettlementPolicySnapshot: String =
        RentSettlementPolicy.UNCONFIGURED.name,

    // Audit timestamps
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

data class ScheduleRange(
    val reservationId: String = "",
    val moveInDate: String = "",
    val plannedCheckoutDate: String = ""
) {
    /**
     * The checkout date itself is occupied.
     * The bed becomes available the following calendar day.
     */
    fun nextAvailableDate(): String {
        return java.time.LocalDate.parse(plannedCheckoutDate)
            .plusDays(1)
            .toString()
    }
}

data class StayExtension(
    val id: String = "",
    val reservationId: String = "",
    val studentId: String = "",
    val ownerId: String = "",
    val propertyId: String = "",
    val roomId: String = "",
    val bedId: String = "",
    val currentCheckoutDate: String = "",
    val requestedCheckoutDate: String = "",
    val additionalRent: Double = 0.0,
    val status: String = StayExtensionStatus.PENDING.name,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)
