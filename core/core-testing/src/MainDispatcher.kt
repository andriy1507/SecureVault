package dev.spaceapps.secvault.core.testing

import dev.spaceapps.secvault.core.presentation.mvi.MviViewModel
import dev.spaceapps.secvault.core.presentation.mvi.UiEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

/**
 * Runs [block] with `Dispatchers.Main` replaced by a test dispatcher, so `viewModelScope` works in
 * common tests. Work launched on Main runs eagerly; use `advanceUntilIdle()` for delays.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun runViewModelTest(block: suspend TestScope.() -> Unit): TestResult {
    val dispatcher = UnconfinedTestDispatcher()
    Dispatchers.setMain(dispatcher)
    return runTest(dispatcher) {
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }
}

/** Collects [viewModel]'s effects into a list for the rest of the test. */
@OptIn(ExperimentalCoroutinesApi::class)
fun <E : UiEffect> TestScope.collectEffects(viewModel: MviViewModel<*, *, E>): List<E> {
    val effects = mutableListOf<E>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
        viewModel.effects.collect { effects += it }
    }
    return effects
}
