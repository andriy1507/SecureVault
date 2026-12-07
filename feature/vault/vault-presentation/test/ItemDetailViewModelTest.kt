package dev.spaceapps.secvault.feature.vault.presentation.detail

import dev.spaceapps.secvault.core.domain.model.PasswordHistoryEntry
import dev.spaceapps.secvault.core.testing.FakeVaultItemRepository
import dev.spaceapps.secvault.core.testing.VaultItemFixtures
import dev.spaceapps.secvault.core.testing.collectEffects
import dev.spaceapps.secvault.core.testing.runViewModelTest
import dev.spaceapps.secvault.feature.vault.domain.passkey.DeletePasskeyUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.GenerateTotpUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.GetVaultItemUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.MoveToTrashUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.ToggleFavoriteUseCase
import dev.spaceapps.secvault.feature.vault.presentation.FakeTotpGenerator
import dev.spaceapps.secvault.feature.vault.presentation.common.CopyField
import dev.spaceapps.secvault.feature.vault.presentation.common.CopyRequest
import dev.spaceapps.secvault.feature.vault.presentation.detail.ItemDetailContract.Effect
import dev.spaceapps.secvault.feature.vault.presentation.detail.ItemDetailContract.Intent
import dev.spaceapps.secvault.feature.vault.presentation.stop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ItemDetailViewModelTest {
    private val login = VaultItemFixtures
        .login(
            id = "a",
            password = "pw",
            totpSecret = "SECRET",
            passkeys = listOf(
                VaultItemFixtures.passkey(credentialId = "k1"),
                VaultItemFixtures.passkey(credentialId = "k2"),
            ),
        ).copy(passwordHistory = listOf(PasswordHistoryEntry("old", 1)))
    private val card = VaultItemFixtures.card(id = "c")
    private val repository = FakeVaultItemRepository(login, card)

    private fun viewModel() =
        ItemDetailViewModel(
            GetVaultItemUseCase(repository),
            ToggleFavoriteUseCase(repository),
            MoveToTrashUseCase(repository),
            GenerateTotpUseCase(FakeTotpGenerator("SECRET")),
            DeletePasskeyUseCase(repository),
        )

    @Test
    fun loadsItemWithLiveCode() =
        runViewModelTest {
            val vm = viewModel()
            assertTrue(vm.state.value.isLoading)
            vm.onIntent(Intent.Load("a"))
            assertFalse(vm.state.value.isLoading)
            assertEquals(login, vm.state.value.item)
            assertNotNull(vm.state.value.totp)
            vm.stop()
        }

    @Test
    fun itemWithoutSecretHasNoCode() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load("c"))
            assertNull(vm.state.value.totp)
        }

    @Test
    fun missingItemIsNotFound() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load("missing"))
            assertTrue(vm.state.value.notFound)
            assertNull(vm.state.value.item)
        }

    @Test
    fun revealTogglesAreIndependent() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load("c"))
            vm.onIntent(Intent.TogglePasswordVisible)
            assertTrue(vm.state.value.passwordVisible)
            assertFalse(vm.state.value.cvvVisible)
            vm.onIntent(Intent.ToggleCvvVisible)
            vm.onIntent(Intent.TogglePasswordVisible)
            assertFalse(vm.state.value.passwordVisible)
            assertTrue(vm.state.value.cvvVisible)
        }

    @Test
    fun copySendsFieldValuesAndSkipsEmptyOnes() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load("a"))
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Copy(CopyField.Password))
            vm.onIntent(Intent.Copy(CopyField.CardNumber)) // empty on a login
            vm.onIntent(Intent.Copy(CopyField.Totp))
            vm.onIntent(Intent.CopyHistory(0))
            vm.onIntent(Intent.CopyHistory(5))
            assertEquals(
                listOf<Effect>(
                    Effect.Copy(CopyRequest("pw", CopyField.Password)),
                    Effect.Copy(
                        CopyRequest(
                            vm.state.value.totp!!
                                .code,
                            CopyField.Totp,
                        ),
                    ),
                    Effect.Copy(CopyRequest("old", CopyField.History)),
                ),
                effects,
            )
            vm.stop()
        }

    @Test
    fun toggleFavoriteReloads() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load("c"))
            vm.onIntent(Intent.ToggleFavorite)
            assertEquals(
                true,
                vm.state.value.item
                    ?.favorite,
            )
        }

    @Test
    fun editOpenWebsiteAndBack() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load("a"))
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Edit)
            vm.onIntent(Intent.OpenWebsite)
            vm.onIntent(Intent.Back)
            assertEquals(listOf(Effect.Edit("a"), Effect.OpenUrl(login.url), Effect.Close), effects)
            vm.stop()
        }

    @Test
    fun trashAfterConfirmation() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load("c"))
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Trash)
            assertTrue(vm.state.value.confirmTrash)
            vm.onIntent(Intent.DismissTrash)
            assertNull(repository.item("c")?.trashedAt)

            vm.onIntent(Intent.Trash)
            vm.onIntent(Intent.ConfirmTrash)
            assertFalse(vm.state.value.confirmTrash)
            assertNotNull(repository.item("c")?.trashedAt)
            assertEquals(listOf<Effect>(Effect.Trashed("c", card.title)), effects)
        }

    @Test
    fun deletePasskeyAfterConfirmation() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load("a"))
            vm.onIntent(Intent.DeletePasskey("k1"))
            assertEquals("k1", vm.state.value.confirmDeletePasskey)
            vm.onIntent(Intent.DismissDeletePasskey)
            assertEquals(2, repository.item("a")?.passkeys?.size)

            vm.onIntent(Intent.DeletePasskey("k1"))
            vm.onIntent(Intent.ConfirmDeletePasskey)
            assertNull(vm.state.value.confirmDeletePasskey)
            assertEquals(listOf("k2"), repository.item("a")?.passkeys?.map { it.credentialId })
            assertEquals(
                listOf("k2"),
                vm.state.value.item
                    ?.passkeys
                    ?.map { it.credentialId },
            )
            vm.stop()
        }

    @Test
    fun stateNeverPrintsSecrets() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Load("a"))
            assertFalse("pw" in vm.state.value.toString())
            vm.stop()
        }
}
