
package com.splitstay.app.booking.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.splitstay.app.booking.data.BedInquiry
import com.splitstay.app.booking.data.BedInquiryStatus
import com.splitstay.app.booking.data.Booking
import com.splitstay.app.booking.data.BookingRepository
import com.splitstay.app.booking.data.BookingStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private data class BedInquiryObservationKey(
    val propertyId: String,
    val roomId: String,
    val bedId: String
)

data class BookingUiState(
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val bookings: List<Booking> = emptyList(),
    val error: String? = null,
    val message: String? = null,

    // Exact selected-bed inquiries used by Room & Bed Management.
    val bedInquiries: List<BedInquiry> = emptyList(),
    val isLoadingInquiries: Boolean = false,
    val inquiryError: String? = null,

    // Owner-wide inquiries used by Booking Requests.
    // These are the same Firestore documents as bedInquiries.
    val ownerBedInquiries: List<BedInquiry> = emptyList(),
    val isLoadingOwnerInquiries: Boolean = false,
    val ownerInquiryError: String? = null
)

class BookingViewModel(
    private val repository: BookingRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookingUiState())
    val uiState: StateFlow<BookingUiState> = _uiState.asStateFlow()

    private var observationJob: Job? = null
    private var inquiryObservationJob: Job? = null
    private var ownerInquiryObservationJob: Job? = null

    private fun startSubmission() {
        _uiState.value = _uiState.value.copy(
            isSubmitting = true,
            error = null,
            message = null
        )
    }

    private fun submissionSuccess(message: String) {
        _uiState.value = _uiState.value.copy(
            isSubmitting = false,
            message = message,
            error = null
        )
    }

    private fun submissionFailure(
        exception: Exception,
        fallback: String
    ) {
        _uiState.value = _uiState.value.copy(
            isSubmitting = false,
            error = exception.message ?: fallback
        )
    }

    private fun submit(
        fallback: String,
        success: String,
        action: suspend () -> Unit
    ) {
        if (_uiState.value.isSubmitting) return

        viewModelScope.launch {
            startSubmission()

            try {
                action()
                submissionSuccess(success)
            } catch (e: Exception) {
                submissionFailure(e, fallback)
            }
        }
    }

    // ---------------------------------------------------------
    // STUDENT: NORMAL BOOKING
    // ---------------------------------------------------------

    fun requestBooking(
        propertyId: String,
        roomId: String,
        bedId: String,
        moveInDate: String
    ) {
        submit(
            fallback = "Unable to submit booking request.",
            success = "Booking request sent successfully."
        ) {
            repository.requestBooking(
                propertyId = propertyId,
                roomId = roomId,
                bedId = bedId,
                moveInDate = moveInDate
            )
        }
    }

    // ---------------------------------------------------------
    // STUDENT: MOVE-OUT
    // ---------------------------------------------------------

    fun requestMoveOut(
        bookingId: String,
        moveOutDate: String
    ) {
        submit(
            fallback = "Unable to submit move-out request.",
            success = "Move-out request sent to the owner."
        ) {
            repository.requestMoveOut(
                bookingId = bookingId,
                requestedMoveOutDate = moveOutDate
            )
        }
    }

    // ---------------------------------------------------------
    // STUDENT: EXTENSION
    // ---------------------------------------------------------

    fun requestExtension(
        bookingId: String,
        additionalDays: Int
    ) {
        submit(
            fallback = "Unable to submit extension request.",
            success = "Extension request sent to the owner."
        ) {
            repository.requestExtension(
                bookingId = bookingId,
                additionalDays = additionalDays
            )
        }
    }

    // ---------------------------------------------------------
    // OWNER: EARLY VACANCY CONFIRMATION
    // ---------------------------------------------------------

    fun confirmStudentVacated(
        bookingId: String,
        actualVacatedDate: String
    ) {
        submit(
            fallback = "Unable to confirm vacancy.",
            success = "Student vacancy confirmed. The bed will be available from the following day."
        ) {
            repository.confirmStudentVacated(
                bookingId = bookingId,
                actualVacatedDate = actualVacatedDate
            )
        }
    }

    // ---------------------------------------------------------
    // STUDENT: OCCUPIED-BED INQUIRY
    // ---------------------------------------------------------

    fun submitBedInquiry(
        propertyId: String,
        roomId: String,
        bedId: String,
        requestedMoveInDate: String,
        message: String
    ) {
        submit(
            fallback = "Unable to submit your inquiry.",
            success = "Your inquiry has been sent to the owner."
        ) {
            repository.submitBedInquiry(
                propertyId = propertyId,
                roomId = roomId,
                bedId = bedId,
                requestedMoveInDate = requestedMoveInDate,
                message = message
            )
        }
    }

    // ---------------------------------------------------------
    // OWNER: LOAD INQUIRIES FOR ONE EXACT BED
    // ---------------------------------------------------------

    fun observeBedInquiries(
        propertyId: String,
        roomId: String,
        bedId: String
    ) {
        inquiryObservationJob?.cancel()

        inquiryObservationJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoadingInquiries = true,
                inquiryError = null,
                bedInquiries = emptyList()
            )

            try {
                repository.observeBedInquiries(
                    propertyId = propertyId,
                    roomId = roomId,
                    bedId = bedId
                ).collect { inquiries ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingInquiries = false,
                        bedInquiries = inquiries,
                        inquiryError = null
                    )
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoadingInquiries = false,
                    inquiryError = e.message
                        ?: "Unable to load bed inquiries."
                )
            }
        }
    }

    // ---------------------------------------------------------
    // OWNER: LOAD INQUIRIES FOR ALL BEDS WITH OWNER BOOKINGS
    // ---------------------------------------------------------
    //
    // Each listener uses the same exact propertyId + roomId + bedId
    // filters as the Room & Bed Management screen.
    //
    // No new Firestore collection or duplicate request records.
    // ---------------------------------------------------------
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeOwnerBedInquiries() {
        ownerInquiryObservationJob?.cancel()

        ownerInquiryObservationJob = viewModelScope.launch {
            _uiState
                .map { state ->
                    state.bookings
                        .filter { booking ->
                            booking.status == BookingStatus.APPROVED.name ||
                                    booking.status == BookingStatus.COMPLETED.name
                        }
                        .map { booking ->
                            BedInquiryObservationKey(
                                propertyId = booking.propertyId,
                                roomId = booking.roomId,
                                bedId = booking.bedId
                            )
                        }
                        .filter { key ->
                            key.propertyId.isNotBlank() &&
                                    key.roomId.isNotBlank() &&
                                    key.bedId.isNotBlank()
                        }
                        .distinct()
                        .sortedWith(
                            compareBy<BedInquiryObservationKey> { it.propertyId }
                                .thenBy { it.roomId }
                                .thenBy { it.bedId }
                        )
                }
                .distinctUntilChanged()
                .flatMapLatest { bedKeys ->

                    _uiState.value = _uiState.value.copy(
                        isLoadingOwnerInquiries = true,
                        ownerInquiryError = null,
                        ownerBedInquiries = emptyList()
                    )

                    if (bedKeys.isEmpty()) {
                        flowOf(emptyList())
                    } else {
                        val inquiryFlows = bedKeys.map { key ->
                            repository.observeBedInquiries(
                                propertyId = key.propertyId,
                                roomId = key.roomId,
                                bedId = key.bedId
                            )
                        }

                        combine(inquiryFlows) { inquiryLists ->
                            inquiryLists
                                .flatMap { it }
                                .distinctBy { it.id }
                                .sortedByDescending { inquiry ->
                                    inquiry.createdAt?.toDate()?.time ?: 0L
                                }
                        }
                    }
                }
                .catch { exception ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingOwnerInquiries = false,
                        ownerInquiryError = exception.message
                            ?: "Unable to load owner inquiries."
                    )
                }
                .collect { inquiries ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingOwnerInquiries = false,
                        ownerBedInquiries = inquiries,
                        ownerInquiryError = null
                    )
                }
        }
    }

    // ---------------------------------------------------------
    // OWNER: RESPOND TO AN INQUIRY
    // ---------------------------------------------------------

    fun updateBedInquiry(
        inquiryId: String,
        status: BedInquiryStatus,
        ownerReply: String
    ) {
        submit(
            fallback = "Unable to update inquiry.",
            success = "Inquiry updated successfully."
        ) {
            repository.updateBedInquiry(
                inquiryId = inquiryId,
                status = status,
                ownerReply = ownerReply
            )
        }
    }

    // ---------------------------------------------------------
    // STUDENT / OWNER: OBSERVE BOOKINGS
    // ---------------------------------------------------------

    fun observeStudentBookings() {
        observeBookings(isOwner = false)
    }

    fun observeOwnerBookings() {
        observeBookings(isOwner = true)
    }

    private fun observeBookings(isOwner: Boolean) {
        observationJob?.cancel()

        observationJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val bookingFlow = if (isOwner) {
                    repository.observeOwnerBookings()
                } else {
                    repository.observeStudentBookings()
                }

                bookingFlow.collect { bookings ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        bookings = bookings,
                        error = null
                    )
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = e.message ?: "Unable to load bookings."
                )
            }
        }
    }

    // ---------------------------------------------------------
    // OWNER: APPROVE / REJECT BOOKING
    // ---------------------------------------------------------

    fun approveBooking(bookingId: String) {
        submit(
            fallback = "Unable to approve booking.",
            success = "Booking approved successfully."
        ) {
            repository.approveBooking(bookingId)
        }
    }

    fun rejectBooking(bookingId: String) {
        submit(
            fallback = "Unable to reject booking.",
            success = "Booking rejected. The bed is available again."
        ) {
            repository.rejectBooking(bookingId)
        }
    }

    // ---------------------------------------------------------
    // OWNER: APPROVE / REJECT MOVE-OUT
    // ---------------------------------------------------------

    fun approveMoveOutRequest(bookingId: String) {
        submit(
            fallback = "Unable to approve move-out request.",
            success = "Move-out request approved. Expected availability has been updated."
        ) {
            repository.approveMoveOutRequest(bookingId)
        }
    }

    fun rejectMoveOutRequest(bookingId: String) {
        submit(
            fallback = "Unable to reject move-out request.",
            success = "Move-out request rejected. The booking remains active."
        ) {
            repository.rejectMoveOutRequest(bookingId)
        }
    }

    // ---------------------------------------------------------
    // OWNER: APPROVE / REJECT EXTENSION
    // ---------------------------------------------------------

    fun approveExtensionRequest(bookingId: String) {
        submit(
            fallback = "Unable to approve extension request.",
            success = "Extension approved. Expected bed availability has been updated."
        ) {
            repository.approveExtensionRequest(bookingId)
        }
    }

    fun rejectExtensionRequest(bookingId: String) {
        submit(
            fallback = "Unable to reject extension request.",
            success = "Extension request rejected. The previous approved move-out date remains unchanged."
        ) {
            repository.rejectExtensionRequest(bookingId)
        }
    }

    // ---------------------------------------------------------
    // STUDENT: CANCEL PENDING BOOKING
    // ---------------------------------------------------------

    fun cancelBooking(bookingId: String) {
        submit(
            fallback = "Unable to cancel booking.",
            success = "Booking cancelled. The bed is available again."
        ) {
            repository.cancelBooking(bookingId)
        }
    }

    // ---------------------------------------------------------
    // CLEAR UI MESSAGES
    // ---------------------------------------------------------

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(
            error = null,
            message = null,
            inquiryError = null,
            ownerInquiryError = null
        )
    }

    override fun onCleared() {
        observationJob?.cancel()
        inquiryObservationJob?.cancel()
        ownerInquiryObservationJob?.cancel()
        super.onCleared()
    }
}

class BookingViewModelFactory(
    private val repository: BookingRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(BookingViewModel::class.java)) {
            return BookingViewModel(repository) as T
        }

        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
