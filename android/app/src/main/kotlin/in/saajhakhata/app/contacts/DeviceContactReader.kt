package `in`.saajhakhata.app.contacts

import android.content.Context
import android.provider.ContactsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DeviceContact(
    val id: String,
    val name: String,
    val phones: List<String>
)

object DeviceContactReader {

    private val PROJECTION = arrayOf(
        ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
        ContactsContract.CommonDataKinds.Phone.NUMBER
    )

    suspend fun readContacts(context: Context): List<DeviceContact> = withContext(Dispatchers.IO) {
        val contactsMap = mutableMapOf<String, Pair<String, MutableSet<String>>>()

        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            PROJECTION,
            null,
            null,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC"
        )

        cursor?.use {
            val idIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
            val numberIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

            while (it.moveToNext()) {
                val contactId = if (idIndex >= 0) it.getString(idIndex) ?: continue else continue
                val name = if (nameIndex >= 0) it.getString(nameIndex) ?: "" else ""
                val rawNumber = if (numberIndex >= 0) it.getString(numberIndex) ?: "" else ""

                val cleanNumber = cleanPhoneNumber(rawNumber)
                if (cleanNumber.isBlank()) continue

                val entry = contactsMap.getOrPut(contactId) {
                    Pair(name.trim(), mutableSetOf())
                }
                entry.second.add(cleanNumber)
            }
        }

        contactsMap.map { (id, pair) ->
            DeviceContact(
                id = id,
                name = pair.first.ifBlank { pair.second.firstOrNull() ?: "Unknown" },
                phones = pair.second.toList()
            )
        }.filter { it.phones.isNotEmpty() }
            .sortedBy { it.name.lowercase() }
    }

    private fun cleanPhoneNumber(number: String): String {
        // Retain leading + if present, remove spaces, dashes, parentheses
        val trimmed = number.trim()
        val hasPlus = trimmed.startsWith("+")
        val digitsOnly = trimmed.filter { it.isDigit() }
        return if (hasPlus) "+$digitsOnly" else digitsOnly
    }
}
