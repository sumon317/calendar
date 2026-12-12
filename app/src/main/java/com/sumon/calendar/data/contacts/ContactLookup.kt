package com.sumon.calendar.data.contacts

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads the name and first e-mail address of a contact returned by the contact picker. */
object ContactLookup {

    data class Contact(val name: String, val email: String?)

    suspend fun read(context: Context, contactUri: Uri): Contact? = withContext(Dispatchers.IO) {
        try {
            val id = contactUri.lastPathSegment?.toLongOrNull() ?: return@withContext null
            var name = ""
            context.contentResolver.query(
                contactUri,
                arrayOf(ContactsContract.Contacts.DISPLAY_NAME),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) name = cursor.getString(0).orEmpty()
            }

            var email: String? = null
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS),
                "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} = ?",
                arrayOf(id.toString()),
                "${ContactsContract.CommonDataKinds.Email.IS_SUPER_PRIMARY} DESC, ${ContactsContract.CommonDataKinds.Email.IS_PRIMARY} DESC",
            )?.use { cursor ->
                if (cursor.moveToFirst()) email = cursor.getString(0)?.takeIf { it.isNotBlank() }
            }
            Contact(name, email)
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
