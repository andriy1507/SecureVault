package dev.spaceapps.secvault.feature.generator.presentation

import dev.spaceapps.secvault.core.domain.model.PasswordOptions
import dev.spaceapps.secvault.core.domain.usecase.EstimateStrengthUseCase
import dev.spaceapps.secvault.core.domain.usecase.GeneratePasswordUseCase
import dev.spaceapps.secvault.core.testing.SeededRandom
import dev.spaceapps.secvault.core.testing.collectEffects
import dev.spaceapps.secvault.core.testing.runViewModelTest
import dev.spaceapps.secvault.feature.generator.domain.model.GeneratedValue
import dev.spaceapps.secvault.feature.generator.domain.model.GeneratorMode
import dev.spaceapps.secvault.feature.generator.domain.model.PassphraseOptions
import dev.spaceapps.secvault.feature.generator.domain.model.PassphraseSeparator
import dev.spaceapps.secvault.feature.generator.domain.model.UsernameType
import dev.spaceapps.secvault.feature.generator.domain.repository.GeneratorHistoryRepository
import dev.spaceapps.secvault.feature.generator.domain.repository.GeneratorWordsSource
import dev.spaceapps.secvault.feature.generator.domain.usecase.AddToGeneratorHistoryUseCase
import dev.spaceapps.secvault.feature.generator.domain.usecase.ClearGeneratorHistoryUseCase
import dev.spaceapps.secvault.feature.generator.domain.usecase.GeneratePassphraseUseCase
import dev.spaceapps.secvault.feature.generator.domain.usecase.GenerateUsernameUseCase
import dev.spaceapps.secvault.feature.generator.domain.usecase.ObserveGeneratorHistoryUseCase
import dev.spaceapps.secvault.feature.generator.presentation.GeneratorContract.Effect
import dev.spaceapps.secvault.feature.generator.presentation.GeneratorContract.Intent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow

class GeneratorViewModelTest {
    private class FakeHistory : GeneratorHistoryRepository {
        override val history = MutableStateFlow<List<GeneratedValue>>(emptyList())

        override fun add(value: GeneratedValue) {
            history.value = listOf(value) + history.value
        }

        override fun clear() {
            history.value = emptyList()
        }
    }

    private val history = FakeHistory()
    private val words = GeneratorWordsSource { listOf("maple", "orbit", "velvet", "harbor") }

    private fun viewModel(): GeneratorViewModel {
        val random = SeededRandom()
        return GeneratorViewModel(
            GeneratePasswordUseCase(random),
            GeneratePassphraseUseCase(random, words),
            GenerateUsernameUseCase(random, words),
            EstimateStrengthUseCase(),
            ObserveGeneratorHistoryUseCase(history),
            AddToGeneratorHistoryUseCase(history),
            ClearGeneratorHistoryUseCase(history),
        )
    }

    @Test
    fun generatesPasswordWithStrengthOnStart() =
        runViewModelTest {
            val s = viewModel().state.value
            assertEquals(GeneratorMode.Password, s.mode)
            assertEquals(PasswordOptions().length, s.value.length)
            assertNotNull(s.strength)
        }

    @Test
    fun optionsChangeRegenerates() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.PasswordOptionsChanged(PasswordOptions(length = 32)))
            assertEquals(32, vm.state.value.value.length)
        }

    @Test
    fun regenerateGivesANewValue() =
        runViewModelTest {
            val vm = viewModel()
            val before = vm.state.value.value
            vm.onIntent(Intent.Regenerate)
            assertNotEquals(before, vm.state.value.value)
        }

    @Test
    fun passphraseModeUsesSeparatorAndClosesDialog() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.ModeChanged(GeneratorMode.Passphrase))
            vm.onIntent(Intent.PassphraseOptionsChanged(PassphraseOptions(words = 5, includeNumber = false)))
            vm.onIntent(Intent.ShowSeparatorDialog(true))
            vm.onIntent(Intent.SeparatorChosen(PassphraseSeparator.Underscore))

            val s = vm.state.value
            assertFalse(s.showSeparatorDialog)
            assertEquals(5, s.value.split("_").size, s.value)
            assertNotNull(s.strength)
        }

    @Test
    fun usernameModeHasNoStrength() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.ModeChanged(GeneratorMode.Username))
            vm.onIntent(Intent.UsernameTypeChanged(UsernameType.RandomCharacters))
            assertNull(vm.state.value.strength)
            assertTrue(
                vm.state.value.value
                    .isNotEmpty(),
            )
        }

    @Test
    fun copyAddsToHistoryAndSendsEffect() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            val value = vm.state.value.value
            vm.onIntent(Intent.Copy)
            assertEquals(listOf<Effect>(Effect.Copy(value, GeneratorMode.Password)), effects)
            assertEquals(
                listOf(value),
                vm.state.value.history
                    .map { it.value },
            )
        }

    @Test
    fun copyFromHistoryUsesThatEntry() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            val first = vm.state.value.value
            vm.onIntent(Intent.Copy)
            vm.onIntent(Intent.Regenerate)
            vm.onIntent(Intent.Copy)
            vm.onIntent(Intent.CopyHistory(1)) // newest first, so 1 is the first copy
            vm.onIntent(Intent.CopyHistory(99))
            assertEquals(3, effects.size)
            assertEquals(Effect.Copy(first, GeneratorMode.Password), effects.last())
        }

    @Test
    fun clearHistoryEmptiesAndClosesSheet() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Copy)
            vm.onIntent(Intent.ShowHistory(true))
            vm.onIntent(Intent.ClearHistory)
            assertTrue(
                vm.state.value.history
                    .isEmpty(),
            )
            assertFalse(vm.state.value.showHistory)
        }

    @Test
    fun stateAndEffectNeverPrintTheValue() =
        runViewModelTest {
            val vm = viewModel()
            val value = vm.state.value.value
            assertFalse(value in vm.state.value.toString())
            assertFalse(value in Effect.Copy(value, GeneratorMode.Password).toString())
        }
}
