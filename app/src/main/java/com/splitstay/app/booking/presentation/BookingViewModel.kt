package com.splitstay.app.booking.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.splitstay.app.booking.data.Booking
import com.splitstay.app.booking.data.BookingRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BookingUiState(
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val bookings: List<Booking> = emptyList(),
    val error: String? = null,
    val message: String? = null
)

class BookingViewModel(
    private val repository: BookingRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookingUiState())
    val uiState: StateFlow<BookingUiState> = _uiState.asStateFlow()

    private var observationJob: Job? = null

    fun requestBooking(
        propertyId: String,
        roomId: String,
        bedId: String,
        moveInDate: String
    ) {
        if (_uiState.value.isSubmitting) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isSubmitting = true,
                error = null,
                message = null
            )

            try {
                repository.requestBooking(
                    propertyId = propertyId,
                    roomId = roomId,
                    bedId = bedId,
                    moveInDate = moveInDate
                )

                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    message = "Booking request sent successfully."
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    error = e.message ?: "Unable to submit booking request."
                )
            }
        }
    }

    fun requestMoveOut(
        bookingId: String,
        moveOutDate: String
    ) {
        if (_uiState.value.isSubmitting) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isSubmitting = true,
                error = null,
                message = null
            )

            try {
                repository.requestMoveOut(
                    bookingId = bookingId,
                    requestedMoveOutDate = moveOutDate
                )

                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    message = "Move-out request sent to the owner."
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    error = e.message ?: "Unable to submit move-out request."
                )
            }
        }
    }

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

    fun approveBooking(bookingId: String) {
        updateBookingDecision(bookingId, approve = true)
    }

    fun rejectBooking(bookingId: String) {
        updateBookingDecision(bookingId, approve = false)
    }

    private fun updateBookingDecision(
        bookingId: String,
        approve: Boolean
    ) {
        if (_uiState.value.isSubmitting) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isSubmitting = true,
                error = null,
                message = null
            )

            try {
                if (approve) {
                    repository.approveBooking(bookingId)
                } else {
                    repository.rejectBooking(bookingId)
                }

                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    message = if (approve) {
                        "Booking approved successfully."
                    } else {
                        "Booking rejected. Bed is available again."
                    }
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    error = e.message ?: "Unable to update booking."
                )
            }
        }
    }

    fun approveMoveOutRequest(bookingId: String) {
        updateMoveOutDecision(bookingId, approve = true)
    }

    fun rejectMoveOutRequest(bookingId: String) {
        updateMoveOutDecision(bookingId, approve = false)
    }

    private fun updateMoveOutDecision(
        bookingId: String,
        approve: Boolean
    ) {
        if (_uiState.value.isSubmitting) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isSubmitting = true,
                error = null,
                message = null
            )

            try {
                if (approve) {
                    repository.approveMoveOutRequest(bookingId)
                } else {
                    repository.rejectMoveOutRequest(bookingId)
                }

                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    message = if (approve) {
                        "Move-out request approved."
                    } else {
                        "Move-out request rejected. The booking remains active."
                    }
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    error = e.message ?: "Unable to update move-out request."
                )
            }
        }
    }

    fun cancelBooking(bookingId: String) {
        if (_uiState.value.isSubmitting) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isSubmitting = true,
                error = null,
                message = null
            )

            try {
                repository.cancelBooking(bookingId)

                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    message = "Booking cancelled. Bed is available again."
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    error = e.message ?: "Unable to cancel booking."
                )
            }
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(
            error = null,
            message = null
        )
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