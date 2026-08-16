/*
 * Copyright © 2017-2025 WireGuard LLC. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.wireguard.android.model

import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Feature: on-demand-mode, Property 8: Debounce Evaluates Final State Only
 *
 * Validates: Requirements 6.5
 *
 * For any sequence of network change events arriving within 2 seconds of each other,
 * the system SHALL evaluate on-demand rules exactly once, using only the network state
 * from the final event in the sequence.
 */
@OptIn(ExperimentalKotest::class, ExperimentalCoroutinesApi::class)
class DebouncePropertyTest {

    companion object {
        private const val DEBOUNCE_DELAY_MS = 2000L
    }

    /**
     * A testable debounce handler that mirrors the cancel-and-relaunch pattern
     * used in NetworkMonitor.onConnectivityChanged().
     *
     * Each call to [onEvent] cancels any pending debounce job and starts a new one.
     * After DEBOUNCE_DELAY_MS, the handler evaluates rules using the most recent state.
     */
    private class DebounceHandler(private val scope: TestScope) {
        private var debounceJob: Job? = null
        private var currentState: NetworkType = NetworkType.UNKNOWN
        val evaluatedStates = mutableListOf<NetworkType>()

        fun onEvent(networkType: NetworkType) {
            currentState = networkType
            debounceJob?.cancel()
            debounceJob = scope.launch {
                delay(DEBOUNCE_DELAY_MS)
                evaluateRules()
            }
        }

        private fun evaluateRules() {
            evaluatedStates.add(currentState)
        }
    }

    /**
     * Generator for network types.
     */
    private val arbNetworkType: Arb<NetworkType> = Arb.element(
        NetworkType.CELLULAR,
        NetworkType.WIFI,
        NetworkType.OTHER,
        NetworkType.UNKNOWN
    )

    /**
     * Generator for a sequence of rapid network change events (2 to 10 events).
     * Each event arrives within a short interval (0..500ms) so the entire sequence
     * fits within the 2-second debounce window.
     */
    private data class NetworkEvent(val networkType: NetworkType, val delayBeforeMs: Long)

    private val arbEventSequence: Arb<List<NetworkEvent>> = arbitrary {
        val count = Arb.int(2..10).bind()
        buildList {
            repeat(count) { index ->
                val networkType = arbNetworkType.bind()
                // First event has no delay; subsequent events arrive within 0-500ms of each other
                // ensuring total sequence is well within the 2-second debounce window
                val delayBefore = if (index == 0) 0L else Arb.long(0L..500L).bind()
                add(NetworkEvent(networkType, delayBefore))
            }
        }
    }

    @Test
    fun `rapid events within debounce window evaluate exactly once with final state`() = runTest {
        checkAll(PropTestConfig(iterations = 100), arbEventSequence) { events ->
            val handler = DebounceHandler(this@runTest)

            // Fire all events rapidly within the debounce window
            for (event in events) {
                if (event.delayBeforeMs > 0) {
                    advanceTimeBy(event.delayBeforeMs)
                }
                handler.onEvent(event.networkType)
            }

            // At this point, no evaluation should have happened yet
            // (all events within debounce window, last event just fired)
            assertEquals(
                "No evaluation should occur before debounce delay expires",
                0,
                handler.evaluatedStates.size
            )

            // Advance time past the debounce delay
            advanceTimeBy(DEBOUNCE_DELAY_MS + 1)

            // Exactly one evaluation should have occurred
            assertEquals(
                "Rules should be evaluated exactly once after debounce settles",
                1,
                handler.evaluatedStates.size
            )

            // The evaluation should use the final event's network state
            val expectedFinalState = events.last().networkType
            assertEquals(
                "Evaluation should use the network state from the final event",
                expectedFinalState,
                handler.evaluatedStates.first()
            )
        }
    }

    @Test
    fun `single event evaluates exactly once after debounce delay`() = runTest {
        checkAll(PropTestConfig(iterations = 100), arbNetworkType) { networkType ->
            val handler = DebounceHandler(this@runTest)

            handler.onEvent(networkType)

            // No evaluation before delay
            assertEquals(0, handler.evaluatedStates.size)

            // Advance past debounce delay
            advanceTimeBy(DEBOUNCE_DELAY_MS + 1)

            // Exactly one evaluation with the correct state
            assertEquals(1, handler.evaluatedStates.size)
            assertEquals(networkType, handler.evaluatedStates.first())
        }
    }

    @Test
    fun `events separated by more than debounce window trigger multiple evaluations`() = runTest {
        checkAll(PropTestConfig(iterations = 100), arbNetworkType, arbNetworkType) { firstType, secondType ->
            val handler = DebounceHandler(this@runTest)

            // First event
            handler.onEvent(firstType)

            // Wait for debounce to complete
            advanceTimeBy(DEBOUNCE_DELAY_MS + 1)

            assertEquals(1, handler.evaluatedStates.size)
            assertEquals(firstType, handler.evaluatedStates[0])

            // Second event after the first has settled
            handler.onEvent(secondType)

            // Wait for second debounce to complete
            advanceTimeBy(DEBOUNCE_DELAY_MS + 1)

            // Two evaluations total, each with correct state
            assertEquals(2, handler.evaluatedStates.size)
            assertEquals(secondType, handler.evaluatedStates[1])
        }
    }
}
