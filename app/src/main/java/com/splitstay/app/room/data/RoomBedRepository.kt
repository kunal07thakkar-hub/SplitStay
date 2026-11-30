
package com.splitstay.app.room.data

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

class RoomBedRepository(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun currentUid(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in again.")

    private suspend fun verifyOwner(propertyId: String): String {
        val user = auth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        user.reload().await()

        if (!user.isEmailVerified) {
            throw IllegalStateException("Please verify your email.")
        }

        val uid = user.uid
        val profile = firestore.collection("users")
            .document(uid)
            .get()
            .await()

        if (profile.getString("role") != "OWNER" ||
            profile.getString("accountStatus") != "APPROVED"
        ) {
            throw IllegalStateException("Only approved owners can manage rooms.")
        }

        val property = firestore.collection("properties")
            .document(propertyId)
            .get()
            .await()

        if (property.getString("ownerUid") != uid) {
            throw IllegalStateException("You do not own this property.")
        }

        return uid
    }

    private suspend fun verifyStudent(propertyId: String): String {
        val user = auth.currentUser
            ?: throw IllegalStateException("Please sign in again.")

        user.reload().await()
        user.getIdToken(true).await()

        if (!user.isEmailVerified) {
            throw IllegalStateException("Please verify your email.")
        }

        val uid = user.uid
        val profile = firestore.collection("users")
            .document(uid)
            .get()
            .await()

        if (profile.getString("role") != "STUDENT" ||
            profile.getString("accountStatus") != "ACTIVE"
        ) {
            throw IllegalStateException(
                "An active student account is required to view availability."
            )
        }

        val property = firestore.collection("properties")
            .document(propertyId)
            .get()
            .await()

        val ownerUid = property.getString("ownerUid")
            ?: throw IllegalStateException("Property not found.")

        return ownerUid
    }

    private fun safeDocumentId(number: String): String =
        number.trim()
            .uppercase()
            .replace(Regex("[^A-Z0-9_-]"), "_")

    private fun roomsCollection(propertyId: String) =
        firestore.collection("properties")
            .document(propertyId)
            .collection("rooms")

    private fun bedsCollection(propertyId: String, roomId: String) =
        roomsCollection(propertyId)
            .document(roomId)
            .collection("beds")

    /*
     * Lazy availability release.
     *
     * A bed becomes available on the day after the approved/actual
     * move-out date. This check runs when a bed list is opened.
     *
     * It uses the activeBookingId on the bed and verifies the matching
     * booking inside a transaction before releasing anything.
     */
    private suspend fun releaseDueBeds(
        propertyId: String,
        roomId: String
    ) {
        val today = LocalDate.now()

        val beds = bedsCollection(propertyId, roomId)
            .whereEqualTo("status", BedStatus.OCCUPIED.name)
            .get()
            .await()

        for (bedDocument in beds.documents) {
            val expectedAvailableDate =
                bedDocument.getString("expectedAvailableDate").orEmpty()

            if (expectedAvailableDate.isBlank()) continue

            val dueDate = runCatching {
                LocalDate.parse(expectedAvailableDate)
            }.getOrNull() ?: continue

            if (dueDate.isAfter(today)) continue

            val bedRef = bedDocument.reference

            runCatching {
                firestore.runTransaction { transaction ->
                    val currentBed = transaction.get(bedRef)

                    if (!currentBed.exists() ||
                        currentBed.getString("status") != BedStatus.OCCUPIED.name
                    ) {
                        return@runTransaction false
                    }

                    val activeBookingId =
                        currentBed.getString("activeBookingId").orEmpty()

                    if (activeBookingId.isBlank()) {
                        return@runTransaction false
                    }

                    val currentExpectedDate =
                        currentBed.getString("expectedAvailableDate").orEmpty()

                    val currentDueDate = runCatching {
                        LocalDate.parse(currentExpectedDate)
                    }.getOrNull() ?: return@runTransaction false

                    if (currentDueDate.isAfter(today)) {
                        return@runTransaction false
                    }

                    val bookingRef = firestore.collection("bookings")
                        .document(activeBookingId)

                    val booking = transaction.get(bookingRef)

                    if (!booking.exists()) {
                        return@runTransaction false
                    }

                    val bookingStatus =
                        booking.getString("status").orEmpty()

                    val eligibleBooking =
                        bookingStatus == "APPROVED" ||
                                bookingStatus == "COMPLETED"

                    val bookingAvailableDate =
                        booking.getString("bedAvailableFrom").orEmpty()

                    val bookingDueDate = runCatching {
                        LocalDate.parse(bookingAvailableDate)
                    }.getOrNull()

                    if (!eligibleBooking ||
                        bookingDueDate == null ||
                        bookingDueDate.isAfter(today) ||
                        booking.getString("propertyId") != propertyId ||
                        booking.getString("roomId") != roomId ||
                        booking.getString("bedId") != bedDocument.id
                    ) {
                        return@runTransaction false
                    }

                    val now = Timestamp.now()

                    transaction.update(
                        bedRef,
                        mapOf(
                            "status" to BedStatus.AVAILABLE.name,
                            "activeBookingId" to FieldValue.delete(),
                            "lockedByStudentId" to FieldValue.delete(),
                            "expectedAvailableDate" to "",
                            "updatedAt" to now
                        )
                    )

                    if (bookingStatus != "COMPLETED") {
                        transaction.update(
                            bookingRef,
                            mapOf(
                                "status" to "COMPLETED",
                                "updatedAt" to now
                            )
                        )
                    }

                    true
                }.await()
            }
        }
    }

    private fun mapBed(doc: com.google.firebase.firestore.DocumentSnapshot): Bed =
        Bed(
            id = doc.id,
            ownerUid = doc.getString("ownerUid").orEmpty(),
            bedNumber = doc.getString("bedNumber").orEmpty(),
            status = doc.getString("status") ?: BedStatus.AVAILABLE.name,
            monthlyRent = doc.getDouble("monthlyRent") ?: 0.0,
            expectedAvailableDate =
                doc.getString("expectedAvailableDate").orEmpty(),
            activeBookingId = doc.getString("activeBookingId").orEmpty(),
            lockedByStudentId = doc.getString("lockedByStudentId").orEmpty()
        )

    // ---------------------------------------------------------
    // OWNER: OBSERVE ROOMS
    // ---------------------------------------------------------

    fun observeRooms(propertyId: String): Flow<List<Room>> = callbackFlow {
        var registration: ListenerRegistration? = null

        try {
            verifyOwner(propertyId)

            registration = roomsCollection(propertyId)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val rooms = snapshot?.documents.orEmpty()
                        .map { doc ->
                            Room(
                                id = doc.id,
                                ownerUid = doc.getString("ownerUid").orEmpty(),
                                roomNumber = doc.getString("roomNumber").orEmpty(),
                                floor = doc.getString("floor").orEmpty(),
                                roomType = doc.getString("roomType").orEmpty(),
                                capacity = (doc.getLong("capacity") ?: 1L).toInt(),
                                description = doc.getString("description").orEmpty()
                            )
                        }
                        .sortedBy { it.roomNumber }

                    trySend(rooms)
                }
        } catch (e: Exception) {
            close(e)
        }

        awaitClose { registration?.remove() }
    }

    // ---------------------------------------------------------
    // OWNER: OBSERVE BEDS
    // ---------------------------------------------------------

    fun observeBeds(
        propertyId: String,
        roomId: String
    ): Flow<List<Bed>> = callbackFlow {
        var registration: ListenerRegistration? = null

        try {
            verifyOwner(propertyId)
            releaseDueBeds(propertyId, roomId)

            registration = bedsCollection(propertyId, roomId)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val beds = snapshot?.documents.orEmpty()
                        .map(::mapBed)
                        .sortedBy { it.bedNumber }

                    trySend(beds)
                }
        } catch (e: Exception) {
            close(e)
        }

        awaitClose { registration?.remove() }
    }

    // ---------------------------------------------------------
    // STUDENT: OBSERVE ROOMS
    // ---------------------------------------------------------

    fun observeStudentRooms(propertyId: String): Flow<List<Room>> = callbackFlow {
        var registration: ListenerRegistration? = null

        try {
            val ownerUid = verifyStudent(propertyId)

            registration = roomsCollection(propertyId)
                .whereEqualTo("ownerUid", ownerUid)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val rooms = snapshot?.documents.orEmpty()
                        .map { doc ->
                            Room(
                                id = doc.id,
                                ownerUid = doc.getString("ownerUid").orEmpty(),
                                roomNumber = doc.getString("roomNumber").orEmpty(),
                                floor = doc.getString("floor").orEmpty(),
                                roomType = doc.getString("roomType").orEmpty(),
                                capacity = (doc.getLong("capacity") ?: 1L).toInt(),
                                description = doc.getString("description").orEmpty()
                            )
                        }
                        .sortedBy { it.roomNumber }

                    trySend(rooms)
                }
        } catch (e: Exception) {
            close(e)
        }

        awaitClose { registration?.remove() }
    }

    // ---------------------------------------------------------
    // STUDENT: OBSERVE BEDS
    // ---------------------------------------------------------

    fun observeStudentBeds(
        propertyId: String,
        roomId: String
    ): Flow<List<Bed>> = callbackFlow {
        var registration: ListenerRegistration? = null

        try {
            val ownerUid = verifyStudent(propertyId)

            // Release due beds before showing availability to the student.
            releaseDueBeds(propertyId, roomId)

            registration = bedsCollection(propertyId, roomId)
                .whereEqualTo("ownerUid", ownerUid)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }

                    val beds = snapshot?.documents.orEmpty()
                        .map(::mapBed)
                        .sortedBy { it.bedNumber }

                    trySend(beds)
                }
        } catch (e: Exception) {
            close(e)
        }

        awaitClose { registration?.remove() }
    }

    // ---------------------------------------------------------
    // OWNER: ADD ROOM
    // ---------------------------------------------------------

    suspend fun addRoom(
        propertyId: String,
        draft: RoomDraft
    ) {
        val uid = verifyOwner(propertyId)
        val roomId = safeDocumentId(draft.roomNumber)

        require(roomId.isNotBlank()) { "Enter a valid room number." }
        require(draft.capacity > 0) { "Room capacity must be at least 1." }

        val roomRef = roomsCollection(propertyId).document(roomId)

        firestore.runTransaction { transaction ->
            val existing = transaction.get(roomRef)

            if (existing.exists()) {
                throw IllegalStateException("This room number already exists.")
            }

            val now = Timestamp.now()

            transaction.set(
                roomRef,
                mapOf(
                    "ownerUid" to uid,
                    "roomNumber" to draft.roomNumber.trim(),
                    "floor" to draft.floor.trim(),
                    "roomType" to draft.roomType.trim(),
                    "capacity" to draft.capacity,
                    "description" to draft.description.trim(),
                    "createdAt" to now,
                    "updatedAt" to now
                )
            )
        }.await()
    }

    // ---------------------------------------------------------
    // OWNER: UPDATE ROOM
    // ---------------------------------------------------------

    suspend fun updateRoom(
        propertyId: String,
        room: Room,
        draft: RoomDraft
    ) {
        verifyOwner(propertyId)

        require(room.id.isNotBlank()) { "Invalid room." }
        require(draft.capacity > 0) { "Room capacity must be at least 1." }

        roomsCollection(propertyId)
            .document(room.id)
            .update(
                mapOf(
                    "floor" to draft.floor.trim(),
                    "roomType" to draft.roomType.trim(),
                    "capacity" to draft.capacity,
                    "description" to draft.description.trim(),
                    "updatedAt" to Timestamp.now()
                )
            ).await()
    }

    // ---------------------------------------------------------
    // OWNER: DELETE ROOM
    // ---------------------------------------------------------

    suspend fun deleteRoom(
        propertyId: String,
        roomId: String
    ) {
        verifyOwner(propertyId)

        val roomRef = roomsCollection(propertyId).document(roomId)
        val beds = roomRef.collection("beds").get().await()

        if (!beds.isEmpty) {
            throw IllegalStateException(
                "Remove all beds from this room before deleting it."
            )
        }

        roomRef.delete().await()
    }

    // ---------------------------------------------------------
    // OWNER: ADD BED
    // ---------------------------------------------------------

    suspend fun addBed(
        propertyId: String,
        roomId: String,
        draft: BedDraft
    ) {
        val uid = verifyOwner(propertyId)
        val bedId = safeDocumentId(draft.bedNumber)

        require(bedId.isNotBlank()) { "Enter a valid bed number." }
        require(draft.monthlyRent >= 0) { "Rent cannot be negative." }

        val roomRef = roomsCollection(propertyId).document(roomId)
        val bedRef = bedsCollection(propertyId, roomId).document(bedId)

        firestore.runTransaction { transaction ->
            val room = transaction.get(roomRef)

            if (!room.exists() || room.getString("ownerUid") != uid) {
                throw IllegalStateException("Room not found or not owned by you.")
            }

            val existing = transaction.get(bedRef)

            if (existing.exists()) {
                throw IllegalStateException("This bed number already exists.")
            }

            val now = Timestamp.now()

            transaction.set(
                bedRef,
                mapOf(
                    "ownerUid" to uid,
                    "bedNumber" to draft.bedNumber.trim(),
                    "status" to BedStatus.AVAILABLE.name,
                    "monthlyRent" to draft.monthlyRent,
                    "expectedAvailableDate" to "",
                    "createdAt" to now,
                    "updatedAt" to now
                )
            )
        }.await()
    }

    // ---------------------------------------------------------
    // OWNER: UPDATE BED STATUS
    // ---------------------------------------------------------

    suspend fun updateBedStatus(
        propertyId: String,
        roomId: String,
        bedId: String,
        status: BedStatus
    ) {
        verifyOwner(propertyId)

        if (status != BedStatus.AVAILABLE &&
            status != BedStatus.NOTICE
        ) {
            throw IllegalStateException(
                "Beds can only be manually marked Available or Notice. Booking status is managed by the booking system."
            )
        }

        val bedRef = bedsCollection(propertyId, roomId).document(bedId)

        firestore.runTransaction { transaction ->
            val bed = transaction.get(bedRef)

            if (!bed.exists()) {
                throw IllegalStateException("Bed not found.")
            }

            val currentStatus = bed.getString("status").orEmpty()
            val activeBookingId = bed.getString("activeBookingId").orEmpty()

            if (currentStatus == BedStatus.LOCKED.name ||
                currentStatus == BedStatus.OCCUPIED.name ||
                activeBookingId.isNotBlank()
            ) {
                throw IllegalStateException(
                    "This bed is linked to an active booking and cannot be manually changed."
                )
            }

            transaction.update(
                bedRef,
                mapOf(
                    "status" to status.name,
                    "expectedAvailableDate" to "",
                    "updatedAt" to Timestamp.now()
                )
            )
            true
        }.await()
    }

    // ---------------------------------------------------------
    // OWNER: DELETE BED
    // ---------------------------------------------------------

    suspend fun deleteBed(
        propertyId: String,
        roomId: String,
        bedId: String
    ) {
        verifyOwner(propertyId)

        val bedRef = bedsCollection(propertyId, roomId).document(bedId)

        firestore.runTransaction { transaction ->
            val bed = transaction.get(bedRef)

            if (!bed.exists()) {
                throw IllegalStateException("Bed not found.")
            }

            val status = bed.getString("status").orEmpty()
            val activeBookingId = bed.getString("activeBookingId").orEmpty()

            if (status != BedStatus.AVAILABLE.name ||
                activeBookingId.isNotBlank()
            ) {
                throw IllegalStateException(
                    "Only an available bed with no active booking can be deleted."
                )
            }

            transaction.delete(bedRef)
            true
        }.await()
    }
}
