package app.pane.agenda.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract

/** Finding people for expectations: by name (needs contacts access) or from the contact picker. */
object Contacts {
    data class Person(val name: String, val phones: String)

    fun canRead(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** The best match for [name] among contacts with a phone number, or null. */
    fun find(context: Context, name: String): Person? {
        if (name.isBlank() || !canRead(context)) return null
        val uri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(name.trim()))
        val proj = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        return runCatching {
            context.contentResolver.query(uri, proj, null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                val id = c.getLong(0)
                val display = c.getString(1) ?: name
                val numbers = LinkedHashSet<String>()
                do {
                    if (c.getLong(0) == id) c.getString(2)?.let { numbers += it.filter { ch -> ch.isDigit() || ch == '+' } }
                } while (c.moveToNext())
                Person(display, numbers.joinToString(","))
            }
        }.getOrNull()
    }

    /** Reads the person the phone-number picker returned (the picker grants access to that one row). */
    fun fromPicked(context: Context, uri: Uri): Person? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null,
        )?.use { c ->
            if (c.moveToFirst()) Person(c.getString(0) ?: "", (c.getString(1) ?: "").filter { it.isDigit() || it == '+' }) else null
        }
    }.getOrNull()
}
