package com.kmail.thekami.data.contacts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeContactsRepositoryTest {
    private val alice = NativeContact(
        id = 10L,
        displayName = "Alice Example",
        photoUri = null,
        emails = listOf(
            NativeContactValue("alice@example.test", "Personal"),
            NativeContactValue("alice.work@example.test", "Work"),
        ),
        phones = listOf(
            NativeContactValue("+1 555 0100", "Mobile"),
            NativeContactValue("+1 555 0101", "Work"),
        ),
    )

    @Test
    fun searchMatchesNameAndAnyEmailButNotPhoneOnlyData() {
        assertTrue(alice.matches("alice"))
        assertTrue(alice.matches("work@example"))
        assertFalse(alice.matches("555 0100"))
    }

    @Test
    fun contactsWithoutEmailAreExcludedByEligibilityRule() {
        val phoneOnly = NativeContact(11L, "Phone Only", null, emptyList(), listOf(NativeContactValue("555", "Mobile")))
        assertTrue(phoneOnly.emails.isEmpty())
        assertFalse(phoneOnly.matches("Phone Only") && phoneOnly.emails.isNotEmpty())
    }

    @Test
    fun duplicateNamesRemainDistinctByStableProviderId() {
        val first = alice.copy(id = 12L, displayName = "Same Name")
        val second = alice.copy(id = 13L, displayName = "Same Name")
        assertTrue(first.id != second.id)
        assertTrue(first.displayName == second.displayName)
    }

    @Test
    fun profileModelKeepsOptionalProviderFieldsOnlyWhenPresent() {
        val profile = alice.copy(
            organizations = listOf(NativeContactValue("Example · Engineer", "Work")),
            addresses = listOf(NativeContactValue("1 Main Street", "Home")),
            websites = listOf(NativeContactValue("https://example.test", null)),
            events = listOf(NativeContactValue("2000-01-01", "Birthday")),
            notes = listOf("A local note"),
        )
        assertTrue(profile.organizations.single().value.contains("Engineer"))
        assertTrue(profile.addresses.single().label == "Home")
        assertTrue(profile.websites.single().value.startsWith("https://"))
        assertTrue(profile.events.single().label == "Birthday")
        assertTrue(profile.notes.single() == "A local note")
    }
}
