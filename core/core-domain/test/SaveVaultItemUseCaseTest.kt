package dev.spaceapps.secvault.core.domain.usecase

import dev.spaceapps.secvault.core.domain.model.ItemDraft
import dev.spaceapps.secvault.core.domain.model.ItemType
import dev.spaceapps.secvault.core.domain.model.toDraft
import dev.spaceapps.secvault.core.testing.FIXTURE_TIME
import dev.spaceapps.secvault.core.testing.FakeVaultItemRepository
import dev.spaceapps.secvault.core.testing.VaultItemFixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class SaveVaultItemUseCaseTest {
    private val repository = FakeVaultItemRepository()
    private val save = SaveVaultItemUseCase(repository)

    @Test
    fun blankTitleIsRejectedAndNothingSaved() =
        runTest {
            assertEquals(SaveVaultItemUseCase.Result.TitleRequired, save(null, ItemDraft(title = "   ")))
            assertTrue(repository.items.value.isEmpty())
        }

    @Test
    fun newLoginIsTrimmedAndStored() =
        runTest {
            val result = save(
                null,
                ItemDraft(
                    title = "  Mail ",
                    username = " me ",
                    password = "pw",
                    uris = listOf(" https://a.com ", "", "https://a.com", "https://b.com"),
                    totpSecret = " ABC ",
                ),
            )
            val id = assertIs<SaveVaultItemUseCase.Result.Saved>(result).id
            val item = assertNotNull(repository.item(id))
            assertEquals("Mail", item.title)
            assertEquals("me", item.username)
            assertEquals(listOf("https://a.com", "https://b.com"), item.uris)
            assertEquals("ABC", item.totpSecret)
            assertEquals(item.createdAt, item.updatedAt)
        }

    @Test
    fun loginFieldsAreDroppedForNotes() =
        runTest {
            val draft =
                ItemDraft(type = ItemType.Note, title = "N", username = "u", password = "p", cardNumber = "4111")
            val id = assertIs<SaveVaultItemUseCase.Result.Saved>(save(null, draft)).id
            val item = assertNotNull(repository.item(id))
            assertEquals("", item.username)
            assertEquals("", item.password)
            assertEquals("", item.cardNumber)
        }

    @Test
    fun invalidCardNumberIsRejected() =
        runTest {
            val draft = ItemDraft(type = ItemType.Card, title = "Card", cardNumber = "4111111111111112")
            val result = assertIs<SaveVaultItemUseCase.Result.InvalidCard>(save(null, draft))
            assertNotNull(result.validation.number)
            assertTrue(repository.items.value.isEmpty())
        }

    @Test
    fun validCardIsStoredAsDigitsWithFormattedExpiry() =
        runTest {
            val draft = ItemDraft(
                type = ItemType.Card,
                title = "Card",
                cardNumber = "4111 1111 1111 1111",
                cardExpiry = "1299",
                cardCvv = "123",
            )
            val id = assertIs<SaveVaultItemUseCase.Result.Saved>(save(null, draft)).id
            val item = assertNotNull(repository.item(id))
            assertEquals("4111111111111111", item.cardNumber)
            assertEquals("12/99", item.cardExpiry)
        }

    @Test
    fun editKeepsIdCreatedAtPasskeysAndRecordsOldPassword() =
        runTest {
            val existing = VaultItemFixtures.login(password = "old", passkeys = listOf(VaultItemFixtures.passkey()))
            repository.save(existing)

            save(existing, existing.toDraft().copy(password = "new"))

            val saved = assertNotNull(repository.item(existing.id))
            assertEquals(FIXTURE_TIME, saved.createdAt)
            assertTrue(saved.updatedAt > FIXTURE_TIME)
            assertEquals("new", saved.password)
            assertEquals(listOf("old"), saved.passwordHistory.map { it.password })
            assertEquals(existing.passkeys, saved.passkeys)
        }

    @Test
    fun unchangedPasswordAddsNoHistory() =
        runTest {
            val existing = VaultItemFixtures.login()
            save(existing, existing.toDraft().copy(title = "Renamed"))
            assertTrue(assertNotNull(repository.item(existing.id)).passwordHistory.isEmpty())
        }

    @Test
    fun historyKeepsOnlyTheLastTenPasswords() =
        runTest {
            var item = VaultItemFixtures.login(password = "p0")
            repository.save(item)
            for (i in 1..12) {
                save(item, item.toDraft().copy(password = "p$i"))
                item = assertNotNull(repository.item(item.id))
            }
            assertEquals(10, item.passwordHistory.size)
            assertEquals("p11", item.passwordHistory.first().password)
        }
}
