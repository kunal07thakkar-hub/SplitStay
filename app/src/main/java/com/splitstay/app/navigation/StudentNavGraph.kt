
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
    bookingViewModel: BookingViewModel
) {
    navigation<StudentGraph>(
        startDestination = StudentHome
    ) {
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
                onRetry = {
                    authViewModel.loadStudentProfile()
                },
                onSearchClick = {
                    navController.navigate(StudentExplore)
                },
                onBookingsClick = {
                    navController.navigate(StudentBookings)
                },
                onProfileClick = {}
            )
        }

        composable<StudentBookings> {
            StudentBookingsScreen(
                viewModel = bookingViewModel,
                onBack = {
                    navController.popBackStack()
                }
            )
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
                onRetry = {
                    propertyViewModel.retryStudentLoading()
                },
                onBack = {
                    navController.popBackStack()
                },
                onPropertyClick = { propertyId ->
                    navController.navigate(
                        StudentPropertyDetails(propertyId = propertyId)
                    )
                }
            )
        }

        composable<StudentPropertyDetails> { backStackEntry ->
            val route = backStackEntry.toRoute<StudentPropertyDetails>()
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
                onBack = {
                    navController.popBackStack()
                },
                onRetry = {
                    propertyViewModel.retryStudentLoading()
                },
                onViewRooms = {
                    navController.navigate(
                        StudentRooms(propertyId = route.propertyId)
                    )
                }
            )
        }

        composable<StudentRooms> { backStackEntry ->
            val route = backStackEntry.toRoute<StudentRooms>()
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
                propertyName = selectedProperty?.propertyName
                    ?: "Property rooms",
                rooms = rooms,
                isLoading = isLoading,
                errorMessage = errorMessage,
                onRetry = {
                    roomBedViewModel.retryStudentRooms(route.propertyId)
                },
                onBack = {
                    navController.popBackStack()
                },
                onRoomClick = { roomId ->
                    navController.navigate(
                        StudentBeds(
                            propertyId = route.propertyId,
                            roomId = roomId
                        )
                    )
                }
            )
        }

        composable<StudentBeds> { backStackEntry ->
            val route = backStackEntry.toRoute<StudentBeds>()
            val rooms by roomBedViewModel.studentRooms.collectAsState()
            val beds by roomBedViewModel.studentBeds.collectAsState()
            val isLoading by roomBedViewModel.isStudentLoading.collectAsState()
            val errorMessage by roomBedViewModel.studentError.collectAsState()
            val bookingState by bookingViewModel.uiState.collectAsState()

            val selectedRoom = rooms.firstOrNull {
                it.id == route.roomId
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
                onBack = {
                    navController.popBackStack()
                },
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
                }
            )
        }
    }
}
