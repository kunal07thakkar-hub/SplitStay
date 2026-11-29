package com.splitstay.app.navigation

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import androidx.navigation.toRoute
import com.splitstay.app.auth.presentation.AuthViewModel
import com.splitstay.app.booking.presentation.BookingViewModel
import com.splitstay.app.booking.presentation.StudentBookingsScreen
import com.splitstay.app.property.presentation.PropertyViewModel
import com.splitstay.app.reservation.data.ReservationRequest
import com.splitstay.app.reservation.presentation.ReservationViewModel
import com.splitstay.app.reservation.presentation.StudentReservationRequestScreen
import com.splitstay.app.reservation.presentation.StudentReservationsScreen
import com.splitstay.app.reservation.presentation.StudentStayExtensionScreen
import com.splitstay.app.reservation.presentation.StudentStayExtensionsScreen
import com.splitstay.app.room.presentation.RoomBedViewModel
import com.splitstay.app.student.presentation.StudentDashboardScreen
import com.splitstay.app.student.presentation.StudentExploreScreen
import com.splitstay.app.student.presentation.StudentPropertyDetailsScreen
import com.splitstay.app.student.presentation.StudentRoomsScreen
import com.splitstay.app.student.presentation.StudentBedsScreen

fun NavGraphBuilder.studentNavGraph(
    navController: NavHostController,
    authViewModel: AuthViewModel,
    propertyViewModel: PropertyViewModel,
    roomBedViewModel: RoomBedViewModel,
    bookingViewModel: BookingViewModel,
    reservationViewModel: ReservationViewModel
) {
    navigation<StudentGraph>(startDestination = StudentHome) {

        composable<StudentHome> {
            val profile by authViewModel.studentProfile.collectAsState()
            val isLoading by authViewModel.isStudentProfileLoading.collectAsState()
            val errorMessage by authViewModel.studentProfileError.collectAsState()

            LaunchedEffect(Unit) {
                authViewModel.loadStudentProfile()
                bookingViewModel.observeStudentBookings()
            }

            StudentDashboardScreen(
                studentName = profile?.fullName ?: "Student",
                isLoading = isLoading,
                errorMessage = errorMessage,
                onRetry = { authViewModel.loadStudentProfile() },
                onSearchClick = { navController.navigate(StudentExplore) },
                onBookingsClick = { navController.navigate(StudentBookings) },
                onProfileClick = {}
            )
        }

        composable<StudentBookings> {
            StudentBookingsScreen(
                viewModel = bookingViewModel,
                onBack = { navController.popBackStack() }
            )
        }

        composable<StudentReservations> {
            StudentReservationsScreen(
                viewModel = reservationViewModel,
                onBack = { navController.popBackStack() }
            )
        }

        composable<StudentStayExtensions> {
            StudentStayExtensionsScreen(
                viewModel = reservationViewModel,
                onBack = { navController.popBackStack() }
            )
        }

        composable<StudentStayExtensionRoute> { entry ->
            val route = entry.toRoute<StudentStayExtensionRoute>()
            val state by reservationViewModel.uiState.collectAsState()

            LaunchedEffect(Unit) {
                reservationViewModel.observeStudentReservations()
            }

            val reservation = state.reservations.firstOrNull {
                it.id == route.reservationId
            }

            if (reservation != null) {
                StudentStayExtensionScreen(
                    reservation = reservation,
                    viewModel = reservationViewModel,
                    onBack = { navController.popBackStack() }
                )
            } else {
                androidx.compose.material3.Text(
                    "Loading reservation details. Please go back and try again."
                )
            }
        }

        composable<StudentExplore> {
            val properties by propertyViewModel.studentProperties.collectAsState()
            val isLoading by propertyViewModel.isStudentLoading.collectAsState()
            val errorMessage by propertyViewModel.studentErrorMessage.collectAsState()

            LaunchedEffect(Unit) {
                propertyViewModel.observeStudentProperties()
            }

            StudentExploreScreen(
                properties = properties,
                isLoading = isLoading,
                errorMessage = errorMessage,
                onRetry = { propertyViewModel.retryStudentLoading() },
                onBack = { navController.popBackStack() },
                onPropertyClick = { propertyId ->
                    navController.navigate(StudentPropertyDetails(propertyId))
                }
            )
        }

        composable<StudentPropertyDetails> { entry ->
            val route = entry.toRoute<StudentPropertyDetails>()
            val properties by propertyViewModel.studentProperties.collectAsState()
            val isLoading by propertyViewModel.isStudentLoading.collectAsState()
            val errorMessage by propertyViewModel.studentErrorMessage.collectAsState()

            val selectedProperty = properties.firstOrNull {
                it.id == route.propertyId
            }

            StudentPropertyDetailsScreen(
                property = selectedProperty,
                isLoading = isLoading,
                errorMessage = errorMessage,
                onBack = { navController.popBackStack() },
                onRetry = { propertyViewModel.retryStudentLoading() },
                onViewRooms = {
                    navController.navigate(StudentRooms(route.propertyId))
                }
            )
        }

        composable<StudentRooms> { entry ->
            val route = entry.toRoute<StudentRooms>()
            val properties by propertyViewModel.studentProperties.collectAsState()
            val rooms by roomBedViewModel.studentRooms.collectAsState()
            val isLoading by roomBedViewModel.isStudentLoading.collectAsState()
            val errorMessage by roomBedViewModel.studentError.collectAsState()

            val selectedProperty = properties.firstOrNull {
                it.id == route.propertyId
            }

            LaunchedEffect(route.propertyId) {
                roomBedViewModel.observeStudentRooms(route.propertyId)
            }

            StudentRoomsScreen(
                propertyName = selectedProperty?.propertyName ?: "Property rooms",
                rooms = rooms,
                isLoading = isLoading,
                errorMessage = errorMessage,
                onRetry = {
                    roomBedViewModel.retryStudentRooms(route.propertyId)
                },
                onBack = { navController.popBackStack() },
                onRoomClick = { roomId ->
                    navController.navigate(
                        StudentBeds(route.propertyId, roomId)
                    )
                }
            )
        }

        composable<StudentBeds> { entry ->
            val route = entry.toRoute<StudentBeds>()
            val rooms by roomBedViewModel.studentRooms.collectAsState()
            val beds by roomBedViewModel.studentBeds.collectAsState()
            val properties by propertyViewModel.studentProperties.collectAsState()
            val isLoading by roomBedViewModel.isStudentLoading.collectAsState()
            val errorMessage by roomBedViewModel.studentError.collectAsState()
            val bookingState by bookingViewModel.uiState.collectAsState()

            val selectedRoom = rooms.firstOrNull {
                it.id == route.roomId
            }

            val selectedProperty = properties.firstOrNull {
                it.id == route.propertyId
            }

            LaunchedEffect(route.propertyId, route.roomId) {
                roomBedViewModel.observeStudentBeds(
                    route.propertyId,
                    route.roomId
                )
            }

            StudentBedsScreen(
                propertyId = route.propertyId,
                roomId = route.roomId,
                roomNumber = selectedRoom?.roomNumber ?: "Selected room",
                beds = beds,
                isLoading = isLoading,
                errorMessage = errorMessage,
                onRetry = {
                    roomBedViewModel.retryStudentBeds(
                        route.propertyId,
                        route.roomId
                    )
                },
                onBack = { navController.popBackStack() },
                isSubmittingBooking = bookingState.isSubmitting,
                bookingMessage = bookingState.message,
                bookingError = bookingState.error,
                onRequestBooking = { bedId ->
                    bookingViewModel.requestBooking(
                        propertyId = route.propertyId,
                        roomId = route.roomId,
                        bedId = bedId
                    )
                },
                onClearBookingMessages = {
                    bookingViewModel.clearMessages()
                },
                onFutureReservation = { bed ->
                    navController.navigate(
                        StudentReservationRequestRoute(
                            propertyId = route.propertyId,
                            roomId = route.roomId,
                            bedId = bed.id
                        )
                    )
                }
            )
        }

        composable<StudentReservationRequestRoute> { entry ->
            val route = entry.toRoute<StudentReservationRequestRoute>()
            val properties by propertyViewModel.studentProperties.collectAsState()
            val rooms by roomBedViewModel.studentRooms.collectAsState()
            val beds by roomBedViewModel.studentBeds.collectAsState()

            val property = properties.firstOrNull {
                it.id == route.propertyId
            }

            val room = rooms.firstOrNull {
                it.id == route.roomId
            }

            val bed = beds.firstOrNull {
                it.id == route.bedId
            }

            LaunchedEffect(route.propertyId, route.roomId) {
                roomBedViewModel.observeStudentRooms(route.propertyId)
                roomBedViewModel.observeStudentBeds(
                    route.propertyId,
                    route.roomId
                )
            }

            if (property != null && room != null && bed != null) {
                StudentReservationRequestScreen(
                    request = ReservationRequest(
                        propertyId = property.id,
                        propertyName = property.propertyName,
                        roomId = room.id,
                        roomNumber = room.roomNumber,
                        bedId = bed.id,
                        bedNumber = bed.bedNumber,
                        monthlyRent = bed.monthlyRent,
                        moveInDate = "",
                        stayDurationMonths = 1
                    ),
                    viewModel = reservationViewModel,
                    onBack = { navController.popBackStack() }
                )
            } else {
                androidx.compose.material3.Text(
                    "Loading bed details. Please go back and try again."
                )
            }
        }
    }
}