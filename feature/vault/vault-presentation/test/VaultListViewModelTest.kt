package dev.spaceapps.secvault.feature.vault.presentation.list

import dev.spaceapps.secvault.core.domain.model.ItemType
import dev.spaceapps.secvault.core.domain.model.toSummary
import dev.spaceapps.secvault.core.testing.FakeVaultItemRepository
import dev.spaceapps.secvault.core.testing.VaultItemFixtures
import dev.spaceapps.secvault.core.testing.collectEffects
import dev.spaceapps.secvault.core.testing.runViewModelTest
import dev.spaceapps.secvault.feature.vault.domain.model.ItemFilter
import dev.spaceapps.secvault.feature.vault.domain.model.ItemSort
import dev.spaceapps.secvault.feature.vault.domain.usecase.GenerateTotpUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.GetVaultItemUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.MoveToTrashUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.ObserveVaultItemsUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.ToggleFavoriteUseCase
import dev.spaceapps.secvault.feature.vault.presentation.FakeTotpGenerator
import dev.spaceapps.secvault.feature.vault.presentation.common.CopyField
import dev.spaceapps.secvault.feature.vault.presentation.common.CopyRequest
import dev.spaceapps.secvault.feature.vault.presentation.list.VaultListContract.Effect
import dev.spaceapps.secvault.feature.vault.presentation.list.VaultListContract.Intent
import dev.spaceapps.secvault.feature.vault.presentation.list.VaultListContract.Sheet
import dev.spaceapps.secvault.feature.vault.presentation.stop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent

class VaultListViewModelTest {
    private val mail = VaultItemFixtures.login(id = "mail", title = "Mail", password = "pw", totpSecret = "SECRET")
    private val bank = VaultItemFixtures.login(id = "bank", title = "Bank", favorite = true, url = "")
    private val card = VaultItemFixtures.card(id = "card")
    private val repository = FakeVaultItemRepository(mail, bank, card)
    private val totp = FakeTotpGenerator("SECRET")

    private fun viewModel() =
        VaultListViewModel(
            ObserveVaultItemsUseCase(repository),
            GetVaultItemUseCase(repository),
            ToggleFavoriteUseCase(repository),
            MoveToTrashUseCase(repository),
            GenerateTotpUseCase(totp),
        )

    @Test
    fun splitsFavoritesFromOthers() =
        runViewModelTest {
            val s = viewModel().state.value
            assertFalse(s.isLoading)
            assertEquals(listOf("bank"), s.favorites.map { it.id })
            assertEquals(setOf("mail", "card"), s.others.map { it.id }.toSet())
        }

    @Test
    fun emptyVaultAndNoResults() =
        runViewModelTest {
            repository.items.value = emptyMap()
            val vm = viewModel()
            assertTrue(vm.state.value.isEmptyVault)

            repository.save(mail)
            vm.onIntent(Intent.QueryChanged("zzz"))
            assertTrue(vm.state.value.noResults)
        }

    @Test
    fun searchKeepsFavoritesInOneList() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.SearchActiveChanged(true))
            vm.onIntent(Intent.QueryChanged("ba"))
            assertTrue(
                vm.state.value.favorites
                    .isEmpty(),
            )
            assertEquals(
                listOf("bank"),
                vm.state.value.others
                    .map { it.id },
            )

            vm.onIntent(Intent.SearchActiveChanged(false))
            assertEquals("", vm.state.value.query)
        }

    @Test
    fun listUpdatesWhenRepositoryChanges() =
        runViewModelTest {
            val vm = viewModel()
            repository.save(VaultItemFixtures.note(id = "new"))
            assertEquals(4, vm.state.value.allItems.size)
        }

    @Test
    fun quickCopyCopiesPassword() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.QuickCopy("mail"))
            assertEquals(listOf<Effect>(Effect.Copy(CopyRequest("pw", CopyField.Password))), effects)
        }

    @Test
    fun addFlowSendsNewItem() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.AddClicked)
            assertEquals(Sheet.NewItemType, vm.state.value.sheet)
            vm.onIntent(Intent.NewItemTypeChosen(ItemType.Note))
            assertEquals(Sheet.None, vm.state.value.sheet)

            vm.onIntent(Intent.QueryChanged("  netflix "))
            vm.onIntent(Intent.AddFromQuery)
            assertEquals(
                listOf<Effect>(Effect.NewItem(ItemType.Note, ""), Effect.NewItem(ItemType.Login, "netflix")),
                effects,
            )
        }

    @Test
    fun actionsSheetCopiesEditsAndTogglesFavorite() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            val summary = mail.toSummary()

            vm.onIntent(Intent.ItemLongPressed(summary))
            assertEquals(Sheet.ItemActions, vm.state.value.sheet)
            vm.onIntent(Intent.CopyFromActions(CopyField.Username))
            assertEquals(Sheet.None, vm.state.value.sheet)
            assertNull(vm.state.value.selected)

            vm.onIntent(Intent.ItemLongPressed(summary))
            vm.onIntent(Intent.EditSelected)

            vm.onIntent(Intent.ItemLongPressed(summary))
            vm.onIntent(Intent.ToggleFavoriteSelected)
            assertEquals(true, repository.item("mail")?.favorite)

            vm.onIntent(Intent.ItemLongPressed(summary))
            vm.onIntent(Intent.OpenWebsiteSelected)

            assertEquals(
                listOf(
                    Effect.Copy(CopyRequest(mail.username, CopyField.Username)),
                    Effect.EditItem("mail"),
                    Effect.OpenUrl(mail.url),
                ),
                effects,
            )
        }

    @Test
    fun openWebsiteWithoutUrlDoesNothing() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.ItemLongPressed(bank.toSummary()))
            vm.onIntent(Intent.OpenWebsiteSelected)
            assertTrue(effects.isEmpty())
        }

    @Test
    fun trashNeedsConfirmation() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.ItemLongPressed(mail.toSummary()))
            vm.onIntent(Intent.TrashSelected)
            assertTrue(vm.state.value.confirmTrash)
            vm.onIntent(Intent.DismissTrash)
            assertNull(repository.item("mail")?.trashedAt)

            vm.onIntent(Intent.ItemLongPressed(mail.toSummary()))
            vm.onIntent(Intent.TrashSelected)
            vm.onIntent(Intent.ConfirmTrash)
            assertNotNull(repository.item("mail")?.trashedAt)
            assertEquals(listOf<Effect>(Effect.Trashed("mail", "Mail")), effects)
            assertFalse(
                vm.state.value.allItems
                    .any { it.id == "mail" },
            )
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun codesFilterShowsLiveCodesAndStopsWhenLeft() =
        runViewModelTest {
            val vm = viewModel()
            assertTrue(
                vm.state.value.codes
                    .isEmpty(),
            )

            vm.onIntent(Intent.FilterChanged(ItemFilter.Codes))
            assertEquals(
                listOf("mail"),
                vm.state.value.others
                    .map { it.id },
            )
            val first = vm.state.value.codes["mail"]
                ?.code
            assertNotNull(first)

            advanceTimeBy(1_001)
            runCurrent()
            val next = vm.state.value.codes["mail"]
                ?.code
            assertTrue(next != first, "code refreshes every second")

            val effects = collectEffects(vm)
            vm.onIntent(Intent.CopyCode("mail"))
            assertEquals(listOf<Effect>(Effect.Copy(CopyRequest(next!!, CopyField.Totp))), effects)

            vm.onIntent(Intent.FilterChanged(ItemFilter.All))
            assertTrue(
                vm.state.value.codes
                    .isEmpty(),
            )
            val calls = totp.calls
            advanceTimeBy(5_000)
            assertEquals(calls, totp.calls)
            vm.stop()
        }

    @Test
    fun simpleNavigationEffects() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.ItemClicked("card"))
            vm.onIntent(Intent.TrashClicked)
            vm.onIntent(Intent.ScanCodeClicked)
            vm.onIntent(Intent.LockClicked)
            assertEquals(listOf(Effect.OpenItem("card"), Effect.OpenTrash, Effect.ScanCode, Effect.Lock), effects)
        }

    @Test
    fun sortSheetClosesOnChoice() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.SortClicked)
            assertEquals(Sheet.Sort, vm.state.value.sheet)
            vm.onIntent(Intent.SortChanged(ItemSort.DateAdded))
            assertEquals(Sheet.None, vm.state.value.sheet)
        }

    @Test
    fun actionCopyFieldsPerType() {
        assertEquals(listOf(CopyField.Username, CopyField.Password), ItemType.Login.actionCopyFields)
        assertEquals(listOf(CopyField.CardNumber, CopyField.CardCvv), ItemType.Card.actionCopyFields)
        assertEquals(listOf(CopyField.Notes), ItemType.Note.actionCopyFields)
    }
}
