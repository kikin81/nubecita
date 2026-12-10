package net.kikin.nubecita.screenshots

import android.content.Context
import net.kikin.nubecita.core.testing.android.MockEngineHandlerHolder

/**
 * Production: nothing to serve. The capture journey skips itself on this
 * flavor (it needs the bench build's signed-in session); this exists so the
 * journey, which is compiled for both flavors, has the same call to make.
 */
@Suppress("UNUSED_PARAMETER")
internal fun serveBenchFixtures(
    network: MockEngineHandlerHolder,
    context: Context,
) = Unit
