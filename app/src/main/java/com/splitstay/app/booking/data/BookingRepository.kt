package com.splitstay.app.booking.data

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.time.LocalDate

class BookingRepository(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {

    private fun currentUid(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in again.")
    }

    private suspend fun verifyStudent(): String {
        val user = auth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        user.reload().await()
        user.getIdToken(true).await()

        if (!user.isEmailVerified) {
            throw IllegalStateException("Please verify your email.")
        }

        val profile = firestore.collection("users")
            .document(user.uid)
            .get()
            .await()

        if (profile.getString("role") != "STUDENT" ||
            profile.getString("accountStatus") != "ACTIVE"
        ) {
            throw IllegalStateException("An active student account is required.")
        }

        return user.uid
    }

    private suspend fun verifyOwner(): String {
        val user = auth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        user.reload().await()
        user.getIdToken(true).await()

        if (!user.isEmailVerified) {
            throw IllegalStateException("Please verify your email.")
        }

        val profile = firestore.collection("users")
            .document(user.uid)
            .get()
            .await()

        if (profile.getString("role") != "OWNER" ||
            profile.getString("accountStatus") != "APPROVED"
        ) {
            throw IllegalStateException(
                "Only approved owners can manage bookings."
            )
        }

        return user.uid
    }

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

    private fun observeBookings(
        field: String,
        uid: String
    ): Flow<List<Booking>> = callbackFlow {
        val registration: ListenerRegistration =
            firestore.collection("bookings")
                .whereEqualTo(field, uid)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val bookings = snapshot?.documents.orEmpty()
                        .map { doc ->
                            Booking(
                                id = doc.id,
                                studentId = doc.getString("studentId").orEmpty(),
                                studentName = doc.getString("studentName").orEmpty(),
                                studentEmail = doc.getString("studentEmail").orEmpty(),
                                studentPhone = doc.getString("studentPhone").orEmpty(),
                                ownerId = doc.getString("ownerId").orEmpty(),
                                propertyId = doc.getString("propertyId").orEmpty(),
                                propertyName = doc.getString("propertyName").orEmpty(),
                                roomId = doc.getString("roomId").orEmpty(),
                                roomNumber = doc.getString("roomNumber").orEmpty(),
                                bedId = doc.getString("bedId").orEmpty(),
                                bedNumber = doc.getString("bedNumber").orEmpty(),
                                monthlyRent = doc.getDouble("monthlyRent") ?: 0.0,
                                status = doc.getString("status")
                                    ?: BookingStatus.PENDING.name,
                                moveInDate = doc.getString("moveInDate").orEmpty(),
                                requestedMoveOutDate = doc
                                    .getString("requestedMoveOutDate").orEmpty(),
                                moveOutRequestStatus = doc
                                    .getString("moveOutRequestStatus")
                                    ?: MoveOutRequestStatus.NONE.name,
                                moveOutRequestedAt = doc
                                    .getTimestamp("moveOutRequestedAt"),
                                approvedMoveOutDate = doc
                                    .getString("approvedMoveOutDate").orEmpty(),
                                createdAt = doc.getTimestamp("createdAt"),
                                updatedAt = doc.getTimestamp("updatedAt")
                            )
                        }
                        .sortedByDescending {
                            it.createdAt?.toDate()?.time ?: 0L
                        }

                    trySend(bookings)
                }

        awaitClose {
            registration.remove()
        }
    }

    fun observeStudentBookings(): Flow<List<Booking>> {
        return observeBookings("studentId", currentUid())
    }

    fun observeOwnerBookings(): Flow<List<Booking>> {
        return observeBookings("ownerId", currentUid())
    }

    suspend fun requestBooking(
        propertyId: String,
        roomId: String,
        bedId: String,
        moveInDate: String
    ): String {
        val studentUid = verifyStudent()

        val selectedMoveInDate = try {
            LocalDate.parse(moveInDate)
        } catch (_: Exception) {
            throw IllegalStateException("Please select a valid move-in date.")
        }

        if (selectedMoveInDate.isBefore(LocalDate.now())) {
            throw IllegalStateException("Move-in date cannot be in the past.")
        }

        val user = auth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        val studentProfile = firestore.collection("users")
            .document(studentUid)
            .get()
            .await()

        val studentName = studentProfile.getString("fullName").orEmpty()
        val studentEmail = user.email.orEmpty()
        val studentPhone = studentProfile.getString("phoneNumber").orEmpty()

        if (studentName.isBlank()) {
            throw IllegalStateException("Your profile name is missing.")
        }

        val propertyRef = firestore.collection("properties")
            .document(propertyId)

        val roomRef = propertyRef.collection("rooms")
            .document(roomId)

        val bedRef = bedReference(propertyId, roomId, bedId)

        val bookingRef = firestore.collection("bookings").document()
        val bookingId = bookingRef.id

        return firestore.runTransaction { transaction ->
            val property = transaction.get(propertyRef)
            val room = transaction.get(roomRef)
            val bed = transaction.get(bedRef)

            if (!property.exists()) {
                throw IllegalStateException("Property not found.")
            }

            if (!room.exists()) {
                throw IllegalStateException("Room not found.")
            }

            if (!bed.exists()) {
                throw IllegalStateException("Bed not found.")
            }

            val ownerUid = property.getString("ownerUid")
                ?: throw IllegalStateException("Property owner not found.")

            if (room.getString("ownerUid") != ownerUid ||
                bed.getString("ownerUid") != ownerUid
            ) {
                throw IllegalStateException("Invalid room or bed ownership.")
            }

            if (bed.getString("status") != "AVAILABLE") {
                throw IllegalStateException(
                    "This bed is no longer available. Please select another bed."
                )
            }

            val now = Timestamp.now()

            val bookingData = mapOf(
                "studentId" to studentUid,
                "studentName" to studentName,
                "studentEmail" to studentEmail,
                "studentPhone" to studentPhone,
                "ownerId" to ownerUid,
                "propertyId" to propertyId,
                "propertyName" to property.getString("propertyName").orEmpty(),
                "roomId" to roomId,
                "roomNumber" to room.getString("roomNumber").orEmpty(),
                "bedId" to bedId,
                "bedNumber" to bed.getString("bedNumber").orEmpty(),
                "monthlyRent" to (bed.getDouble("monthlyRent") ?: 0.0),
                "status" to BookingStatus.PENDING.name,
                "moveInDate" to selectedMoveInDate.toString(),
                "requestedMoveOutDate" to "",
                "moveOutRequestStatus" to MoveOutRequestStatus.NONE.name,
                "approvedMoveOutDate" to "",
                "createdAt" to now,
                "updatedAt" to now
            )

            transaction.set(bookingRef, bookingData)

            transaction.update(
                bedRef,
                mapOf(
                    "status" to "LOCKED",
                    "activeBookingId" to bookingId,
                    "lockedByStudentId" to studentUid,
                    "updatedAt" to now
                )
            )

            bookingId
        }.await()
    }

    suspend fun requestMoveOut(
        bookingId: String,
        requestedMoveOutDate: String
    ) {
        val studentUid = verifyStudent()

        val selectedMoveOutDate = try {
            LocalDate.parse(requestedMoveOutDate)
        } catch (_: Exception) {
            throw IllegalStateException("Please select a valid move-out date.")
        }

        val bookingRef = firestore.collection("bookings")
            .document(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists()) {
                throw IllegalStateException("Booking not found.")
            }

            if (booking.getString("studentId") != studentUid) {
                throw IllegalStateException(
                    "You cannot request move-out for this booking."
                )
            }

            if (booking.getString("status") != BookingStatus.APPROVED.name) {
                throw IllegalStateException(
                    "Only an approved booking can have a move-out request."
                )
            }

            val moveInDateString = booking.getString("moveInDate")
                ?: throw IllegalStateException(
                    "Move-in date is missing from this booking."
                )

            val moveInDate = try {
                LocalDate.parse(moveInDateString)
            } catch (_: Exception) {
                throw IllegalStateException("The saved move-in date is invalid.")
            }

            val today = LocalDate.now()
            val minimumStayDate = moveInDate.plusMonths(1)
            val noticeDate = today.plusMonths(1)
            val earliestAllowedDate = maxOf(minimumStayDate, noticeDate)

            if (selectedMoveOutDate.isBefore(earliestAllowedDate)) {
                throw IllegalStateException(
                    "Move-out must be at least one month after move-in " +
                            "and requested at least one month in advance. " +
                            "Earliest allowed date: $earliestAllowedDate."
                )
            }

            val existingRequestStatus = booking.getString("moveOutRequestStatus")
                ?: MoveOutRequestStatus.NONE.name

            if (existingRequestStatus == MoveOutRequestStatus.PENDING.name) {
                throw IllegalStateException(
                    "You already have a pending move-out request."
                )
            }

            if (existingRequestStatus == MoveOutRequestStatus.APPROVED.name) {
                throw IllegalStateException(
                    "Your move-out request has already been approved."
                )
            }

            val now = Timestamp.now()

            transaction.update(
                bookingRef,
                mapOf(
                    "requestedMoveOutDate" to selectedMoveOutDate.toString(),
                    "moveOutRequestStatus" to MoveOutRequestStatus.PENDING.name,
                    "moveOutRequestedAt" to now,
                    "approvedMoveOutDate" to "",
                    "updatedAt" to now
                )
            )

            true
        }.await()
    }

    suspend fun approveBooking(bookingId: String) {
        val ownerUid = verifyOwner()

        val bookingRef = firestore.collection("bookings")
            .document(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists()) {
                throw IllegalStateException("Booking not found.")
            }

            if (booking.getString("ownerId") != ownerUid) {
                throw IllegalStateException("You cannot manage this booking.")
            }

            if (booking.getString("status") != BookingStatus.PENDING.name) {
                throw IllegalStateException("This booking is no longer pending.")
            }

            val propertyId = booking.getString("propertyId")
                ?: throw IllegalStateException("Property information missing.")

            val roomId = booking.getString("roomId")
                ?: throw IllegalStateException("Room information missing.")

            val bedId = booking.getString("bedId")
                ?: throw IllegalStateException("Bed information missing.")

            val propertyRef = firestore.collection("properties")
                .document(propertyId)

            val bedRef = bedReference(propertyId, roomId, bedId)

            val property = transaction.get(propertyRef)
            val bed = transaction.get(bedRef)

            if (!property.exists() ||
                property.getString("ownerUid") != ownerUid
            ) {
                throw IllegalStateException("You do not own this property.")
            }

            if (bed.getString("status") != "LOCKED" ||
                bed.getString("activeBookingId") != bookingId
            ) {
                throw IllegalStateException(
                    "The bed is no longer locked for this booking."
                )
            }

            val now = Timestamp.now()

            transaction.update(
                bookingRef,
                mapOf(
                    "status" to BookingStatus.APPROVED.name,
                    "updatedAt" to now
                )
            )

            transaction.update(
                bedRef,
                mapOf(
                    "status" to "OCCUPIED",
                    "updatedAt" to now
                )
            )

            true
        }.await()
    }

    suspend fun rejectBooking(bookingId: String) {
        val ownerUid = verifyOwner()

        val bookingRef = firestore.collection("bookings")
            .document(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists()) {
                throw IllegalStateException("Booking not found.")
            }

            if (booking.getString("ownerId") != ownerUid) {
                throw IllegalStateException("You cannot manage this booking.")
            }

            if (booking.getString("status") != BookingStatus.PENDING.name) {
                throw IllegalStateException("This booking is no longer pending.")
            }

            val propertyId = booking.getString("propertyId")
                ?: throw IllegalStateException("Property information missing.")

            val roomId = booking.getString("roomId")
                ?: throw IllegalStateException("Room information missing.")

            val bedId = booking.getString("bedId")
                ?: throw IllegalStateException("Bed information missing.")

            val propertyRef = firestore.collection("properties")
                .document(propertyId)

            val bedRef = bedReference(propertyId, roomId, bedId)

            val property = transaction.get(propertyRef)
            val bed = transaction.get(bedRef)

            if (!property.exists() ||
                property.getString("ownerUid") != ownerUid
            ) {
                throw IllegalStateException("You do not own this property.")
            }

            if (bed.getString("status") != "LOCKED" ||
                bed.getString("activeBookingId") != bookingId
            ) {
                throw IllegalStateException(
                    "The bed lock does not match this booking."
                )
            }

            val now = Timestamp.now()

            transaction.update(
                bookingRef,
                mapOf(
                    "status" to BookingStatus.REJECTED.name,
                    "updatedAt" to now
                )
            )

            transaction.update(
                bedRef,
                mapOf(
                    "status" to "AVAILABLE",
                    "activeBookingId" to FieldValue.delete(),
                    "lockedByStudentId" to FieldValue.delete(),
                    "updatedAt" to now
                )
            )

            true
        }.await()
    }

    suspend fun approveMoveOutRequest(bookingId: String) {
        val ownerUid = verifyOwner()
        val bookingRef = firestore.collection("bookings").document(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists()) {
                throw IllegalStateException("Booking not found.")
            }

            if (booking.getString("ownerId") != ownerUid) {
                throw IllegalStateException("You cannot manage this booking.")
            }

            if (booking.getString("status") != BookingStatus.APPROVED.name) {
                throw IllegalStateException(
                    "Only approved bookings can have move-out requests."
                )
            }

            if (booking.getString("moveOutRequestStatus") !=
                MoveOutRequestStatus.PENDING.name
            ) {
                throw IllegalStateException(
                    "There is no pending move-out request."
                )
            }

            val requestedDate = booking.getString("requestedMoveOutDate")
                ?: throw IllegalStateException("Requested move-out date is missing.")

            val now = Timestamp.now()

            transaction.update(
                bookingRef,
                mapOf(
                    "moveOutRequestStatus" to MoveOutRequestStatus.APPROVED.name,
                    "approvedMoveOutDate" to requestedDate,
                    "updatedAt" to now
                )
            )

            true
        }.await()
    }

    suspend fun rejectMoveOutRequest(bookingId: String) {
        val ownerUid = verifyOwner()
        val bookingRef = firestore.collection("bookings").document(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists()) {
                throw IllegalStateException("Booking not found.")
            }

            if (booking.getString("ownerId") != ownerUid) {
                throw IllegalStateException("You cannot manage this booking.")
            }

            if (booking.getString("status") != BookingStatus.APPROVED.name) {
                throw IllegalStateException(
                    "Only approved bookings can have move-out requests."
                )
            }

            if (booking.getString("moveOutRequestStatus") !=
                MoveOutRequestStatus.PENDING.name
            ) {
                throw IllegalStateException(
                    "There is no pending move-out request."
                )
            }

            transaction.update(
                bookingRef,
                mapOf(
                    "moveOutRequestStatus" to MoveOutRequestStatus.REJECTED.name,
                    "requestedMoveOutDate" to "",
                    "moveOutRequestedAt" to FieldValue.delete(),
                    "approvedMoveOutDate" to "",
                    "updatedAt" to Timestamp.now()
                )
            )

            true
        }.await()
    }

    suspend fun cancelBooking(bookingId: String) {
        val studentUid = verifyStudent()

        val bookingRef = firestore.collection("bookings")
            .document(bookingId)

        firestore.runTransaction { transaction ->
            val booking = transaction.get(bookingRef)

            if (!booking.exists()) {
                throw IllegalStateException("Booking not found.")
            }

            if (booking.getString("studentId") != studentUid) {
                throw IllegalStateException("You cannot cancel this booking.")
            }

            if (booking.getString("status") != BookingStatus.PENDING.name) {
                throw IllegalStateException(
                    "Only pending booking requests can be cancelled."
                )
            }

            val propertyId = booking.getString("propertyId")
                ?: throw IllegalStateException("Property information missing.")

            val roomId = booking.getString("roomId")
                ?: throw IllegalStateException("Room information missing.")

            val bedId = booking.getString("bedId")
                ?: throw IllegalStateException("Bed information missing.")

            val bedRef = bedReference(propertyId, roomId, bedId)
            val bed = transaction.get(bedRef)

            if (!bed.exists()) {
                throw IllegalStateException("Bed not found.")
            }

            if (bed.getString("status") != "LOCKED" ||
                bed.getString("activeBookingId") != bookingId ||
                bed.getString("lockedByStudentId") != studentUid
            ) {
                throw IllegalStateException(
                    "This bed is no longer locked for your booking."
                )
            }

            val now = Timestamp.now()

            transaction.update(
                bookingRef,
                mapOf(
                    "status" to BookingStatus.CANCELLED.name,
                    "updatedAt" to now
                )
            )

            transaction.update(
                bedRef,
                mapOf(
                    "status" to "AVAILABLE",
                    "activeBookingId" to FieldValue.delete(),
                    "lockedByStudentId" to FieldValue.delete(),
                    "updatedAt" to now
                )
            )

            true
        }.await()
    }
}