package net.kikin.nubecita.screenshots

import android.content.Context
import net.kikin.nubecita.core.auth.di.benchXrpcRequestHandler
import net.kikin.nubecita.core.testing.android.MockEngineHandlerHolder

/**
 * Bench: answer the app's requests from the bench build's bundled fixtures.
 *
 * `MockEngineModule` replaces the network engine in every instrumented test,
 * the bench build's included, and its handler answers 501 until a test sets
 * one. Without this the capture journey's feed, threads and profile load
 * nothing on a fresh install and show their error states.
 */
internal fun serveBenchFixtures(
    network: MockEngineHandlerHolder,
    context: Context,
) {
    network.handler = benchXrpcRequestHandler(context)
}
