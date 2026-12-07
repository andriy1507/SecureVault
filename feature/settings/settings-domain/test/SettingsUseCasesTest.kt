package dev.spaceapps.secvault.feature.settings.domain

import dev.spaceapps.secvault.core.domain.model.LockState
import dev.spaceapps.secvault.core.testing.FakeVaultKeysRepository
import dev.spaceapps.secvault.core.testing.TEST_ACCOUNT_ID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class SettingsUseCasesTest {
    private val keys = FakeVaultKeysRepository(LockState.Unlocked)
    private val settings = FakeSettingsRepository()

    @Test
    fun defaultsAreSafe() {
        val defaults = AppSettings()
        assertEquals(true, defaults.blockScreenshots)
        assertEquals(AutoLock.OneMinute, defaults.autoLock)
        assertEquals(ClipboardClear.ThirtySeconds, defaults.clipboardClear)
    }

    @Test
    fun updateIsObserved() =
        runTest {
            UpdateSettingsUseCase(settings).invoke { it.copy(theme = AppTheme.Dark, autoLock = AutoLock.Immediately) }
            val current = ObserveSettingsUseCase(settings)().first()
            assertEquals(AppTheme.Dark, current.theme)
            assertEquals(AutoLock.Immediately, current.autoLock)
        }

    @Test
    fun lockNowLocks() {
        LockNowUseCase(keys)()
        assertEquals(LockState.Locked, keys.lockState.value)
    }

    @Test
    fun accountIdComesFromKeys() =
        runTest {
            assertEquals(TEST_ACCOUNT_ID, GetAccountIdForSettingsUseCase(keys)())
        }

    @Test
    fun deleteAccountErasesVaultAndResetsSettings() =
        runTest {
            settings.update { it.copy(theme = AppTheme.Dark) }
            DeleteAccountUseCase(keys, settings)()
            assertEquals(1, keys.deleteCalls)
            assertNull(keys.accountId)
            assertEquals(AppSettings(), settings.settings.first())
        }

    @Test
    fun settingsAreKeptWhenVaultDeletionFails() =
        runTest {
            settings.update { it.copy(theme = AppTheme.Dark) }
            keys.deleteError = IllegalStateException("disk")
            assertFailsWith<IllegalStateException> { DeleteAccountUseCase(keys, settings)() }
            assertEquals(AppTheme.Dark, settings.settings.first().theme)
        }
}
