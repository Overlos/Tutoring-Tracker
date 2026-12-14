package com.example.tutoringtracker.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.whatsappNumber

/** Opens WhatsApp with [text] ready to send; without a phone number WhatsApp asks whom to send it to. */
fun openWhatsApp(context: Context, phone: String, text: String) {
    val link = "https://wa.me/${whatsappNumber(phone)}?text=${Uri.encode(text)}"
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
    } catch (_: Exception) {
        Toast.makeText(context, R.string.whatsapp_missing, Toast.LENGTH_LONG).show()
    }
}
