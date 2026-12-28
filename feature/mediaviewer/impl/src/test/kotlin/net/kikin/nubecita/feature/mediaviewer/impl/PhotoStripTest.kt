package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PhotoStripTest {
    @Test
    fun `with three photos or more there is one on either side of the open one`() {
        assertEquals(392.dp, photoStripWidth(photoCount = 3))
        assertEquals(392.dp, photoStripWidth(photoCount = 10))
    }

    @Test
    fun `with two photos there is no empty place`() {
        assertEquals(292.dp, photoStripWidth(photoCount = 2))
    }
}
