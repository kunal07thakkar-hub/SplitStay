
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

    private fun uid(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in again.")

    private suspend fun profile(): UserProfile {
        val snapshot = firestore.collection("users")
            .document(uid())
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

    private fun parseDate(
        value: String,
        fieldName: String
    ): LocalDate {
        return try {
            LocalDate.parse(value)
        } catch (_: DateTimeParseException) {
            throw IllegalArgumentException(
                "$fieldName must use YYYY-MM-DD format."
            )
        }
    }

    private fun defaultStaySettings(
        propertyId: String
    ) = StaySettings(propertyId = propertyId)

    private fun validateStayDuration(
        duration: Int,
        settings: StaySettings
    ) {
        require(
            settings.minimumStayMonths in 1..24 &&
                    settings.maximumStayMonths in
                    settings.minimumStayMonths..24
        ) {
            "The property's stay settings are invalid."
        }

        val offered = settings.offeredDurationsMonths.distinct()

        require(
            offered.isNotEmpty() &&
                    offered.all {
                        it in settings.minimumStayMonths..
                                settings.maximumStayMonths
                    }
        ) {
            "The property's offered durations are invalid."
        }

        require(
            duration in settings.minimumStayMonths..
                    settings.maximumStayMonths &&
                    duration in offered
        ) {
            "This stay duration is not offered by the property."
        }
    }

    private fun scheduleDocumentId(
        propertyId: String,
        roomId: String,
        bedId: String
    ): String = "${propertyId}_${roomId}_${bedId}"

    private fun bedReference(
        propertyId: String,
        roomId: String,
        bedId: String
    ) = firestore.collection("properties")
        .document(propertyId)
        .collection("rooms")
        .document(roomId)
        .collection("beds")
        .document(bedId)

    /**
     * Reads existing schedule entries.
     *
     * Checkout is occupied. Availability starts the following day.
     * Legacy blockedUntilDate values are intentionally ignored.
     */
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
                "An existing schedule entry is invalid."
            }

            val reservationId =
                item["reservationId"] as? String
                    ?: throw IllegalStateException(
                        "A schedule entry has no reservation ID."
                    )

            val moveIn =
                item["moveInDate"] as? String
                    ?: throw IllegalStateException(
                        "A schedule entry has no move-in date."
                    )

            val checkout =
                item["plannedCheckoutDate"] as? String
                    ?: throw IllegalStateException(
                        "A schedule entry has no checkout date."
                    )

            val parsedMoveIn = parseDate(
                moveIn,
                "Existing move-in date"
            )

            val parsedCheckout = parseDate(
                checkout,
                "Existing checkout date"
            )

            check(parsedCheckout.isAfter(parsedMoveIn)) {
                "An existing schedule entry has invalid dates."
            }

            ScheduleRange(
                reservationId = reservationId,
                moveInDate = parsedMoveIn.toString(),
                plannedCheckoutDate = parsedCheckout.toString()
            )
        }
    }

    /**
     * Dates are inclusive: move-in and checkout are both occupied.
     */
    private fun hasDateConflict(
        requestedMoveIn: LocalDate,
        requestedCheckout: LocalDate,
        existing: ScheduleRange
    ): Boolean {
        val existingMoveIn = parseDate(
            existing.moveInDate,
            "Existing move-in date"
        )

        val existingCheckout = parseDate(
            existing.plannedCheckoutDate,
            "Existing checkout date"
        )

        return !requestedMoveIn.isAfter(existingCheckout) &&
                !requestedCheckout.isBefore(existingMoveIn)
    }

    // ---------------------------------------------------------
    // RESERVATION OBSERVATION
    // ---------------------------------------------------------

    fun observeStudentReservations(
        onChange: (List<Reservation>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration {
        return firestore.collection("reservations")
            .whereEqualTo("studentId", uid())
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
                                document.toObject(
                                    Reservation::class.java
                                )?.copy(id = document.id)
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
        return firestore.collection("reservations")
            .whereEqualTo("ownerId", uid())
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
                                document.toObject(
                                    Reservation::class.java
                                )?.copy(id = document.id)
                            }
                            .sortedByDescending {
                                it.createdAt?.seconds ?: 0L
                            }
                    )
                }
            }
    }

    // ---------------------------------------------------------
    // STAY SETTINGS
    // ---------------------------------------------------------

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
            "Maximum stay must be at least the minimum."
        }

        val durations = settings.offeredDurationsMonths
            .distinct()
            .sorted()

        require(
            durations.isNotEmpty() &&
                    durations.all {
                        it in settings.minimumStayMonths..
                                settings.maximumStayMonths
                    }
        ) {
            "Choose valid offered stay durations."
        }

        val property = firestore.collection("properties")
            .document(settings.propertyId)
            .get()
            .await()

        check(
            property.exists() &&
                    property.getString("ownerUid") == uid()
        ) {
            "You can only configure your own property."
        }

        firestore.collection("staySettings")
            .document(settings.propertyId)
            .set(
                settings.copy(
                    ownerUid = uid(),
                    offeredDurationsMonths = durations
                ),
                SetOptions.merge()
            )
            .await()
    }

    suspend fun getStaySettings(
        propertyId: String
    ): StaySettings {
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
                "The property's stay settings are invalid."
            )
    }

    // ---------------------------------------------------------
    // CREATE RESERVATION REQUEST
    // ---------------------------------------------------------

    suspend fun createRequest(request: ReservationRequest) {
        requireStudent()

        require(
            request.propertyId.isNotBlank() &&
                    request.roomId.isNotBlank() &&
                    request.bedId.isNotBlank()
        ) {
            "The selected property, room or bed is invalid."
        }

        val moveIn = parseDate(
            request.moveInDate,
            "Move-in date"
        )

        require(!moveIn.isBefore(LocalDate.now())) {
            "Move-in date cannot be in the past."
        }

        require(request.stayDurationMonths in 1..24) {
            "Stay duration must be between 1 and 24 months."
        }

        val checkout = moveIn.plusMonths(
            request.stayDurationMonths.toLong()
        )

        require(checkout.isAfter(moveIn)) {
            "Checkout date must be after move-in."
        }

        val propertyRef = firestore.collection("properties")
            .document(request.propertyId)

        val roomRef = propertyRef.collection("rooms")
            .document(request.roomId)

        val bedRef = bedReference(
            request.propertyId,
            request.roomId,
            request.bedId
        )

        val property = propertyRef.get().await()
        val room = roomRef.get().await()
        val bed = bedRef.get().await()

        check(property.exists() && room.exists() && bed.exists()) {
            "The selected property, room or bed could not be found."
        }

        val ownerId = property.getString("ownerUid").orEmpty()

        check(ownerId.isNotBlank()) {
            "The property does not have a valid owner."
        }

        check(
            room.getString("ownerUid") == ownerId &&
                    bed.getString("ownerUid") == ownerId
        ) {
            "The selected room or bed does not belong to this owner."
        }

        check(bed.getString("status") == "AVAILABLE") {
            "This bed is not currently available."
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

        val now = Timestamp.now()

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
            stayDurationMonths = request.stayDurationMonths,
            status = ReservationStatus.PENDING.name,
            createdAt = now,
            updatedAt = now
        )

        reservationRef.set(reservation).await()
    }

    // ---------------------------------------------------------
    // EDIT PENDING RESERVATION
    // ---------------------------------------------------------

    suspend fun updatePendingReservation(
        reservationId: String,
        moveInDate: String,
        stayDurationMonths: Int
    ) {
        requireStudent()

        require(reservationId.isNotBlank()) {
            "A valid reservation is required."
        }

        val moveIn = parseDate(moveInDate, "Move-in date")

        require(!moveIn.isBefore(LocalDate.now())) {
            "Move-in date cannot be in the past."
        }

        require(stayDurationMonths in 1..24) {
            "Stay duration must be between 1 and 24 months."
        }

        val checkout = moveIn.plusMonths(
            stayDurationMonths.toLong()
        )

        require(checkout.isAfter(moveIn)) {
            "Checkout date must be after move-in."
        }

        val currentUid = uid()

        val reservationRef = firestore.collection("reservations")
            .document(reservationId)

        firestore.runTransaction { transaction ->
            val document = transaction.get(reservationRef)

            check(document.exists()) {
                "Reservation request not found."
            }

            val reservation = document.toObject(
                Reservation::class.java
            ) ?: throw IllegalStateException(
                "Reservation data is invalid."
            )

            check(
                reservation.studentId == currentUid &&
                        reservation.status == ReservationStatus.PENDING.name
            ) {
                "Only your pending reservation can be edited."
            }

            val settingsRef = firestore.collection("staySettings")
                .document(reservation.propertyId)

            val settingsDocument = transaction.get(settingsRef)

            val settings = if (settingsDocument.exists()) {
                settingsDocument.toObject(StaySettings::class.java)
                    ?.copy(propertyId = reservation.propertyId)
                    ?: throw IllegalStateException(
                        "Stay settings are invalid."
                    )
            } else {
                defaultStaySettings(reservation.propertyId)
            }

            validateStayDuration(stayDurationMonths, settings)

            transaction.update(
                reservationRef,
                mapOf(
                    "moveInDate" to moveIn.toString(),
                    "plannedCheckoutDate" to checkout.toString(),
                    "stayDurationMonths" to stayDurationMonths,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            null
        }.await()
    }

    // ---------------------------------------------------------
    // CONFIRM RESERVATION
    // ---------------------------------------------------------

    suspend fun confirmReservation(reservationId: String) {
        requireOwner()

        require(reservationId.isNotBlank()) {
            "A valid reservation is required."
        }

        val currentUid = uid()

        val reservationRef = firestore.collection("reservations")
            .document(reservationId)

        firestore.runTransaction { transaction ->

            val reservationDocument =
                transaction.get(reservationRef)

            check(reservationDocument.exists()) {
                "Reservation request not found."
            }

            val request = reservationDocument.toObject(
                Reservation::class.java
            ) ?: throw IllegalStateException(
                "Reservation data is invalid."
            )

            check(
                request.status == ReservationStatus.PENDING.name
            ) {
                "This request has already been processed."
            }

            check(request.ownerId == currentUid) {
                "You do not own this reservation."
            }

            val moveIn = parseDate(
                request.moveInDate,
                "Move-in date"
            )

            val checkout = parseDate(
                request.plannedCheckoutDate,
                "Checkout date"
            )

            check(
                checkout == moveIn.plusMonths(
                    request.stayDurationMonths.toLong()
                )
            ) {
                "The reservation dates are inconsistent."
            }

            val bedRef = bedReference(
                request.propertyId,
                request.roomId,
                request.bedId
            )

            val scheduleRef = firestore.collection("bedSchedules")
                .document(
                    scheduleDocumentId(
                        request.propertyId,
                        request.roomId,
                        request.bedId
                    )
                )

            val bed = transaction.get(bedRef)
            val schedule = transaction.get(scheduleRef)

            check(
                bed.exists() &&
                        bed.getString("ownerUid") == currentUid &&
                        bed.getString("status") == "AVAILABLE"
            ) {
                "This bed is no longer available."
            }

            if (schedule.exists()) {
                check(
                    schedule.getString("propertyId") ==
                            request.propertyId &&
                            schedule.getString("roomId") ==
                            request.roomId &&
                            schedule.getString("bedId") ==
                            request.bedId
                ) {
                    "The schedule belongs to a different bed."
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
                "This reservation is already in the schedule."
            }

            val conflict = existingRanges.any { range ->
                hasDateConflict(
                    requestedMoveIn = moveIn,
                    requestedCheckout = checkout,
                    existing = range
                )
            }

            check(!conflict) {
                "These dates overlap another confirmed stay."
            }

            val newRange = mapOf(
                "reservationId" to reservationId,
                "moveInDate" to moveIn.toString(),
                "plannedCheckoutDate" to checkout.toString()
            )

            val preservedRanges = existingRanges.map { range ->
                mapOf(
                    "reservationId" to range.reservationId,
                    "moveInDate" to range.moveInDate,
                    "plannedCheckoutDate" to range.plannedCheckoutDate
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

    // ---------------------------------------------------------
    // REJECT RESERVATION
    // ---------------------------------------------------------

    suspend fun rejectReservation(reservationId: String) {
        requireOwner()

        val currentUid = uid()

        val ref = firestore.collection("reservations")
            .document(reservationId)

        firestore.runTransaction { transaction ->
            val document = transaction.get(ref)

            check(
                document.exists() &&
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

    // ---------------------------------------------------------
    // CANCEL PENDING RESERVATION
    // ---------------------------------------------------------

    suspend fun cancelPendingReservation(
        reservationId: String
    ) {
        requireStudent()

        val currentUid = uid()

        val ref = firestore.collection("reservations")
            .document(reservationId)

        firestore.runTransaction { transaction ->
            val document = transaction.get(ref)

            check(
                document.exists() &&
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

    // ---------------------------------------------------------
    // CREATE STAY EXTENSION REQUEST
    // ---------------------------------------------------------

    suspend fun createExtensionRequest(
        reservationId: String,
        requestedCheckoutDate: String,
        additionalRent: Double
    ) {
        requireStudent()

        require(additionalRent >= 0.0) {
            "Additional rent cannot be negative."
        }

        val currentUid = uid()

        val reservationRef = firestore.collection("reservations")
            .document(reservationId)

        val reservation = reservationRef.get().await()
            .toObject(Reservation::class.java)
            ?: throw IllegalStateException(
                "Reservation not found."
            )

        check(
            reservation.studentId == currentUid &&
                    reservation.status == ReservationStatus.CONFIRMED.name
        ) {
            "Only your confirmed stay can be extended."
        }

        val currentCheckout = parseDate(
            reservation.plannedCheckoutDate,
            "Current checkout date"
        )

        val requestedCheckout = parseDate(
            requestedCheckoutDate,
            "Requested checkout date"
        )

        require(requestedCheckout.isAfter(currentCheckout)) {
            "The requested checkout date must be later than the current date."
        }

        val extensionRef = firestore.collection("stayExtensions")
            .document()

        val now = Timestamp.now()

        val extension = StayExtension(
            id = extensionRef.id,
            reservationId = reservationId,
            studentId = currentUid,
            ownerId = reservation.ownerId,
            propertyId = reservation.propertyId,
            roomId = reservation.roomId,
            bedId = reservation.bedId,
            currentCheckoutDate = currentCheckout.toString(),
            requestedCheckoutDate = requestedCheckout.toString(),
            additionalRent = additionalRent,
            status = StayExtensionStatus.PENDING.name,
            createdAt = now,
            updatedAt = now
        )

        extensionRef.set(extension).await()
    }

    // ---------------------------------------------------------
    // EXTENSION OBSERVATION
    // ---------------------------------------------------------

    fun observeStudentExtensions(
        onChange: (List<StayExtension>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration {
        return firestore.collection("stayExtensions")
            .whereEqualTo("studentId", uid())
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(
                        error.localizedMessage
                            ?: "Unable to load extension requests."
                    )
                } else {
                    onChange(
                        snapshot?.documents.orEmpty()
                            .mapNotNull { document ->
                                document.toObject(
                                    StayExtension::class.java
                                )?.copy(id = document.id)
                            }
                    )
                }
            }
    }

    fun observeOwnerExtensions(
        onChange: (List<StayExtension>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration {
        return firestore.collection("stayExtensions")
            .whereEqualTo("ownerId", uid())
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(
                        error.localizedMessage
                            ?: "Unable to load extension requests."
                    )
                } else {
                    onChange(
                        snapshot?.documents.orEmpty()
                            .mapNotNull { document ->
                                document.toObject(
                                    StayExtension::class.java
                                )?.copy(id = document.id)
                            }
                    )
                }
            }
    }

    // ---------------------------------------------------------
    // EDIT PENDING EXTENSION
    // ---------------------------------------------------------

    suspend fun updatePendingExtension(
        extensionId: String,
        requestedCheckoutDate: String,
        additionalRent: Double
    ) {
        requireStudent()

        require(extensionId.isNotBlank()) {
            "A valid extension request is required."
        }

        require(additionalRent >= 0.0) {
            "Additional rent cannot be negative."
        }

        val requestedCheckout = parseDate(
            requestedCheckoutDate,
            "Requested checkout date"
        )

        val currentUid = uid()

        val extensionRef = firestore.collection("stayExtensions")
            .document(extensionId)

        firestore.runTransaction { transaction ->
            val extensionDocument = transaction.get(extensionRef)

            check(extensionDocument.exists()) {
                "Extension request not found."
            }

            val extension = extensionDocument.toObject(
                StayExtension::class.java
            ) ?: throw IllegalStateException(
                "Extension request is invalid."
            )

            check(
                extension.studentId == currentUid &&
                        extension.status == StayExtensionStatus.PENDING.name
            ) {
                "Only your pending extension request can be edited."
            }

            val reservationRef = firestore.collection("reservations")
                .document(extension.reservationId)

            val reservationDocument = transaction.get(reservationRef)

            val reservation = reservationDocument.toObject(
                Reservation::class.java
            ) ?: throw IllegalStateException(
                "Original reservation not found."
            )

            check(
                reservation.studentId == currentUid &&
                        reservation.status == ReservationStatus.CONFIRMED.name &&
                        reservation.plannedCheckoutDate ==
                        extension.currentCheckoutDate
            ) {
                "The original confirmed stay has changed."
            }

            val currentCheckout = parseDate(
                reservation.plannedCheckoutDate,
                "Current checkout date"
            )

            require(requestedCheckout.isAfter(currentCheckout)) {
                "Requested checkout must be later than the current checkout."
            }

            transaction.update(
                extensionRef,
                mapOf(
                    "requestedCheckoutDate" to requestedCheckout.toString(),
                    "additionalRent" to additionalRent,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            null
        }.await()
    }

    // ---------------------------------------------------------
    // CANCEL PENDING EXTENSION
    // ---------------------------------------------------------

    suspend fun cancelPendingExtension(extensionId: String) {
        requireStudent()

        require(extensionId.isNotBlank()) {
            "A valid extension request is required."
        }

        val currentUid = uid()

        val extensionRef = firestore.collection("stayExtensions")
            .document(extensionId)

        firestore.runTransaction { transaction ->
            val document = transaction.get(extensionRef)

            check(
                document.exists() &&
                        document.getString("studentId") == currentUid &&
                        document.getString("status") ==
                        StayExtensionStatus.PENDING.name
            ) {
                "Only your pending extension request can be cancelled."
            }

            transaction.update(
                extensionRef,
                mapOf(
                    "status" to StayExtensionStatus.CANCELLED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            null
        }.await()
    }

    // ---------------------------------------------------------
    // OWNER APPROVES OR REJECTS EXTENSION
    // ---------------------------------------------------------

    suspend fun decideExtension(
        extensionId: String,
        approve: Boolean
    ) {
        requireOwner()

        require(extensionId.isNotBlank()) {
            "A valid extension request is required."
        }

        val currentUid = uid()

        val extensionRef = firestore.collection("stayExtensions")
            .document(extensionId)

        firestore.runTransaction { transaction ->

            val extensionDocument = transaction.get(extensionRef)

            check(extensionDocument.exists()) {
                "Extension request not found."
            }

            val extension = extensionDocument.toObject(
                StayExtension::class.java
            ) ?: throw IllegalStateException(
                "Extension request is invalid."
            )

            check(
                extension.ownerId == currentUid &&
                        extension.status == StayExtensionStatus.PENDING.name
            ) {
                "This extension request cannot be processed."
            }

            val reservationRef = firestore.collection("reservations")
                .document(extension.reservationId)

            val reservationDocument =
                transaction.get(reservationRef)

            val reservation = reservationDocument.toObject(
                Reservation::class.java
            ) ?: throw IllegalStateException(
                "The original reservation could not be found."
            )

            check(
                reservation.status == ReservationStatus.CONFIRMED.name &&
                        reservation.ownerId == currentUid &&
                        reservation.studentId == extension.studentId &&
                        reservation.plannedCheckoutDate ==
                        extension.currentCheckoutDate
            ) {
                "The original reservation has changed. Refresh and try again."
            }

            val bedRef = bedReference(
                extension.propertyId,
                extension.roomId,
                extension.bedId
            )

            val scheduleRef = firestore.collection("bedSchedules")
                .document(
                    scheduleDocumentId(
                        extension.propertyId,
                        extension.roomId,
                        extension.bedId
                    )
                )

            val bed = transaction.get(bedRef)
            val schedule = transaction.get(scheduleRef)

            check(
                bed.exists() &&
                        bed.getString("ownerUid") == currentUid &&
                        schedule.exists()
            ) {
                "The bed schedule could not be verified."
            }

            val ranges = readScheduleRanges(
                scheduleExists = true,
                rawRanges = schedule.get("ranges")
            )

            val targetRange = ranges.firstOrNull {
                it.reservationId == extension.reservationId
            } ?: throw IllegalStateException(
                "The original stay was not found in the bed schedule."
            )

            check(
                targetRange.plannedCheckoutDate ==
                        extension.currentCheckoutDate
            ) {
                "The bed schedule has changed. Refresh and try again."
            }

            if (approve) {
                val newCheckout = parseDate(
                    extension.requestedCheckoutDate,
                    "Requested checkout date"
                )

                val moveIn = parseDate(
                    targetRange.moveInDate,
                    "Move-in date"
                )

                check(newCheckout.isAfter(moveIn)) {
                    "The requested checkout date is invalid."
                }

                // Check the complete stay period, from original move-in
                // through the requested new checkout date.
                val conflict = ranges.any { range ->
                    range.reservationId != extension.reservationId &&
                            hasDateConflict(
                                requestedMoveIn = moveIn,
                                requestedCheckout = newCheckout,
                                existing = range
                            )
                }

                check(!conflict) {
                    "The extension overlaps another confirmed stay."
                }

                val updatedRanges = ranges.map { range ->
                    if (range.reservationId == extension.reservationId) {
                        mapOf(
                            "reservationId" to range.reservationId,
                            "moveInDate" to range.moveInDate,
                            "plannedCheckoutDate" to newCheckout.toString()
                        )
                    } else {
                        mapOf(
                            "reservationId" to range.reservationId,
                            "moveInDate" to range.moveInDate,
                            "plannedCheckoutDate" to
                                    range.plannedCheckoutDate
                        )
                    }
                }

                transaction.set(
                    scheduleRef,
                    mapOf(
                        "ranges" to updatedRanges,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )

                transaction.update(
                    reservationRef,
                    mapOf(
                        "plannedCheckoutDate" to newCheckout.toString(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            transaction.update(
                extensionRef,
                mapOf(
                    "status" to if (approve) {
                        StayExtensionStatus.APPROVED.name
                    } else {
                        StayExtensionStatus.REJECTED.name
                    },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            null
        }.await()
    }
}
