package dev.spaceapps.secvault.feature.vault.domain.usecase

import dev.spaceapps.secvault.core.domain.model.toSummary
import dev.spaceapps.secvault.core.testing.FakeVaultItemRepository
import dev.spaceapps.secvault.core.testing.VaultItemFixtures
import dev.spaceapps.secvault.feature.vault.domain.FakeTotpGenerator
import dev.spaceapps.secvault.feature.vault.domain.model.ItemFilter
import dev.spaceapps.secvault.feature.vault.domain.model.ItemSort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class VaultUseCasesTest {
    private val github = VaultItemFixtures.login(
        id = "a",
        title = "GitHub",
        username = "octo",
        totpSecret = "SECRET",
        createdAt = 1,
        updatedAt = 30,
    )
    private val bank = VaultItemFixtures.card(id = "b", title = "bank card", createdAt = 3, updatedAt = 10)
    private val note = VaultItemFixtures.note(id = "c", title = "Alarm codes", createdAt = 2, updatedAt = 20)
    private val trashed = VaultItemFixtures.note(id = "t", title = "Old", trashedAt = 5)
    private val repository = FakeVaultItemRepository(github, bank, note, trashed)
    private val observe = ObserveVaultItemsUseCase(repository)
    private val summaries = listOf(github, bank, note).map { it.toSummary() }

    @Test
    fun observeHidesTrashedItems() =
        runTest {
            assertEquals(setOf("a", "b", "c"), observe().first().map { it.id }.toSet())
        }

    @Test
    fun filtersByType() {
        fun ids(filter: ItemFilter) = observe.apply(summaries, "", filter, ItemSort.Name).map { it.id }
        assertEquals(listOf("a"), ids(ItemFilter.Logins))
        assertEquals(listOf("b"), ids(ItemFilter.Cards))
        assertEquals(listOf("c"), ids(ItemFilter.Notes))
        assertEquals(listOf("a"), ids(ItemFilter.Codes))
        assertEquals(3, ids(ItemFilter.All).size)
    }

    @Test
    fun searchMatchesTitleOrSubtitleIgnoringCase() {
        assertEquals(listOf("a"), observe.apply(summaries, "  OCTO ", ItemFilter.All, ItemSort.Name).map { it.id })
        assertEquals(listOf("a"), observe.apply(summaries, "git", ItemFilter.All, ItemSort.Name).map { it.id })
        assertTrue(observe.apply(summaries, "zzz", ItemFilter.All, ItemSort.Name).isEmpty())
    }

    @Test
    fun sortsByNameDateAddedAndLastModified() {
        fun ids(sort: ItemSort) = observe.apply(summaries, "", ItemFilter.All, sort).map { it.id }
        assertEquals(listOf("c", "b", "a"), ids(ItemSort.Name)) // case-insensitive
        assertEquals(listOf("b", "c", "a"), ids(ItemSort.DateAdded))
        assertEquals(listOf("a", "c", "b"), ids(ItemSort.LastModified))
    }

    @Test
    fun toggleFavoriteFlipsAndIgnoresUnknownIds() =
        runTest {
            ToggleFavoriteUseCase(repository)("a")
            assertEquals(true, repository.item("a")?.favorite)
            ToggleFavoriteUseCase(repository)("a")
            assertEquals(false, repository.item("a")?.favorite)
            ToggleFavoriteUseCase(repository)("missing")
            assertNull(repository.item("missing"))
        }

    @Test
    fun getReturnsTrashedItemsToo() =
        runTest {
            assertNotNull(GetVaultItemUseCase(repository)("t"))
            assertNull(GetVaultItemUseCase(repository)("missing"))
        }

    @Test
    fun totpIsGeneratedOnlyForNonBlankSecrets() =
        runTest {
            val generate = GenerateTotpUseCase(FakeTotpGenerator("SECRET"))
            assertEquals("123456", generate("SECRET")?.code)
            assertNull(generate("  "))
            assertNull(generate("BROKEN"))
        }
}
