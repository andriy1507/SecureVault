package dev.spaceapps.secvault.feature.autofill.domain

import dev.spaceapps.secvault.core.domain.error.VaultError
import dev.spaceapps.secvault.core.domain.model.ItemType
import dev.spaceapps.secvault.core.domain.model.VaultItem
import dev.spaceapps.secvault.core.domain.usecase.SaveVaultItemUseCase
import dev.spaceapps.secvault.core.testing.FakeVaultItemRepository
import dev.spaceapps.secvault.core.testing.VaultItemFixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class AutofillUseCasesTest {
    private val site = AutofillTarget.Website("example.com")
    private val app = AutofillTarget.App("com.example.mail")

    private fun repo(vararg items: VaultItem) = FakeVaultItemRepository(*items)

    @Test
    fun matchesOnlyLoginsWithPasswordForTheTarget() =
        runTest {
            val repository = repo(
                VaultItemFixtures.login(id = "web", uris = emptyList(), url = "https://example.com"),
                VaultItemFixtures.login(id = "uri", url = "", uris = listOf("https://login.example.com")),
                VaultItemFixtures.login(id = "nopw", password = ""),
                VaultItemFixtures.login(id = "other", url = "https://other.com", uris = listOf("https://other.com")),
                VaultItemFixtures.login(id = "trashed", trashedAt = 1),
                VaultItemFixtures.note(id = "note"),
            )
            val ids = FindAutofillMatchesUseCase(repository)(site).map { it.id }.toSet()
            assertEquals(setOf("web"), ids)

            val sub = FindAutofillMatchesUseCase(repository)(AutofillTarget.Website("login.example.com"))
            assertEquals(setOf("web", "uri"), sub.map { it.id }.toSet())
        }

    @Test
    fun matchesAreFavoritesFirstThenMostRecent() =
        runTest {
            val repository = repo(
                VaultItemFixtures.login(id = "old", updatedAt = 1),
                VaultItemFixtures.login(id = "new", updatedAt = 3),
                VaultItemFixtures.login(id = "fav", favorite = true, updatedAt = 0),
            )
            assertEquals(listOf("fav", "new", "old"), FindAutofillMatchesUseCase(repository)(site).map { it.id })
        }

    @Test
    fun matchingNeedsUnlockedVault() =
        runTest {
            val repository = repo().apply { locked = true }
            assertFailsWith<VaultError.Locked> { FindAutofillMatchesUseCase(repository)(site) }
        }

    private fun saver(repository: FakeVaultItemRepository) =
        SaveAutofillCredentialUseCase(FindAutofillMatchesUseCase(repository), SaveVaultItemUseCase(repository))

    @Test
    fun emptyPasswordSavesNothing() =
        runTest {
            val repository = repo()
            assertEquals(SaveAutofillCredentialUseCase.Result.NothingToSave, saver(repository)(site, "me", ""))
            assertTrue(repository.items.value.isEmpty())
        }

    @Test
    fun newCredentialCreatesLoginForWebsite() =
        runTest {
            val repository = repo()
            val result = saver(repository)(site, "me", "pw")
            assertEquals(SaveAutofillCredentialUseCase.Result.Created("example.com"), result)
            val item = repository.items.value.values
                .single()
            assertEquals(ItemType.Login, item.type)
            assertEquals("https://example.com", item.url)
            assertEquals(listOf("https://example.com"), item.uris)
        }

    @Test
    fun newCredentialForAppHasNoWebsite() =
        runTest {
            val repository = repo()
            assertEquals(SaveAutofillCredentialUseCase.Result.Created("Mail"), saver(repository)(app, "me", "pw"))
            val item = repository.items.value.values
                .single()
            assertEquals("", item.url)
            assertEquals(listOf("androidapp://com.example.mail"), item.uris)
        }

    @Test
    fun samePasswordIsNothingToSave() =
        runTest {
            val repository = repo(VaultItemFixtures.login(username = "Me", password = "pw"))
            assertEquals(SaveAutofillCredentialUseCase.Result.NothingToSave, saver(repository)(site, " me ", "pw"))
        }

    @Test
    fun changedPasswordUpdatesMatchingUsernameAndKeepsHistory() =
        runTest {
            val existing = VaultItemFixtures.login(id = "a", title = "Ex", username = "me", password = "old")
            val repository = repo(existing)
            assertEquals(SaveAutofillCredentialUseCase.Result.Updated("Ex"), saver(repository)(site, "ME", "new"))
            val item = repository.item("a")!!
            assertEquals("new", item.password)
            assertEquals("me", item.username)
            assertEquals(listOf("old"), item.passwordHistory.map { it.password })
        }

    @Test
    fun otherUsernameOnSameSiteCreatesSecondLogin() =
        runTest {
            val repository = repo(VaultItemFixtures.login(id = "a", username = "me"))
            val result = saver(repository)(site, "someone-else", "pw")
            assertEquals(SaveAutofillCredentialUseCase.Result.Created("example.com"), result)
            assertEquals(2, repository.items.value.size)
        }
}
