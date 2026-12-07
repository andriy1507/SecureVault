package dev.spaceapps.secvault.core.testing

import dev.spaceapps.secvault.core.domain.model.ItemType
import dev.spaceapps.secvault.core.domain.model.Passkey
import dev.spaceapps.secvault.core.domain.model.VaultItem

/** Fixed timestamp for fixtures: 2026-01-01T00:00:00Z. */
const val FIXTURE_TIME = 1_767_225_600_000L

/** Test values only. None of these are real credentials. */
object VaultItemFixtures {
    fun login(
        id: String = "login-1",
        title: String = "Example",
        username: String = "user@example.com",
        password: String = "test-password",
        url: String = "https://example.com",
        uris: List<String> = listOf("https://example.com"),
        totpSecret: String = "",
        favorite: Boolean = false,
        passkeys: List<Passkey> = emptyList(),
        createdAt: Long = FIXTURE_TIME,
        updatedAt: Long = FIXTURE_TIME,
        trashedAt: Long? = null,
    ) = VaultItem(
        id = id,
        type = ItemType.Login,
        title = title,
        username = username,
        password = password,
        url = url,
        uris = uris,
        totpSecret = totpSecret,
        favorite = favorite,
        passkeys = passkeys,
        createdAt = createdAt,
        updatedAt = updatedAt,
        trashedAt = trashedAt,
    )

    fun card(
        id: String = "card-1",
        title: String = "Test card",
        cardNumber: String = "4111111111111111",
        cardExpiry: String = "12/30",
        cardCvv: String = "123",
        createdAt: Long = FIXTURE_TIME,
        updatedAt: Long = FIXTURE_TIME,
        trashedAt: Long? = null,
    ) = VaultItem(
        id = id,
        type = ItemType.Card,
        title = title,
        cardholderName = "TEST HOLDER",
        cardNumber = cardNumber,
        cardExpiry = cardExpiry,
        cardCvv = cardCvv,
        createdAt = createdAt,
        updatedAt = updatedAt,
        trashedAt = trashedAt,
    )

    fun note(
        id: String = "note-1",
        title: String = "Note",
        notes: String = "text",
        createdAt: Long = FIXTURE_TIME,
        updatedAt: Long = FIXTURE_TIME,
        trashedAt: Long? = null,
    ) = VaultItem(
        id = id,
        type = ItemType.Note,
        title = title,
        notes = notes,
        createdAt = createdAt,
        updatedAt = updatedAt,
        trashedAt = trashedAt,
    )

    fun passkey(
        rpId: String = "example.com",
        credentialId: String = "cred-1",
    ) = Passkey(
        credentialId = credentialId,
        rpId = rpId,
        rpName = rpId,
        userHandle = "AQID",
        userName = "user",
        userDisplayName = "User",
        privateKey = "not-a-real-key",
        createdAt = FIXTURE_TIME,
    )
}
