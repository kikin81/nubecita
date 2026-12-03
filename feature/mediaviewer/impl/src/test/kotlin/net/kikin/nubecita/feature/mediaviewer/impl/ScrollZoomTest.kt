package net.kikin.nubecita.feature.mediaviewer.impl

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ScrollZoomTest {
    @Test fun `a wheel without ctrl does not zoom`() {
        assertNull(scrollZoomFactor(scrollDeltaY = -1f, isCtrlPressed = false))
        assertNull(scrollZoomFactor(scrollDeltaY = 1f, isCtrlPressed = false))
    }

    @Test fun `ctrl and wheel up zooms in a notch`() = assertEquals(1.1f, checkNotNull(scrollZoomFactor(scrollDeltaY = -1f, isCtrlPressed = true)), 1e-4f)

    @Test fun `ctrl and wheel down zooms out a notch`() = assertEquals(1f / 1.1f, checkNotNull(scrollZoomFactor(scrollDeltaY = 1f, isCtrlPressed = true)), 1e-4f)

    @Test fun `no scroll does not zoom`() = assertNull(scrollZoomFactor(scrollDeltaY = 0f, isCtrlPressed = true))
}
