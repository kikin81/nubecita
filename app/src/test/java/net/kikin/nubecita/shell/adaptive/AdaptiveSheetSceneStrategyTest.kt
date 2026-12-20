package net.kikin.nubecita.shell.adaptive

import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategyScope
import androidx.window.core.layout.WindowSizeClass
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import net.kikin.nubecita.core.common.navigation.adaptiveDialog
import net.kikin.nubecita.core.common.navigation.adaptiveSheet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Decision tests for [AdaptiveSheetSceneStrategy]: which back stacks it claims,
 * what the scene it returns covers, and when that scene is a dialog.
 *
 * How the scene looks and how it is dismissed is covered on a device by
 * `AdaptiveSheetSceneDismissTest` and `AdaptiveSheetSceneResizeTest`.
 */
class AdaptiveSheetSceneStrategyTest {
    @Serializable private data object RouteA : NavKey

    @Serializable private data object RouteB : NavKey

    @Serializable private data object RouteC : NavKey

    private val compact = WindowSizeClass(widthDp = 400f, heightDp = 800f)
    private val medium = WindowSizeClass(widthDp = 704f, heightDp = 900f)
    private val expanded = WindowSizeClass(widthDp = 840f, heightDp = 1200f)

    private enum class Tag { None, Sheet, Dialog }

    private fun entryOf(
        route: NavKey,
        tag: Tag,
    ): NavEntry<NavKey> =
        NavEntry(
            key = route,
            metadata =
                when (tag) {
                    Tag.None -> emptyMap()
                    Tag.Sheet -> adaptiveSheet()
                    Tag.Dialog -> adaptiveDialog()
                },
            content = { },
        )

    private fun sheetSceneFor(
        windowSizeClass: () -> WindowSizeClass,
        stack: List<Pair<NavKey, Tag>>,
    ): Scene<NavKey>? =
        with(SceneStrategyScope<NavKey>()) {
            AdaptiveSheetSceneStrategy<NavKey>(windowSizeClass).run {
                calculateScene(stack.map { entryOf(it.first, it.second) })
            }
        }

    private fun sheetSceneFor(
        windowSizeClass: WindowSizeClass,
        stack: List<Pair<NavKey, Tag>>,
    ): Scene<NavKey>? = sheetSceneFor({ windowSizeClass }, stack)

    private fun sheetScene(
        windowSizeClass: WindowSizeClass,
        stack: List<Pair<NavKey, Tag>>,
    ): AdaptiveSheetScene<NavKey> = checkNotNull(sheetSceneFor(windowSizeClass, stack)) as AdaptiveSheetScene<NavKey>

    private fun dialogSceneFor(
        windowSizeClass: WindowSizeClass,
        stack: List<Pair<NavKey, Tag>>,
    ): Scene<NavKey>? =
        with(SceneStrategyScope<NavKey>()) {
            AdaptiveDialogSceneStrategy<NavKey>(windowSizeClass).run {
                calculateScene(stack.map { entryOf(it.first, it.second) })
            }
        }

    private val sheetOverA = listOf(RouteA to Tag.None, RouteB to Tag.Sheet)

    // --- which stacks it claims ---------------------------------------------

    @Test
    fun `an untagged top entry is declined`() {
        assertNull(sheetSceneFor(compact, listOf(RouteA to Tag.None, RouteB to Tag.None)))
    }

    @Test
    fun `an adaptiveDialog entry is not a sheet`() {
        assertNull(sheetSceneFor(expanded, listOf(RouteA to Tag.None, RouteB to Tag.Dialog)))
    }

    @Test
    fun `a tagged entry that is not on top is declined`() {
        assertNull(sheetSceneFor(compact, listOf(RouteA to Tag.None, RouteB to Tag.Sheet, RouteC to Tag.None)))
    }

    @Test
    fun `a tagged entry with nothing under it is declined`() {
        // An overlay scene must cover something. Alone on the stack the entry
        // falls through to the full-screen scene, which at least shows it.
        assertNull(sheetSceneFor(compact, listOf(RouteA to Tag.Sheet)))
        assertNull(sheetSceneFor(expanded, listOf(RouteA to Tag.Sheet)))
    }

    @Test
    fun `an empty stack is declined`() {
        assertNull(sheetSceneFor(compact, emptyList()))
    }

    // --- sheet or dialog ----------------------------------------------------

    @Test
    fun `a tagged top entry is a sheet at compact and medium width`() {
        for (width in listOf(compact, medium)) {
            assertFalse(sheetScene(width, sheetOverA).asDialog())
        }
    }

    @Test
    fun `a tagged top entry is a dialog at expanded width`() {
        assertTrue(sheetScene(expanded, sheetOverA).asDialog())
    }

    @Test
    fun `it turns into a dialog at the width adaptiveDialog stops being full screen`() {
        val dialogStack = listOf(RouteA to Tag.None, RouteB to Tag.Dialog)
        for (widthDp in listOf(600f, 839f, 840f, 841f, 1200f)) {
            val width = WindowSizeClass(widthDp = widthDp, heightDp = 900f)
            val asDialog = sheetScene(width, sheetOverA).asDialog()
            val dialogStrategyClaims = dialogSceneFor(width, dialogStack) != null
            assertEquals(dialogStrategyClaims, asDialog, "at ${widthDp}dp")
        }
    }

    @Test
    fun `an open scene follows the window when it is resized`() {
        // NavDisplay keeps showing the scene object it first got for a key, so
        // the scene must read the width when it draws, not when it was made.
        var width = compact
        val scene = checkNotNull(sheetSceneFor({ width }, sheetOverA)) as AdaptiveSheetScene<NavKey>
        assertFalse(scene.asDialog())
        width = expanded
        assertTrue(scene.asDialog())
        width = medium
        assertFalse(scene.asDialog())
    }

    // --- what the scene covers ----------------------------------------------

    @Test
    fun `the scene shows only the top entry`() {
        assertEquals(listOf(entryOf(RouteB, Tag.Sheet).contentKey), sheetScene(compact, sheetOverA).entries.map { it.contentKey })
    }

    @Test
    fun `everything under the top entry stays composed and is where back goes`() {
        val scene = sheetScene(compact, listOf(RouteA to Tag.None, RouteB to Tag.None, RouteC to Tag.Sheet))
        val under = listOf(entryOf(RouteA, Tag.None).contentKey, entryOf(RouteB, Tag.None).contentKey)
        assertEquals(under, scene.overlaidEntries.map { it.contentKey })
        assertEquals(under, scene.previousEntries.map { it.contentKey })
    }

    @Test
    fun `a sheet opened from a sheet covers the first one`() {
        // No coalescing: the lower sheet is found again when NavDisplay runs the
        // strategies over the covered entries.
        val stack = listOf(RouteA to Tag.None, RouteB to Tag.Sheet, RouteC to Tag.Sheet)
        val top = sheetScene(compact, stack)
        assertEquals(listOf(entryOf(RouteC, Tag.Sheet).contentKey), top.entries.map { it.contentKey })
        val lower = sheetScene(compact, stack.dropLast(1))
        assertEquals(top.overlaidEntries.map { it.contentKey }, lower.overlaidEntries.map { it.contentKey } + lower.entries.map { it.contentKey })
    }

    // --- identity -----------------------------------------------------------

    @Test
    fun `the scene is keyed on its entry at every width`() {
        val key = entryOf(RouteB, Tag.Sheet).contentKey
        assertEquals(key, sheetScene(compact, sheetOverA).key)
        assertEquals(key, sheetScene(expanded, sheetOverA).key)
    }

    @Test
    fun `two scenes for the same stack are equal, at any width`() {
        val first = sheetScene(compact, sheetOverA)
        val again = sheetScene(compact, sheetOverA)
        val wide = sheetScene(expanded, sheetOverA)
        assertEquals(first, again)
        assertEquals(first.hashCode(), again.hashCode())
        // Equal across a resize too: NavDisplay compares the scene it is showing
        // with the newest one to decide whether the overlay is still on top.
        assertEquals(first, wide)
        assertEquals(first.hashCode(), wide.hashCode())
    }

    @Test
    fun `scenes over different stacks are different`() {
        val overA = sheetScene(compact, listOf(RouteA to Tag.None, RouteC to Tag.Sheet))
        val overAB = sheetScene(compact, listOf(RouteA to Tag.None, RouteB to Tag.None, RouteC to Tag.Sheet))
        assertNotEquals(overA, overAB)
        assertNotEquals(sheetScene(compact, sheetOverA), overA)
    }

    // --- closing ------------------------------------------------------------

    private fun sceneCounting(onBack: () -> Unit): AdaptiveSheetScene<NavKey> =
        AdaptiveSheetScene(
            key = RouteB,
            entry = entryOf(RouteB, Tag.Sheet),
            previousEntries = listOf(entryOf(RouteA, Tag.None)),
            overlaidEntries = listOf(entryOf(RouteA, Tag.None)),
            asDialog = { false },
            onBack = onBack,
        )

    @Test
    fun `dismissing twice goes back once`() {
        var backCalls = 0
        val scene = sceneCounting { backCalls++ }
        scene.dismiss()
        scene.dismiss()
        scene.dismiss()
        assertEquals(1, backCalls)
    }

    @Test
    fun `a dismissal after the route was removed by someone else goes nowhere`() =
        runTest {
            var backCalls = 0
            val scene = sceneCounting { backCalls++ }
            // NavDisplay calls onRemove once the entry has left the back stack.
            scene.onRemove()
            scene.dismiss()
            assertEquals(0, backCalls)
        }

    @Test
    fun `being removed after a dismissal does not go back again`() =
        runTest {
            var backCalls = 0
            val scene = sceneCounting { backCalls++ }
            scene.dismiss()
            scene.onRemove()
            scene.dismiss()
            assertEquals(1, backCalls)
        }
}
