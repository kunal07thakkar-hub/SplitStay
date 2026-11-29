
package com.splitstay.app.reservation.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.splitstay.app.property.data.PropertyListing
import com.splitstay.app.reservation.data.StaySettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaySettingsScreen(
    properties: List<PropertyListing>,
    viewModel: ReservationViewModel,
    onBack: () -> Unit
) {
    var selectedProperty by remember(properties) {
        mutableStateOf(properties.firstOrNull())
    }

    var minimum by remember { mutableStateOf("1") }
    var maximum by remember { mutableStateOf("12") }
    var durations by remember { mutableStateOf(setOf(1, 3, 6, 12)) }

    val state by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()

    LaunchedEffect(selectedProperty?.id) {
        selectedProperty?.let { property ->
            viewModel.loadSettings(property.id) { settings ->
                minimum = settings.minimumStayMonths.toString()
                maximum = settings.maximumStayMonths.toString()
                durations = settings.offeredDurationsMonths.toSet()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("Stay duration settings")
                },
                navigationIcon = {
                    OutlinedButton(onClick = onBack) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            if (properties.isEmpty()) {
                Text("Add a property before configuring stay durations.")
            } else {

                Text(
                    "Select property",
                    style = MaterialTheme.typography.titleMedium
                )

                properties.forEach { property ->
                    OutlinedButton(
                        onClick = {
                            selectedProperty = property
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (selectedProperty?.id == property.id) {
                                "✓ ${property.propertyName}"
                            } else {
                                property.propertyName
                            }
                        )
                    }
                }

                OutlinedTextField(
                    value = minimum,
                    onValueChange = {
                        minimum = it.filter(Char::isDigit)
                    },
                    label = {
                        Text("Minimum stay (months)")
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = maximum,
                    onValueChange = {
                        maximum = it.filter(Char::isDigit)
                    },
                    label = {
                        Text("Maximum stay (months)")
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    "Stay durations students can choose",
                    style = MaterialTheme.typography.titleMedium
                )

                listOf(1, 2, 3, 6, 9, 12, 18, 24).forEach { month ->
                    Row(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Checkbox(
                            checked = month in durations,
                            onCheckedChange = { checked ->
                                durations = if (checked) {
                                    durations + month
                                } else {
                                    durations - month
                                }
                            }
                        )

                        Text(
                            text = "$month month${if (month == 1) "" else "s"}",
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                }

                state.error?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                state.message?.let { message ->
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(Modifier.height(4.dp))

                Button(
                    enabled = !state.isSubmitting &&
                            selectedProperty != null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        selectedProperty?.let { property ->
                            viewModel.saveSettings(
                                StaySettings(
                                    propertyId = property.id,
                                    ownerUid = property.ownerUid,
                                    minimumStayMonths =
                                        minimum.toIntOrNull() ?: 1,
                                    maximumStayMonths =
                                        maximum.toIntOrNull() ?: 12,
                                    offeredDurationsMonths =
                                        durations.toList()
                                )
                            )
                        }
                    }
                ) {
                    Text(
                        if (state.isSubmitting) {
                            "Saving..."
                        } else {
                            "Save stay settings"
                        }
                    )
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
