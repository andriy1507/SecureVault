package dev.spaceapps.secvault.feature.vault.domain.usecase

import dev.spaceapps.secvault.core.domain.model.toSummary
import dev.spaceapps.secvault.core.testing.FakeVaultItemRepository
import dev.spaceapps.secvault.core.testing.VaultItemFixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalTime::class)
class TrashUseCasesTest {
    private val repository = FakeVaultItemRepository(VaultItemFixtures.login(id = "a"))
    private val day = 1.days.inWholeMilliseconds

    @Test
    fun moveToTrashAndRestore() =
        runTest {
            MoveToTrashUseCase(repository)("a")
            assertNotNull(repository.item("a")?.trashedAt)
            assertEquals(listOf("a"), ObserveTrashUseCase(repository)().first().map { it.id })

            RestoreFromTrashUseCase(repository)("a")
            assertNull(repository.item("a")?.trashedAt)
            assertTrue(ObserveTrashUseCase(repository)().first().isEmpty())
        }

    @Test
    fun trashIsSortedMostRecentlyDeletedFirst() =
        runTest {
            val repo = FakeVaultItemRepository(
                VaultItemFixtures.note(id = "old", trashedAt = 1),
                VaultItemFixtures.note(id = "new", trashedAt = 2),
                VaultItemFixtures.note(id = "live"),
            )
            assertEquals(listOf("new", "old"), ObserveTrashUseCase(repo)().first().map { it.id })
        }

    @Test
    fun deleteAndEmptyTrashEraseItems() =
        runTest {
            val repo = FakeVaultItemRepository(
                VaultItemFixtures.note(id = "x", trashedAt = 1),
                VaultItemFixtures.note(id = "y", trashedAt = 1),
                VaultItemFixtures.note(id = "z"),
            )
            DeleteVaultItemUseCase(repo)("z")
            EmptyTrashUseCase(repo)(ObserveTrashUseCase(repo)().first())
            assertTrue(repo.items.value.isEmpty())
            assertEquals(setOf("x", "y", "z"), repo.deletedIds.toSet())
        }

    @Test
    fun purgeDeletesOnlyItemsPastRetention() =
        runTest {
            val now = Clock.System.now().toEpochMilliseconds()
            val expired = VaultItemFixtures.note(id = "expired", trashedAt = now - 31 * day)
            val recent = VaultItemFixtures.note(id = "recent", trashedAt = now - 29 * day)
            val live = VaultItemFixtures.note(id = "live")
            val repo = FakeVaultItemRepository(expired, recent, live)

            PurgeExpiredTrashUseCase(repo)(listOf(expired, recent, live).map { it.toSummary() })

            assertEquals(listOf("expired"), repo.deletedIds)
        }

    @Test
    fun daysLeftCountsDownAndClamps() {
        val trashedAt = 1_000_000L
        assertEquals(30, daysLeftInTrash(trashedAt, trashedAt))
        assertEquals(29, daysLeftInTrash(trashedAt, trashedAt + 1.hours.inWholeMilliseconds))
        assertEquals(1, daysLeftInTrash(trashedAt, trashedAt + 29 * day - 1))
        assertEquals(0, daysLeftInTrash(trashedAt, trashedAt + 30 * day))
        assertEquals(0, daysLeftInTrash(trashedAt, trashedAt + 90 * day))
        assertEquals(30, daysLeftInTrash(trashedAt, trashedAt - 5 * day)) // clock moved back
    }
}
