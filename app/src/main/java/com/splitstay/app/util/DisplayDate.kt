package com.splitstay.app.util

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

private val storedDateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
private val displayDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy")

/**
 * Formats stored ISO dates for display without changing the value persisted in Firestore.
 * Unknown or empty values are returned unchanged.
 */
fun displayDate(value: String): String {
    if (value.isBlank()) return value
    return try {
        LocalDate.parse(value, storedDateFormatter).format(displayDateFormatter)
    } catch (_: DateTimeParseException) {
        value
    }
}
