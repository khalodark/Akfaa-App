package com.khalodark.akfaaapp.client.customer.nearby

import androidx.compose.runtime.Composable
import com.khalodark.akfaaapp.client.data.catalog.ServiceCategory
import com.khalodark.akfaaapp.client.data.discovery.Technician

/** Placeholder until the profile screen (design page 8) is built in the next commit. */
@Composable
fun TechnicianProfileScreen(technician: Technician, categories: List<ServiceCategory>, onBack: () -> Unit) {
    Message(technician.name, "←", onBack)
}
