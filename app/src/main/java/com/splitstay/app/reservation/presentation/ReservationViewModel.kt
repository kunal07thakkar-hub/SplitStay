package com.splitstay.app.reservation.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.ListenerRegistration
import com.splitstay.app.reservation.data.Reservation
import com.splitstay.app.reservation.data.ReservationRepository
import com.splitstay.app.reservation.data.ReservationRequest
import com.splitstay.app.reservation.data.StayExtension
import com.splitstay.app.reservation.data.StaySettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ReservationUiState(
    val reservations: List<Reservation> = emptyList(),
    val extensions: List<StayExtension> = emptyList(),
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val error: String? = null,
    val message: String? = null
)

class ReservationViewModel(
    private val repository: ReservationRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReservationUiState())
    val uiState: StateFlow<ReservationUiState> = _uiState.asStateFlow()

    private var reservationListener: ListenerRegistration? = null
    private var extensionListener: ListenerRegistration? = null

    fun observeStudentReservations() {
        observeReservations(student = true)
    }

    fun observeOwnerReservations() {
        observeReservations(student = false)
    }

    private fun observeReservations(student: Boolean) {
        reservationListener?.remove()

        _uiState.value = _uiState.value.copy(
            isLoading = true,
            error = null
        )

        reservationListener = if (student) {
            repository.observeStudentReservations(
                onChange = {
                    _uiState.value = _uiState.value.copy(
                        reservations = it,
                        isLoading = false
                    )
                },
                onError = ::onError
            )
        } else {
            repository.observeOwnerReservations(
                onChange = {
                    _uiState.value = _uiState.value.copy(
                        reservations = it,
                        isLoading = false
                    )
                },
                onError = ::onError
            )
        }
    }

    fun observeStudentExtensions() {
        observeExtensions(student = true)
    }

    fun observeOwnerExtensions() {
        observeExtensions(student = false)
    }

    private fun observeExtensions(student: Boolean) {
        extensionListener?.remove()

        _uiState.value = _uiState.value.copy(
            isLoading = true,
            error = null
        )

        extensionListener = if (student) {
            repository.observeStudentExtensions(
                onChange = {
                    _uiState.value = _uiState.value.copy(
                        extensions = it,
                        isLoading = false
                    )
                },
                onError = ::onError
            )
        } else {
            repository.observeOwnerExtensions(
                onChange = {
                    _uiState.value = _uiState.value.copy(
                        extensions = it,
                        isLoading = false
                    )
                },
                onError = ::onError
            )
        }
    }

    private fun onError(message: String) {
        _uiState.value = _uiState.value.copy(
            isLoading = false,
            error = message
        )
    }

    fun createRequest(request: ReservationRequest) {
        execute("Reservation request submitted.") {
            repository.createRequest(request)
        }
    }

    fun updatePendingReservation(
        reservationId: String,
        moveInDate: String,
        stayDurationMonths: Int
    ) {
        execute("Pending reservation updated.") {
            repository.updatePendingReservation(
                reservationId = reservationId,
                moveInDate = moveInDate,
                stayDurationMonths = stayDurationMonths
            )
        }
    }

    fun confirm(id: String) {
        execute("Reservation confirmed. The dates are now protected.") {
            repository.confirmReservation(id)
        }
    }

    fun reject(id: String) {
        execute("Reservation request rejected.") {
            repository.rejectReservation(id)
        }
    }

    fun cancel(id: String) {
        execute("Pending reservation cancelled.") {
            repository.cancelPendingReservation(id)
        }
    }

    fun saveSettings(settings: StaySettings) {
        execute("Stay settings saved.") {
            repository.saveStaySettings(settings)
        }
    }

    fun loadSettings(
        propertyId: String,
        onLoaded: (StaySettings) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                repository.getStaySettings(propertyId)
            }.onSuccess(onLoaded)
                .onFailure {
                    _uiState.value = _uiState.value.copy(
                        error = it.message
                    )
                }
        }
    }

    fun requestExtension(
        reservationId: String,
        requestedCheckoutDate: String,
        additionalRent: Double
    ) {
        execute("Extension request submitted.") {
            repository.createExtensionRequest(
                reservationId = reservationId,
                requestedCheckoutDate = requestedCheckoutDate,
                additionalRent = additionalRent
            )
        }
    }

    fun updatePendingExtension(
        extensionId: String,
        requestedCheckoutDate: String,
        additionalRent: Double
    ) {
        execute("Pending extension request updated.") {
            repository.updatePendingExtension(
                extensionId = extensionId,
                requestedCheckoutDate = requestedCheckoutDate,
                additionalRent = additionalRent
            )
        }
    }

    fun cancelPendingExtension(extensionId: String) {
        execute("Pending extension request cancelled.") {
            repository.cancelPendingExtension(extensionId)
        }
    }

    fun approveExtension(extensionId: String) {
        execute("Stay extension approved.") {
            repository.decideExtension(
                extensionId = extensionId,
                approve = true
            )
        }
    }

    fun rejectExtension(extensionId: String) {
        execute("Stay extension rejected.") {
            repository.decideExtension(
                extensionId = extensionId,
                approve = false
            )
        }
    }

    private fun execute(
        success: String,
        action: suspend () -> Unit
    ) {
        if (_uiState.value.isSubmitting) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isSubmitting = true,
                error = null,
                message = null
            )

            runCatching {
                action()
            }.onSuccess {
                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    message = success
                )
            }.onFailure {
                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    error = it.message ?: "Something went wrong."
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

    override fun onCleared() {
        reservationListener?.remove()
        extensionListener?.remove()
        super.onCleared()
    }
}

class ReservationViewModelFactory(
    private val repository: ReservationRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(
        modelClass: Class<T>
    ): T {
        require(
            modelClass.isAssignableFrom(
                ReservationViewModel::class.java
            )
        )

        return ReservationViewModel(repository) as T
    }
}