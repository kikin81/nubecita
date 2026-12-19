package net.kikin.nubecita.feature.composer.impl.internal

import net.kikin.nubecita.feature.composer.impl.R
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RemovePostDialogActionsTest {
    @Test
    fun `cancel comes first and delete is destructive`() {
        var cancelled = 0
        var confirmed = 0
        val actions = removePostDialogActions(onCancel = { cancelled++ }, onConfirm = { confirmed++ })

        assertEquals(listOf(R.string.composer_discard_cancel, R.string.composer_remove_post_confirm), actions.map { it.label })
        assertFalse(actions[0].destructive)
        assertTrue(actions[1].destructive)
        assertFalse(actions.any { it.emphasized })

        actions[0].onClick()
        assertEquals(1 to 0, cancelled to confirmed)
        actions[1].onClick()
        assertEquals(1 to 1, cancelled to confirmed)
    }
}
