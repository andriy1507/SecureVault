package dev.spaceapps.secvault.core.presentation.mvi

import dev.spaceapps.secvault.core.testing.collectEffects
import dev.spaceapps.secvault.core.testing.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals

class MviViewModelTest {
    private data class State(
        val count: Int = 0,
    ) : UiState

    private sealed interface Intent : UiIntent {
        data object Increment : Intent

        data class Say(
            val text: String,
        ) : Intent
    }

    private data class Effect(
        val text: String,
    ) : UiEffect

    private class CounterViewModel : MviViewModel<Intent, State, Effect>(State()) {
        override fun handleIntent(intent: Intent) {
            when (intent) {
                Intent.Increment -> setState { copy(count = currentState.count + 1) }
                is Intent.Say -> sendEffect(Effect(intent.text))
            }
        }
    }

    @Test
    fun intentsUpdateState() =
        runViewModelTest {
            val vm = CounterViewModel()
            assertEquals(0, vm.state.value.count)
            repeat(3) { vm.onIntent(Intent.Increment) }
            assertEquals(3, vm.state.value.count)
        }

    @Test
    fun effectsAreDeliveredOnceInOrder() =
        runViewModelTest {
            val vm = CounterViewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Say("a"))
            vm.onIntent(Intent.Say("b"))
            assertEquals(listOf(Effect("a"), Effect("b")), effects)
        }

    @Test
    fun effectsSentBeforeCollectionAreBuffered() =
        runViewModelTest {
            val vm = CounterViewModel()
            vm.onIntent(Intent.Say("early"))
            assertEquals(listOf(Effect("early")), collectEffects(vm))
        }
}
