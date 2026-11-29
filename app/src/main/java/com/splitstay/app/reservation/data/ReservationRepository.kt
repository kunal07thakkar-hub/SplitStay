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

class ReservationRepository(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun uid(): String = auth.currentUser?.uid
        ?: throw IllegalStateException("Please sign in again.")

    private suspend fun profile(): UserProfile {
        val id = uid()
        val snapshot = firestore.collection("users").document(id).get().await()

        return snapshot.toObject(UserProfile::class.java)
            ?: throw IllegalStateException("Your user profile could not be found.")
    }

    private suspend fun requireStudent() {
        val p = profile()

        check(p.role == "STUDENT" && p.accountStatus == "ACTIVE") {
            "An active student account is required."
        }
    }

    private suspend fun requireOwner() {
        val p = profile()

        check(p.role == "OWNER" && p.accountStatus == "APPROVED") {
            "Only an approved property owner can manage stay settings."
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
                        snapshot?.documents.orEmpty().mapNotNull {
                            it.toObject(Reservation::class.java)
                                ?.copy(id = it.id)
                        }.sortedByDescending {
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
                        snapshot?.documents.orEmpty().mapNotNull {
                            it.toObject(Reservation::class.java)
                                ?.copy(id = it.id)
                        }.sortedByDescending {
                            it.createdAt?.seconds ?: 0L
                        }
                    )
                }
            }
    }

    suspend fun saveStaySettings(settings: StaySettings) {
        requireOwner()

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

        val property = firestore.collection("properties")
            .document(settings.propertyId)
            .get()
            .await()

        check(
            property.exists() &&
                    property.getString("ownerUid") == uid()
        ) {
            "You can only configure a property that belongs to you."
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

    suspend fun getStaySettings(propertyId: String): StaySettings {
        val snapshot = firestore.collection("staySettings")
            .document(propertyId)
            .get()
            .await()

        return snapshot.toObject(StaySettings::class.java)
            ?: StaySettings(propertyId = propertyId)
    }

    suspend fun createRequest(request: ReservationRequest) {
        requireStudent()

        val moveIn = LocalDate.parse(request.moveInDate)
        val checkout = moveIn.plusMonths(
            request.stayDurationMonths.toLong()
        )
        val blockedUntil = checkout.plusDays(1)

        require(!moveIn.isBefore(LocalDate.now())) {
            "Move-in date cannot be in the past."
        }

        require(request.stayDurationMonths in 1..24) {
            "Stay duration must be between 1 and 24 months."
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

        check(
            property.exists() &&
                    room.exists() &&
                    bed.exists()
        ) {
            "The selected bed is no longer available."
        }

        check(bed.getString("status") == "AVAILABLE") {
            "Only beds currently marked Available can receive future reservation requests in this milestone."
        }

        val settings = getStaySettings(request.propertyId)

        check(
            request.stayDurationMonths in
                    settings.minimumStayMonths..settings.maximumStayMonths &&
                    request.stayDurationMonths in settings.offeredDurationsMonths
        ) {
            "This stay duration is not offered by the property."
        }

        val p = profile()

        val reservationRef = firestore.collection("reservations")
            .document()

        val reservation = Reservation(
            id = reservationRef.id,
            studentId = uid(),
            studentName = p.fullName,
            studentEmail = p.email,
            studentPhone = p.phoneNumber,
            ownerId = property.getString("ownerUid").orEmpty(),
            propertyId = request.propertyId,
            propertyName = request.propertyName,
            roomId = request.roomId,
            roomNumber = request.roomNumber,
            bedId = request.bedId,
            bedNumber = request.bedNumber,
            monthlyRent = request.monthlyRent,
            moveInDate = moveIn.toString(),
            plannedCheckoutDate = checkout.toString(),
            blockedUntilDate = blockedUntil.toString(),
            stayDurationMonths = request.stayDurationMonths,
            status = ReservationStatus.PENDING.name,
            createdAt = Timestamp.now(),
            updatedAt = Timestamp.now()
        )

        reservationRef.set(reservation).await()
    }

    suspend fun confirmReservation(reservationId: String) {
        requireOwner()

        val reservationRef = firestore.collection("reservations")
            .document(reservationId)

        val snapshot = reservationRef.get().await()

        check(snapshot.exists()) {
            "Reservation request not found."
        }

        val request = snapshot.toObject(Reservation::class.java)
            ?: throw IllegalStateException("Reservation data is invalid.")

        check(
            request.ownerId == uid() &&
                    request.status == ReservationStatus.PENDING.name
        ) {
            "This request cannot be confirmed."
        }

        val bedRef = firestore.collection("properties")
            .document(request.propertyId)
            .collection("rooms")
            .document(request.roomId)
            .collection("beds")
            .document(request.bedId)

        val scheduleRef = firestore.collection("bedSchedules")
            .document(
                "${request.propertyId}_${request.roomId}_${request.bedId}"
            )

        firestore.runTransaction { transaction ->

            val currentReservation = transaction.get(reservationRef)
            val bed = transaction.get(bedRef)
            val schedule = transaction.get(scheduleRef)

            check(
                currentReservation.getString("status") ==
                        ReservationStatus.PENDING.name
            ) {
                "This request has already been processed."
            }

            check(currentReservation.getString("ownerId") == uid()) {
                "You do not own this reservation."
            }

            check(
                bed.exists() &&
                        bed.getString("status") == "AVAILABLE"
            ) {
                "This bed is not currently available for a future reservation."
            }

            val moveIn = LocalDate.parse(request.moveInDate)
            val blockedUntil = LocalDate.parse(request.blockedUntilDate)

            val ranges = (
                    schedule.get("ranges") as? List<*>
                    )?.mapNotNull {
                    it as? Map<*, *>
                }.orEmpty()

            val conflict = ranges.any { range ->

                val existingStart = LocalDate.parse(
                    range["moveInDate"] as String
                )

                val existingEnd = LocalDate.parse(
                    range["blockedUntilDate"] as String
                )

                moveIn.isBefore(existingEnd) &&
                        existingStart.isBefore(blockedUntil)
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

            val existingRanges = ranges.map { range ->
                range.entries.associate {
                    it.key.toString() to it.value
                }
            }

            transaction.set(
                scheduleRef,
                mapOf(
                    "propertyId" to request.propertyId,
                    "roomId" to request.roomId,
                    "bedId" to request.bedId,
                    "ranges" to (existingRanges + newRange),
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

        val ref = firestore.collection("reservations")
            .document(reservationId)

        firestore.runTransaction { transaction ->

            val doc = transaction.get(ref)

            check(
                doc.getString("ownerId") == uid() &&
                        doc.getString("status") ==
                        ReservationStatus.PENDING.name
            ) {
                "This request cannot be rejected."
            }

            transaction.update(
                ref,
                "status",
                ReservationStatus.REJECTED.name
            )

            transaction.update(
                ref,
                "updatedAt",
                FieldValue.serverTimestamp()
            )

            null
        }.await()
    }

    suspend fun cancelPendingReservation(reservationId: String) {
        requireStudent()

        val ref = firestore.collection("reservations")
            .document(reservationId)

        firestore.runTransaction { transaction ->

            val doc = transaction.get(ref)

            check(
                doc.getString("studentId") == uid() &&
                        doc.getString("status") ==
                        ReservationStatus.PENDING.name
            ) {
                "Only your pending reservation can be cancelled."
            }

            transaction.update(
                ref,
                "status",
                ReservationStatus.CANCELLED.name
            )

            transaction.update(
                ref,
                "updatedAt",
                FieldValue.serverTimestamp()
            )

            null
        }.await()
    }
}