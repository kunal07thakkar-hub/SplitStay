
package com.splitstay.app.reservation.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.splitstay.app.data.remote.UserProfile
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.format.DateTimeParseException

class ReservationRepository(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {

    private fun uid(): String = auth.currentUser?.uid
        ?: throw IllegalStateException("Please sign in again.")

    private suspend fun profile(): UserProfile {
        val id = uid()
        val snapshot = firestore.collection("users")
            .document(id)
            .get()
            .await()

        return snapshot.toObject(UserProfile::class.java)
            ?: throw IllegalStateException(
                "Your user profile could not be found."
            )
    }

    private suspend fun requireStudent() {
        val user = profile()

        check(
            user.role == "STUDENT" &&
                    user.accountStatus == "ACTIVE"
        ) {
            "An active student account is required."
        }
    }

    private suspend fun requireOwner() {
        val user = profile()

        check(
            user.role == "OWNER" &&
                    user.accountStatus == "APPROVED"
        ) {
            "Only an approved property owner can manage reservations."
        }
    }

    private fun defaultStaySettings(propertyId: String) =
        StaySettings(propertyId = propertyId)

    private fun validateStayDuration(
        duration: Int,
        settings: StaySettings
    ) {
        require(
            settings.minimumStayMonths in 1..24 &&
                    settings.maximumStayMonths in
                    settings.minimumStayMonths..24
        ) {
            "The property's stay settings are invalid. Please contact the owner."
        }

        val offered = settings.offeredDurationsMonths.distinct()

        require(
            offered.isNotEmpty() &&
                    offered.all {
                        it in settings.minimumStayMonths..settings.maximumStayMonths
                    }
        ) {
            "The property's offered stay durations are invalid."
        }

        require(
            duration in settings.minimumStayMonths..settings.maximumStayMonths &&
                    duration in offered
        ) {
            "This stay duration is not offered by the property."
        }
    }

    private fun parseDate(
        value: String,
        fieldName: String
    ): LocalDate {
        return try {
            LocalDate.parse(value)
        } catch (_: DateTimeParseException) {
            throw IllegalArgumentException(
                "$fieldName must be a valid date in YYYY-MM-DD format."
            )
        }
    }

    private data class ScheduleRange(
        val reservationId: String,
        val moveInDate: LocalDate,
        val plannedCheckoutDate: LocalDate,
        val blockedUntilDate: LocalDate
    )

    private fun readScheduleRanges(
        scheduleExists: Boolean,
        rawRanges: Any?
    ): List<ScheduleRange> {
        if (!scheduleExists) {
            check(rawRanges == null) {
                "The bed schedule is invalid."
            }
            return emptyList()
        }

        check(rawRanges is List<*>) {
            "The bed schedule ranges are invalid."
        }

        return rawRanges.map { item ->
            check(item is Map<*, *>) {
                "An existing bed schedule entry is invalid."
            }

            val reservationId = item["reservationId"] as? String
                ?: throw IllegalStateException(
                    "A schedule entry has no reservation ID."
                )

            val moveIn = item["moveInDate"] as? String
                ?: throw IllegalStateException(
                    "A schedule entry has no move-in date."
                )

            val checkout = item["plannedCheckoutDate"] as? String
                ?: throw IllegalStateException(
                    "A schedule entry has no checkout date."
                )

            val blockedUntil = item["blockedUntilDate"] as? String
                ?: throw IllegalStateException(
                    "A schedule entry has no blocked-until date."
                )

            val parsedMoveIn = parseDate(
                moveIn,
                "Existing reservation move-in date"
            )

            val parsedCheckout = parseDate(
                checkout,
                "Existing reservation checkout date"
            )

            val parsedBlockedUntil = parseDate(
                blockedUntil,
                "Existing reservation blocked-until date"
            )

            check(
                parsedCheckout.isAfter(parsedMoveIn) &&
                        parsedBlockedUntil.isAfter(parsedCheckout)
            ) {
                "An existing bed schedule entry has invalid dates."
            }

            ScheduleRange(
                reservationId = reservationId,
                moveInDate = parsedMoveIn,
                plannedCheckoutDate = parsedCheckout,
                blockedUntilDate = parsedBlockedUntil
            )
        }
    }

    fun observeStudentReservations(
        onChange: (List<Reservation>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration {
        val id = uid()

        return firestore.collection("reservations")
            .whereEqualTo("studentId", id)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(
                        error.localizedMessage
                            ?: "Unable to load reservations."
                    )
                } else {
                    onChange(
                        snapshot?.documents.orEmpty()
                            .mapNotNull { document ->
                                document.toObject(Reservation::class.java)
                                    ?.copy(id = document.id)
                            }
                            .sortedByDescending {
                                it.createdAt?.seconds ?: 0L
                            }
                    )
                }
            }
    }

    fun observeOwnerReservations(
        onChange: (List<Reservation>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration {
        val id = uid()

        return firestore.collection("reservations")
            .whereEqualTo("ownerId", id)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(
                        error.localizedMessage
                            ?: "Unable to load reservation requests."
                    )
                } else {
                    onChange(
                        snapshot?.documents.orEmpty()
                            .mapNotNull { document ->
                                document.toObject(Reservation::class.java)
                                    ?.copy(id = document.id)
                            }
                            .sortedByDescending {
                                it.createdAt?.seconds ?: 0L
                            }
                    )
                }
            }
    }

    suspend fun saveStaySettings(settings: StaySettings) {
        requireOwner()

        require(settings.propertyId.isNotBlank()) {
            "Select a valid property."
        }

        require(settings.minimumStayMonths in 1..24) {
            "Minimum stay must be between 1 and 24 months."
        }

        require(
            settings.maximumStayMonths in
                    settings.minimumStayMonths..24
        ) {
            "Maximum stay must be at least the minimum and no more than 24 months."
        }

        val durations = settings.offeredDurationsMonths
            .distinct()
            .sorted()

        require(
            durations.isNotEmpty() &&
                    durations.all {
                        it in settings.minimumStayMonths..settings.maximumStayMonths
                    }
        ) {
            "Choose at least one offered duration within the minimum and maximum."
        }

        val propertySnapshot = firestore.collection("properties")
            .document(settings.propertyId)
            .get()
            .await()

        check(
            propertySnapshot.exists() &&
                    propertySnapshot.getString("ownerUid") == uid()
        ) {
            "You can only configure a property that belongs to you."
        }

        val savedSettings = settings.copy(
            ownerUid = uid(),
            offeredDurationsMonths = durations
        )

        firestore.collection("staySettings")
            .document(settings.propertyId)
            .set(savedSettings, SetOptions.merge())
            .await()
    }

    suspend fun getStaySettings(propertyId: String): StaySettings {
        require(propertyId.isNotBlank()) {
            "A valid property is required."
        }

        val snapshot = firestore.collection("staySettings")
            .document(propertyId)
            .get()
            .await()

        if (!snapshot.exists()) {
            return defaultStaySettings(propertyId)
        }

        return snapshot.toObject(StaySettings::class.java)
            ?.copy(propertyId = propertyId)
            ?: throw IllegalStateException(
                "The property's stay settings could not be read."
            )
    }

    suspend fun createRequest(request: ReservationRequest) {
        requireStudent()

        require(
            request.propertyId.isNotBlank() &&
                    request.roomId.isNotBlank() &&
                    request.bedId.isNotBlank()
        ) {
            "The selected property, room or bed is invalid."
        }

        val moveIn = parseDate(request.moveInDate, "Move-in date")

        require(!moveIn.isBefore(LocalDate.now())) {
            "Move-in date cannot be in the past."
        }

        require(request.stayDurationMonths in 1..24) {
            "Stay duration must be between 1 and 24 months."
        }

        val checkout = try {
            moveIn.plusMonths(request.stayDurationMonths.toLong())
        } catch (_: Exception) {
            throw IllegalArgumentException(
                "The selected stay duration produces an invalid checkout date."
            )
        }

        require(checkout.isAfter(moveIn)) {
            "Checkout date must be after the move-in date."
        }

        val propertyRef = firestore.collection("properties")
            .document(request.propertyId)

        val roomRef = propertyRef.collection("rooms")
            .document(request.roomId)

        val bedRef = roomRef.collection("beds")
            .document(request.bedId)

        val property = propertyRef.get().await()
        val room = roomRef.get().await()
        val bed = bedRef.get().await()

        check(property.exists() && room.exists() && bed.exists()) {
            "The selected property, room or bed could not be found."
        }

        val ownerId = property.getString("ownerUid").orEmpty()

        check(ownerId.isNotBlank()) {
            "The selected property does not have a valid owner."
        }

        check(
            room.getString("ownerUid") == ownerId &&
                    bed.getString("ownerUid") == ownerId
        ) {
            "The selected room or bed does not belong to this property owner."
        }

        check(bed.getString("status") == "AVAILABLE") {
            "This bed is not currently available for reservation requests."
        }

        val monthlyRent = bed.getDouble("monthlyRent") ?: 0.0

        require(monthlyRent > 0.0) {
            "The selected bed does not have a valid monthly rent."
        }

        val settings = getStaySettings(request.propertyId)

        check(
            settings.ownerUid.isBlank() ||
                    settings.ownerUid == ownerId
        ) {
            "The property's stay settings do not match its owner."
        }

        validateStayDuration(
            request.stayDurationMonths,
            settings
        )

        val student = profile()

        val reservationRef = firestore.collection("reservations")
            .document()

        val reservation = Reservation(
            id = reservationRef.id,
            studentId = uid(),
            studentName = student.fullName,
            studentEmail = student.email,
            studentPhone = student.phoneNumber,
            ownerId = ownerId,
            propertyId = request.propertyId,
            propertyName = property.getString("propertyName").orEmpty(),
            roomId = request.roomId,
            roomNumber = room.getString("roomNumber").orEmpty(),
            bedId = request.bedId,
            bedNumber = bed.getString("bedNumber").orEmpty(),
            monthlyRent = monthlyRent,
            moveInDate = moveIn.toString(),
            plannedCheckoutDate = checkout.toString(),
            blockedUntilDate = checkout.plusDays(1).toString(),
            stayDurationMonths = request.stayDurationMonths,
            status = ReservationStatus.PENDING.name,
            createdAt = Timestamp.now(),
            updatedAt = Timestamp.now()
        )

        reservationRef.set(reservation).await()
    }

    suspend fun confirmReservation(reservationId: String) {
        requireOwner()

        require(reservationId.isNotBlank()) {
            "A valid reservation is required."
        }

        val currentUid = uid()

        val reservationRef = firestore.collection("reservations")
            .document(reservationId)

        val bedRefHolder = firestore.collection("properties")

        firestore.runTransaction { transaction ->

            // Read the current reservation inside the transaction.
            val currentReservation = transaction.get(reservationRef)

            check(currentReservation.exists()) {
                "Reservation request not found."
            }

            val request = currentReservation.toObject(
                Reservation::class.java
            ) ?: throw IllegalStateException(
                "Reservation data is invalid."
            )

            check(
                currentReservation.getString("status") ==
                        ReservationStatus.PENDING.name
            ) {
                "This request has already been processed."
            }

            check(request.ownerId == currentUid) {
                "You do not own this reservation."
            }

            check(
                request.propertyId.isNotBlank() &&
                        request.roomId.isNotBlank() &&
                        request.bedId.isNotBlank()
            ) {
                "Reservation property, room or bed details are invalid."
            }

            val bedRef = bedRefHolder
                .document(request.propertyId)
                .collection("rooms")
                .document(request.roomId)
                .collection("beds")
                .document(request.bedId)

            val settingsRef = firestore.collection("staySettings")
                .document(request.propertyId)

            val scheduleId =
                "${request.propertyId}_${request.roomId}_${request.bedId}"

            val scheduleRef = firestore.collection("bedSchedules")
                .document(scheduleId)

            // All remaining reads happen before any transaction writes.
            val bed = transaction.get(bedRef)
            val settingsDocument = transaction.get(settingsRef)
            val schedule = transaction.get(scheduleRef)

            check(
                bed.exists() &&
                        bed.getString("status") == "AVAILABLE" &&
                        bed.getString("ownerUid") == currentUid
            ) {
                "This bed is no longer available for reservation."
            }

            val settings = if (settingsDocument.exists()) {
                settingsDocument.toObject(StaySettings::class.java)
                    ?: throw IllegalStateException(
                        "The property's stay settings are invalid."
                    )
            } else {
                defaultStaySettings(request.propertyId)
            }

            check(
                settings.ownerUid.isBlank() ||
                        settings.ownerUid == currentUid
            ) {
                "The property's stay settings do not match its owner."
            }

            validateStayDuration(
                request.stayDurationMonths,
                settings
            )

            val moveIn = parseDate(
                request.moveInDate,
                "Move-in date"
            )

            val checkout = parseDate(
                request.plannedCheckoutDate,
                "Checkout date"
            )

            val blockedUntil = parseDate(
                request.blockedUntilDate,
                "Blocked-until date"
            )

            check(
                checkout == moveIn.plusMonths(
                    request.stayDurationMonths.toLong()
                ) &&
                        blockedUntil == checkout.plusDays(1)
            ) {
                "The reservation dates are inconsistent."
            }

            if (schedule.exists()) {
                check(
                    schedule.getString("propertyId") == request.propertyId &&
                            schedule.getString("roomId") == request.roomId &&
                            schedule.getString("bedId") == request.bedId
                ) {
                    "The existing schedule belongs to a different bed."
                }
            }

            val existingRanges = readScheduleRanges(
                scheduleExists = schedule.exists(),
                rawRanges = schedule.get("ranges")
            )

            check(
                existingRanges.none {
                    it.reservationId == reservationId
                }
            ) {
                "This reservation is already present in the bed schedule."
            }

            val conflict = existingRanges.any { range ->
                moveIn.isBefore(range.blockedUntilDate) &&
                        range.moveInDate.isBefore(blockedUntil)
            }

            check(!conflict) {
                "These dates overlap another confirmed reservation or its cleaning buffer."
            }

            val newRange = mapOf(
                "reservationId" to reservationId,
                "moveInDate" to request.moveInDate,
                "plannedCheckoutDate" to request.plannedCheckoutDate,
                "blockedUntilDate" to request.blockedUntilDate
            )

            val preservedRanges = existingRanges.map { range ->
                mapOf(
                    "reservationId" to range.reservationId,
                    "moveInDate" to range.moveInDate.toString(),
                    "plannedCheckoutDate" to range.plannedCheckoutDate.toString(),
                    "blockedUntilDate" to range.blockedUntilDate.toString()
                )
            }

            transaction.set(
                scheduleRef,
                mapOf(
                    "propertyId" to request.propertyId,
                    "roomId" to request.roomId,
                    "bedId" to request.bedId,
                    "ranges" to (preservedRanges + newRange),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            )

            transaction.update(
                reservationRef,
                mapOf(
                    "status" to ReservationStatus.CONFIRMED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            null
        }.await()
    }

    suspend fun rejectReservation(reservationId: String) {
        requireOwner()

        val currentUid = uid()

        val ref = firestore.collection("reservations")
            .document(reservationId)

        firestore.runTransaction { transaction ->
            val document = transaction.get(ref)

            check(
                document.getString("ownerId") == currentUid &&
                        document.getString("status") ==
                        ReservationStatus.PENDING.name
            ) {
                "This request cannot be rejected."
            }

            transaction.update(
                ref,
                mapOf(
                    "status" to ReservationStatus.REJECTED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            null
        }.await()
    }

    suspend fun cancelPendingReservation(reservationId: String) {
        requireStudent()

        val currentUid = uid()

        val ref = firestore.collection("reservations")
            .document(reservationId)

        firestore.runTransaction { transaction ->
            val document = transaction.get(ref)

            check(
                document.getString("studentId") == currentUid &&
                        document.getString("status") ==
                        ReservationStatus.PENDING.name
            ) {
                "Only your pending reservation can be cancelled."
            }

            transaction.update(
                ref,
                mapOf(
                    "status" to ReservationStatus.CANCELLED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            null
        }.await()
    }
}
