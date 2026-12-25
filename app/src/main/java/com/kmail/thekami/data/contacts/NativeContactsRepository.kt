package com.kmail.thekami.data.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class NativeContactValue(
    val value: String,
    val label: String?,
)

data class NativeContact(
    val id: Long,
    val displayName: String,
    val photoUri: String?,
    val emails: List<NativeContactValue>,
    val phones: List<NativeContactValue>,
    val organizations: List<NativeContactValue> = emptyList(),
    val addresses: List<NativeContactValue> = emptyList(),
    val websites: List<NativeContactValue> = emptyList(),
    val events: List<NativeContactValue> = emptyList(),
    val notes: List<String> = emptyList(),
)

val NativeContact.contactUri: String
    get() = ContactsContract.Contacts.CONTENT_URI.buildUpon().appendPath(id.toString()).build().toString()

/** Reads the user's local Contacts Provider without caching or transmitting contact data. */
@Singleton
class NativeContactsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    suspend fun getContacts(query: String = ""): List<NativeContact> = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext emptyList()
        runCatching { readContacts() }
            .getOrDefault(emptyList())
            .filter { it.emails.isNotEmpty() }
            .filter { it.matches(query) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
    }

    suspend fun getContact(id: Long): NativeContact? = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext null
        runCatching { readContacts(id).firstOrNull { it.id == id && it.emails.isNotEmpty() } }.getOrNull()
    }

    private fun hasPermission(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_CONTACTS,
    ) == PackageManager.PERMISSION_GRANTED

    private fun readContacts(contactId: Long? = null): List<NativeContact> {
        val contacts = LinkedHashMap<Long, MutableContact>()
        val projection = arrayOf(
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.DISPLAY_NAME,
            ContactsContract.Data.PHOTO_THUMBNAIL_URI,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.DATA2,
            ContactsContract.Data.DATA3,
            ContactsContract.Data.DATA4,
        )
        val mimeTypes = listOf(
            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE,
        )
        val selection = "${ContactsContract.Data.MIMETYPE} IN (${mimeTypes.joinToString { "?" }})" +
            if (contactId == null) "" else " AND ${ContactsContract.Data.CONTACT_ID} = ?"
        val args = (mimeTypes + listOfNotNull(contactId?.toString())).toTypedArray()
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            projection,
            selection,
            args,
            "${ContactsContract.Data.DISPLAY_NAME} COLLATE LOCALIZED ASC",
        )?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow(ContactsContract.Data.CONTACT_ID)
            val name = cursor.getColumnIndexOrThrow(ContactsContract.Data.DISPLAY_NAME)
            val photo = cursor.getColumnIndexOrThrow(ContactsContract.Data.PHOTO_THUMBNAIL_URI)
            val mime = cursor.getColumnIndexOrThrow(ContactsContract.Data.MIMETYPE)
            val value = cursor.getColumnIndexOrThrow(ContactsContract.Data.DATA1)
            val type = cursor.getColumnIndexOrThrow(ContactsContract.Data.DATA2)
            val customLabel = cursor.getColumnIndexOrThrow(ContactsContract.Data.DATA3)
            while (cursor.moveToNext()) {
                val contactId = cursor.getLong(id)
                val mutable = contacts.getOrPut(contactId) {
                    MutableContact(
                        id = contactId,
                        displayName = cursor.getString(name).orEmpty().ifBlank { "Unnamed contact" },
                        photoUri = cursor.getString(photo),
                    )
                }
                val rawValue = cursor.getString(value).orEmpty().trim()
                if (rawValue.isBlank()) continue
                val kind = cursor.getString(mime)
                val label = labelFor(context, kind, cursor.getInt(type), cursor.getString(customLabel))
                if (kind == ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE) {
                    mutable.emails += NativeContactValue(rawValue, label)
                } else if (kind == ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE) {
                    mutable.phones += NativeContactValue(rawValue, label)
                } else if (kind == ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE) {
                    val title = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Data.DATA4)).orEmpty().trim()
                    mutable.organizations += NativeContactValue(listOf(rawValue, title).filter { it.isNotBlank() }.distinct().joinToString(" · "), label)
                } else if (kind == ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE) {
                    mutable.addresses += NativeContactValue(rawValue, label)
                } else if (kind == ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE) {
                    mutable.websites += NativeContactValue(rawValue, label)
                } else if (kind == ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE) {
                    mutable.events += NativeContactValue(rawValue, label)
                } else if (kind == ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE) {
                    mutable.notes += rawValue
                }
            }
        }
        return contacts.values.map { it.build() }
    }

    private fun labelFor(context: Context, mimeType: String, type: Int, customLabel: String?): String? {
        val label = when (mimeType) {
            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> ContactsContract.CommonDataKinds.Email.getTypeLabel(context.resources, type, customLabel)
            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> ContactsContract.CommonDataKinds.Phone.getTypeLabel(context.resources, type, customLabel)
            ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> ContactsContract.CommonDataKinds.StructuredPostal.getTypeLabel(context.resources, type, customLabel)
            ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE -> ContactsContract.CommonDataKinds.Event.getTypeLabel(context.resources, type, customLabel)
            else -> customLabel
        }
        return label?.toString()?.takeIf { it.isNotBlank() }
    }

    private class MutableContact(
        val id: Long,
        val displayName: String,
        val photoUri: String?,
        val emails: MutableList<NativeContactValue> = mutableListOf(),
        val phones: MutableList<NativeContactValue> = mutableListOf(),
        val organizations: MutableList<NativeContactValue> = mutableListOf(),
        val addresses: MutableList<NativeContactValue> = mutableListOf(),
        val websites: MutableList<NativeContactValue> = mutableListOf(),
        val events: MutableList<NativeContactValue> = mutableListOf(),
        val notes: MutableList<String> = mutableListOf(),
    ) {
        fun build() = NativeContact(
            id,
            displayName,
            photoUri,
            emails.distinctBy { it.value.lowercase() },
            phones.distinctBy { it.value },
            organizations.distinctBy { it.value.lowercase() },
            addresses.distinctBy { it.value.lowercase() },
            websites.distinctBy { it.value.lowercase() },
            events.distinctBy { it.value },
            notes.distinct(),
        )
    }
}

internal fun NativeContact.matches(query: String): Boolean {
    val normalized = query.trim().lowercase()
    if (normalized.isBlank()) return true
    return displayName.lowercase().contains(normalized) ||
        emails.any { it.value.lowercase().contains(normalized) }
}
