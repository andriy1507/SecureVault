package dev.spaceapps.secvault.feature.vault.presentation.edit

import dev.spaceapps.secvault.core.domain.model.ItemType
import dev.spaceapps.secvault.core.domain.model.PasswordOptions
import dev.spaceapps.secvault.core.domain.usecase.EstimateStrengthUseCase
import dev.spaceapps.secvault.core.domain.usecase.GeneratePasswordUseCase
import dev.spaceapps.secvault.core.domain.usecase.SaveVaultItemUseCase
import dev.spaceapps.secvault.core.testing.FakeVaultItemRepository
import dev.spaceapps.secvault.core.testing.SeededRandom
import dev.spaceapps.secvault.core.testing.VaultItemFixtures
import dev.spaceapps.secvault.core.testing.collectEffects
import dev.spaceapps.secvault.core.testing.runViewModelTest
import dev.spaceapps.secvault.feature.vault.domain.usecase.GetVaultItemUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.MoveToTrashUseCase
import dev.spaceapps.secvault.feature.vault.presentation.edit.ItemEditContract.Effect
import dev.spaceapps.secvault.feature.vault.presentation.edit.ItemEditContract.Error
import dev.spaceapps.secvault.feature.vault.presentation.edit.ItemEditContract.Field
import dev.spaceapps.secvault.feature.vault.presentation.edit.ItemEditContract.Intent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ItemEditViewModelTest {
    private val login = VaultItemFixtures.login(
        id = "a",
        password = "old-pw",
        uris = listOf("https://a.com", "https://b.com"),
    )
    private val card = VaultItemFixtures.card(id = "c", cardExpiry = "12/30")
    private val repository = FakeVaultItemRepository(login, card)

    private fun viewModel() =
        ItemEditViewModel(
            GetVaultItemUseCase(repository),
            SaveVaultItemUseCase(repository),
            MoveToTrashUseCase(repository),
            GeneratePasswordUseCase(SeededRandom()),
            EstimateStrengthUseCase(),
        )

    private fun newItem(
        type: ItemType = ItemType.Login,
        title: String = "",
    ) = Intent.Load(id = null, type = type, title = title)

    @Test
    fun newItemIsPrefilled() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load(null, ItemType.Login, "Netflix", username = "me", totpSecret = "S"))
            val s = vm.state.value
            assertTrue(s.isNew)
            assertFalse(s.isLoading)
            assertEquals("Netflix", s.draft.title)
            assertEquals("me", s.draft.username)
            assertEquals("S", s.draft.totpSecret)
        }

    @Test
    fun loadIsIgnoredAfterFirstTime() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(newItem(title = "First"))
            vm.onIntent(Intent.FieldChanged(Field.Title, "Typed"))
            vm.onIntent(newItem(title = "Second")) // e.g. recomposition
            assertEquals("Typed", vm.state.value.draft.title)
        }

    @Test
    fun existingItemLoadsWithUrisAsRows() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load("a", ItemType.Login, ""))
            val s = vm.state.value
            assertEquals("a", s.itemId)
            assertEquals(login.uris, s.extraUris)
            assertTrue(s.draft.uris.isEmpty())
            assertNotNull(s.strength)
        }

    @Test
    fun existingCardIsEditedAsDigits() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load("c", ItemType.Card, ""))
            assertEquals("1230", vm.state.value.draft.cardExpiry)
        }

    @Test
    fun missingItemCloses() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Load("missing", ItemType.Login, ""))
            assertEquals(listOf<Effect>(Effect.Close), effects)
        }

    @Test
    fun typeCanChangeOnlyForNewItems() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load("a", ItemType.Login, ""))
            vm.onIntent(Intent.TypeChanged(ItemType.Note))
            assertEquals(ItemType.Login, vm.state.value.draft.type)

            val fresh = viewModel()
            fresh.onIntent(newItem())
            fresh.onIntent(Intent.TypeChanged(ItemType.Card))
            assertEquals(ItemType.Card, fresh.state.value.draft.type)
        }

    @Test
    fun passwordStrengthFollowsTyping() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(newItem())
            assertNull(vm.state.value.strength)
            vm.onIntent(Intent.FieldChanged(Field.Password, "x"))
            assertNotNull(vm.state.value.strength)
            vm.onIntent(Intent.FieldChanged(Field.Password, ""))
            assertNull(vm.state.value.strength)
        }

    @Test
    fun generatedPasswordIsShown() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(newItem())
            vm.onIntent(Intent.GeneratePassword)
            assertEquals(PasswordOptions().length, vm.state.value.draft.password.length)
            assertTrue(vm.state.value.passwordVisible)
        }

    @Test
    fun cardFieldsAreSanitisedAndValidatedLive() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(newItem(ItemType.Card))
            vm.onIntent(Intent.FieldChanged(Field.CardNumber, "4111 1111 1111 1112"))
            assertEquals("4111111111111112", vm.state.value.draft.cardNumber)
            assertNotNull(vm.state.value.cardValidation.number)

            vm.onIntent(Intent.FieldChanged(Field.CardNumber, "4111111111111111"))
            assertNull(vm.state.value.cardValidation.number)
        }

    @Test
    fun uriRowsAddEditAndRemove() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(newItem())
            vm.onIntent(Intent.AddUri)
            vm.onIntent(Intent.AddUri)
            vm.onIntent(Intent.UriChanged(0, "https://x.com"))
            vm.onIntent(Intent.UriChanged(9, "ignored"))
            vm.onIntent(Intent.RemoveUri(1))
            vm.onIntent(Intent.RemoveUri(9))
            assertEquals(listOf("https://x.com"), vm.state.value.extraUris)
        }

    @Test
    fun scannedCodeFillsOnlyEmptyFields() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(newItem(title = "Mine"))
            vm.onIntent(Intent.TotpScanned(issuer = "GitHub", account = "octo", secret = "S"))
            val d = vm.state.value.draft
            assertEquals("Mine", d.title)
            assertEquals("octo", d.username)
            assertEquals("S", d.totpSecret)
        }

    @Test
    fun saveWithoutTitleShowsErrorUntilTyping() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(newItem())
            vm.onIntent(Intent.Save)
            assertEquals(Error.TitleRequired, vm.state.value.error)
            assertFalse(vm.state.value.isSaving)
            vm.onIntent(Intent.FieldChanged(Field.Title, "T"))
            assertNull(vm.state.value.error)
        }

    @Test
    fun invalidCardMarksAllFields() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(newItem(ItemType.Card, "Card"))
            vm.onIntent(Intent.FieldChanged(Field.CardNumber, "4111111111111112"))
            vm.onIntent(Intent.Save)
            assertTrue(vm.state.value.showCardErrors)
            assertFalse(vm.state.value.isSaving)
            assertEquals(2, repository.items.value.size)
        }

    @Test
    fun saveNewItemIncludesUriRows() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(newItem(title = "New"))
            vm.onIntent(Intent.AddUri)
            vm.onIntent(Intent.UriChanged(0, "https://new.com"))
            vm.onIntent(Intent.ToggleFavorite)
            vm.onIntent(Intent.Save)

            val saved = assertIs<Effect.Saved>(effects.single())
            assertTrue(saved.isNew)
            val item = assertNotNull(repository.item(saved.id))
            assertEquals(listOf("https://new.com"), item.uris)
            assertTrue(item.favorite)
        }

    @Test
    fun saveExistingKeepsIdAndHistory() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Load("a", ItemType.Login, ""))
            vm.onIntent(Intent.FieldChanged(Field.Password, "new-pw"))
            vm.onIntent(Intent.Save)
            assertEquals(listOf<Effect>(Effect.Saved("a", isNew = false)), effects)
            assertEquals(listOf("old-pw"), repository.item("a")?.passwordHistory?.map { it.password })
            assertEquals(login.uris, repository.item("a")?.uris)
        }

    @Test
    fun storageFailureIsReported() =
        runViewModelTest {
            repository.saveError = IllegalStateException("disk full")
            val vm = viewModel()
            vm.onIntent(newItem(title = "T"))
            vm.onIntent(Intent.Save)
            assertEquals(Error.SaveFailed("disk full"), vm.state.value.error)
            assertFalse(vm.state.value.isSaving)
        }

    @Test
    fun trashOnlyForExistingItems() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Load("a", ItemType.Login, ""))
            vm.onIntent(Intent.Trash)
            assertTrue(vm.state.value.confirmTrash)
            vm.onIntent(Intent.ConfirmTrash)
            assertNotNull(repository.item("a")?.trashedAt)
            assertEquals(listOf<Effect>(Effect.Trashed("a", login.title)), effects)

            val fresh = viewModel()
            fresh.onIntent(newItem(title = "x"))
            fresh.onIntent(Intent.ConfirmTrash) // nothing to trash
        }

    @Test
    fun closeAndToggles() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(newItem())
            vm.onIntent(Intent.TogglePasswordVisible)
            vm.onIntent(Intent.ToggleCvvVisible)
            assertTrue(vm.state.value.passwordVisible && vm.state.value.cvvVisible)
            vm.onIntent(Intent.Close)
            assertEquals(listOf<Effect>(Effect.Close), effects)
        }
}
