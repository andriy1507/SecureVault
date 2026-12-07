package dev.spaceapps.secvault.feature.settings.domain

import kotlinx.coroutines.flow.MutableStateFlow

class FakeSettingsRepository(
    initial: AppSettings = AppSettings(),
) : SettingsRepository {
    override val settings = MutableStateFlow(initial)

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        settings.value = transform(settings.value)
    }

    override suspend fun reset() {
        settings.value = AppSettings()
    }
}
