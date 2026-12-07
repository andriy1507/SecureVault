package dev.spaceapps.secvault.feature.settings.presentation

import dev.spaceapps.secvault.core.domain.model.LockState
import dev.spaceapps.secvault.core.testing.FakeVaultKeysRepository
import dev.spaceapps.secvault.core.testing.TEST_ACCOUNT_ID
import dev.spaceapps.secvault.core.testing.collectEffects
import dev.spaceapps.secvault.core.testing.runViewModelTest
import dev.spaceapps.secvault.feature.settings.domain.AppSettings
import dev.spaceapps.secvault.feature.settings.domain.AppTheme
import dev.spaceapps.secvault.feature.settings.domain.AutoLock
import dev.spaceapps.secvault.feature.settings.domain.ClipboardClear
import dev.spaceapps.secvault.feature.settings.domain.DELETE_CONFIRMATION
import dev.spaceapps.secvault.feature.settings.domain.DeleteAccountUseCase
import dev.spaceapps.secvault.feature.settings.domain.GetAccountIdForSettingsUseCase
import dev.spaceapps.secvault.feature.settings.domain.LockNowUseCase
import dev.spaceapps.secvault.feature.settings.domain.ObserveSettingsUseCase
import dev.spaceapps.secvault.feature.settings.domain.SettingsRepository
import dev.spaceapps.secvault.feature.settings.domain.UpdateSettingsUseCase
import dev.spaceapps.secvault.feature.settings.presentation.SettingsContract.Dialog
import dev.spaceapps.secvault.feature.settings.presentation.SettingsContract.Effect
import dev.spaceapps.secvault.feature.settings.presentation.SettingsContract.Intent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow

class SettingsViewModelTest {
    private class FakeSettingsRepository : SettingsRepository {
        override val settings = MutableStateFlow(AppSettings())

        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            settings.value = transform(settings.value)
        }

        override suspend fun reset() {
            settings.value = AppSettings()
        }
    }

    private val keys = FakeVaultKeysRepository(LockState.Unlocked)
    private val settings = FakeSettingsRepository()

    private fun viewModel() =
        SettingsViewModel(
            ObserveSettingsUseCase(settings),
            GetAccountIdForSettingsUseCase(keys),
            UpdateSettingsUseCase(settings),
            LockNowUseCase(keys),
            DeleteAccountUseCase(keys, settings),
        )

    @Test
    fun showsStoredSettingsAndAccountId() =
        runViewModelTest {
            settings.settings.value = AppSettings(theme = AppTheme.Dark)
            val vm = viewModel()
            assertEquals(AppTheme.Dark, vm.state.value.settings.theme)
            assertEquals(TEST_ACCOUNT_ID, vm.state.value.accountId)
        }

    @Test
    fun choicesAreSavedAndCloseTheDialog() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.ShowDialog(Dialog.AutoLock))
            assertEquals(Dialog.AutoLock, vm.state.value.dialog)

            vm.onIntent(Intent.AutoLockChosen(AutoLock.FiveMinutes))
            vm.onIntent(Intent.ThemeChosen(AppTheme.Light))
            vm.onIntent(Intent.ClipboardClearChosen(ClipboardClear.TenSeconds))
            vm.onIntent(Intent.DynamicColorChanged(true))
            vm.onIntent(Intent.BlockScreenshotsChanged(false))

            assertEquals(Dialog.None, vm.state.value.dialog)
            val expected = AppSettings(
                theme = AppTheme.Light,
                dynamicColor = true,
                autoLock = AutoLock.FiveMinutes,
                clipboardClear = ClipboardClear.TenSeconds,
                blockScreenshots = false,
            )
            assertEquals(expected, settings.settings.value)
            assertEquals(expected, vm.state.value.settings)
        }

    @Test
    fun copyIdSendsEffect() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.CopyId)
            assertEquals(listOf<Effect>(Effect.CopyId(TEST_ACCOUNT_ID)), effects)
        }

    @Test
    fun copyIdWithoutAccountDoesNothing() =
        runViewModelTest {
            keys.accountId = null
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.CopyId)
            assertTrue(effects.isEmpty())
        }

    @Test
    fun deleteNeedsTheConfirmationWord() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.ShowDialog(Dialog.DeleteAccount))
            vm.onIntent(Intent.DeleteConfirmationChanged("delete"))
            assertFalse(vm.state.value.canDelete)
            vm.onIntent(Intent.ConfirmDeleteAccount)
            assertEquals(0, keys.deleteCalls)

            vm.onIntent(Intent.DeleteConfirmationChanged(" $DELETE_CONFIRMATION "))
            assertTrue(vm.state.value.canDelete)
            vm.onIntent(Intent.ConfirmDeleteAccount)
            assertEquals(1, keys.deleteCalls)
            assertEquals(LockState.NoVault, keys.lockState.value)
        }

    @Test
    fun reopeningDialogClearsTypedConfirmation() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.DeleteConfirmationChanged(DELETE_CONFIRMATION))
            vm.onIntent(Intent.ShowDialog(Dialog.DeleteAccount))
            assertEquals("", vm.state.value.deleteConfirmation)
        }

    @Test
    fun lockNowLocks() =
        runViewModelTest {
            viewModel().onIntent(Intent.LockNow)
            assertEquals(LockState.Locked, keys.lockState.value)
        }
}
