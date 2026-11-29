package com.splitstay.app.reservation.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.google.firebase.firestore.ListenerRegistration
import com.splitstay.app.reservation.data.Reservation
import com.splitstay.app.reservation.data.ReservationRepository
import com.splitstay.app.reservation.data.ReservationRequest
import com.splitstay.app.reservation.data.StaySettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ReservationUiState(
    val reservations: List<Reservation> = emptyList(),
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

    private var listener: ListenerRegistration? = null

    fun observeStudentReservations() = observe(true)

    fun observeOwnerReservations() = observe(false)

    private fun observe(student: Boolean) {
        listener?.remove()

        _uiState.value = _uiState.value.copy(
            isLoading = true,
            error = null
        )

        listener = if (student) {
            repository.observeStudentReservations(
                ::onReservations,
                ::onError
            )
        } else {
            repository.observeOwnerReservations(
                ::onReservations,
                ::onError
            )
        }
    }

    private fun onReservations(items: List<Reservation>) {
        _uiState.value = _uiState.value.copy(
            reservations = items,
            isLoading = false
        )
    }

    private fun onError(message: String) {
        _uiState.value = _uiState.value.copy(
            isLoading = false,
            error = message
        )
    }

    fun createRequest(request: ReservationRequest) =
        execute("Reservation request submitted.") {
            repository.createRequest(request)
        }

    fun confirm(id: String) =
        execute("Reservation confirmed. The dates are now protected.") {
            repository.confirmReservation(id)
        }

    fun reject(id: String) =
        execute("Reservation request rejected.") {
            repository.rejectReservation(id)
        }

    fun cancel(id: String) =
        execute("Pending reservation cancelled.") {
            repository.cancelPendingReservation(id)
        }

    fun saveSettings(settings: StaySettings) =
        execute("Stay settings saved.") {
            repository.saveStaySettings(settings)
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

    private fun execute(
        success: String,
        action: suspend () -> Unit
    ) {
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
        listener?.remove()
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