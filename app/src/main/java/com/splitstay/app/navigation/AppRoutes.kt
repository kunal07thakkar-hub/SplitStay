package com.splitstay.app.navigation

import kotlinx.serialization.Serializable

@Serializable
data object Splash

@Serializable
data object RoleSelection

@Serializable
data object AuthGraph

@Serializable
data object StudentGraph

@Serializable
data object OwnerGraph

@Serializable
data object StudentAuth

@Serializable
data object OwnerAuth

@Serializable
data object EmailVerification

@Serializable
data object StudentHome

@Serializable
data object StudentBookings

@Serializable
data object StudentReservations

@Serializable
data object StudentExplore

@Serializable
data object StudentStayExtensions

@Serializable
data class StudentPropertyDetails(
    val propertyId: String
)

@Serializable
data class StudentRooms(
    val propertyId: String
)

@Serializable
data class StudentBeds(
    val propertyId: String,
    val roomId: String
)

@Serializable
data class StudentReservationRequestRoute(
    val propertyId: String,
    val roomId: String,
    val bedId: String
)

@Serializable
data class StudentStayExtensionRoute(
    val reservationId: String
)

@Serializable
data object OwnerHome

@Serializable
data object OwnerProperties

@Serializable
data object OwnerAddProperty

@Serializable
data object OwnerRoomBedManagement

@Serializable
data object OwnerBookingRequests

@Serializable
data object OwnerStaySettings

@Serializable
data object OwnerReservations

@Serializable
data object OwnerStayExtensions

@Serializable
data object OwnerKycRequired

@Serializable
data object OwnerPendingApproval

@Serializable
data object AdminDashboard