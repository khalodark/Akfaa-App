package com.khalodark.akfaaapp.client.customer.booking

import com.khalodark.akfaaapp.client.customer.resources.Res
import com.khalodark.akfaaapp.client.customer.resources.booking_error_cancel_window
import com.khalodark.akfaaapp.client.customer.resources.booking_error_changed
import com.khalodark.akfaaapp.client.customer.resources.booking_error_not_found
import com.khalodark.akfaaapp.client.customer.resources.booking_error_provider
import com.khalodark.akfaaapp.client.customer.resources.booking_error_too_soon
import com.khalodark.akfaaapp.client.customer.resources.booking_error_unavailable
import com.khalodark.akfaaapp.client.customer.resources.requests_error_no_connection
import com.khalodark.akfaaapp.client.data.booking.BookingError
import org.jetbrains.compose.resources.StringResource

/** The message shown for a failed booking call. */
internal fun BookingError.message(): StringResource = when (this) {
    BookingError.NoConnection -> Res.string.requests_error_no_connection
    BookingError.TooSoon -> Res.string.booking_error_too_soon
    BookingError.ProviderUnavailable -> Res.string.booking_error_provider
    BookingError.CancelWindowClosed -> Res.string.booking_error_cancel_window
    BookingError.Changed -> Res.string.booking_error_changed
    BookingError.NotFound -> Res.string.booking_error_not_found
    BookingError.Unavailable -> Res.string.booking_error_unavailable
}
