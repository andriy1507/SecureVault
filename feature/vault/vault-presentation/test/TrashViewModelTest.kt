package dev.spaceapps.secvault.feature.vault.presentation.trash

import dev.spaceapps.secvault.core.domain.model.toSummary
import dev.spaceapps.secvault.core.testing.FakeVaultItemRepository
import dev.spaceapps.secvault.core.testing.VaultItemFixtures
import dev.spaceapps.secvault.core.testing.collectEffects
import dev.spaceapps.secvault.core.testing.runViewModelTest
import dev.spaceapps.secvault.feature.vault.domain.usecase.DeleteVaultItemUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.EmptyTrashUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.ObserveTrashUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.PurgeExpiredTrashUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.RestoreFromTrashUseCase
import dev.spaceapps.secvault.feature.vault.presentation.trash.TrashContract.Effect
import dev.spaceapps.secvault.feature.vault.presentation.trash.TrashContract.Intent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
class TrashViewModelTest {
    private val now = Clock.System.now().toEpochMilliseconds()
    private val day = 1.days.inWholeMilliseconds
    private val recent = VaultItemFixtures.note(id = "recent", title = "Recent", trashedAt = now - 2 * day - 1000)
    private val expired = VaultItemFixtures.note(id = "expired", title = "Expired", trashedAt = now - 40 * day)
    private val live = VaultItemFixtures.login(id = "live")
    private val repository = FakeVaultItemRepository(recent, expired, live)

    private fun viewModel() =
        TrashViewModel(
            ObserveTrashUseCase(repository),
            RestoreFromTrashUseCase(repository),
            DeleteVaultItemUseCase(repository),
            EmptyTrashUseCase(repository),
            PurgeExpiredTrashUseCase(repository),
        )

    @Test
    fun purgesExpiredOnOpenAndShowsDays() =
        runViewModelTest {
            val vm = viewModel()
            assertEquals(listOf("expired"), repository.deletedIds)
            val items = vm.state.value.items
            assertEquals(listOf("recent"), items.map { it.summary.id })
            assertEquals(2, items.single().daysAgo)
            assertEquals(27, items.single().daysLeft)
            assertFalse(vm.state.value.isLoading)
        }

    @Test
    fun restoreSendsTitle() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Restore("recent"))
            assertNull(repository.item("recent")?.trashedAt)
            assertTrue(
                vm.state.value.items
                    .isEmpty(),
            )
            assertEquals(listOf<Effect>(Effect.Restored("Recent")), effects)
        }

    @Test
    fun deleteForeverNeedsConfirmation() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Delete(recent.toSummary()))
            assertEquals(
                "recent",
                vm.state.value.confirmDelete
                    ?.id,
            )
            vm.onIntent(Intent.Dismiss)
            assertNull(vm.state.value.confirmDelete)
            assertEquals(listOf("expired"), repository.deletedIds)

            vm.onIntent(Intent.Delete(recent.toSummary()))
            vm.onIntent(Intent.ConfirmDelete)
            assertEquals(listOf("expired", "recent"), repository.deletedIds)
        }

    @Test
    fun emptyTrashNeedsConfirmationAndKeepsLiveItems() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.EmptyTrash)
            assertTrue(vm.state.value.confirmEmpty)
            vm.onIntent(Intent.ConfirmEmpty)
            assertFalse(vm.state.value.confirmEmpty)
            assertTrue(
                vm.state.value.items
                    .isEmpty(),
            )
            assertEquals(setOf("live"), repository.items.value.keys)
        }

    @Test
    fun emptyTrashDoesNothingWhenEmpty() =
        runViewModelTest {
            repository.items.value = mapOf(live.id to live)
            val vm = viewModel()
            vm.onIntent(Intent.EmptyTrash)
            assertFalse(vm.state.value.confirmEmpty)
        }

    @Test
    fun backCloses() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Back)
            assertEquals(listOf<Effect>(Effect.Close), effects)
        }
}
