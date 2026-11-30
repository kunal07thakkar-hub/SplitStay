
package com.splitstay.app.booking.data

import com.google.firebase.Timestamp

enum class BedInquiryStatus {
    PENDING,
    VIEWED,
    RESPONDED,
    CLOSED
}

data class BedInquiry(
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

    val requestedMoveInDate: String = "",
    val expectedAvailableDate: String = "",

    val message: String = "",
    val status: String = BedInquiryStatus.PENDING.name,
    val ownerReply: String = "",

    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)
