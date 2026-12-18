package net.kikin.nubecita.shell.adaptive

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.contains
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.window.core.layout.WindowSizeClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.kikin.nubecita.core.common.navigation.SignInOverlayKey
import net.kikin.nubecita.designsystem.component.SignInOverlayFrame

/**
 * Draws the login screen over the screen beneath it (see
 * [net.kikin.nubecita.core.common.navigation.signInOverlay]). The entries
 * below stay composed ([overlaidEntries]), so the browsing the guest started
 * sign-in from keeps its ViewModels, loaded lists and scroll positions.
 *
 * Unlike [AdaptiveDialogScene] this draws in the activity's own window, not a
 * `Dialog`: full screen below 600dp, a centred card over a scrim from 600dp.
 * One window means a fold or a resize only changes the layout; the entry is
 * never moved between windows, which is what broke lookahead in the adaptive
 * dialog (nubecita-3aa1.5), and its insets and keyboard behave as on any
 * full-screen route. `NavDisplay` composes overlay scenes after its
 * `AnimatedContent`, so this is drawn above the scene beneath.
 *
 * Keyed on the entry's `contentKey` with value equality, as the [Scene]
 * contract requires: `NavDisplay` keeps overlay scenes in an `equals`-deduped
 * list, and a resize recomputes this scene.
 */
internal class SignInOverlayScene<T : Any>(
    private val entry: NavEntry<T>,
    override val previousEntries: List<NavEntry<T>>,
    override val overlaidEntries: List<NavEntry<T>>,
    private val onBack: () -> Unit,
) : OverlayScene<T> {
    override val key: Any = entry.contentKey
    override val entries: List<NavEntry<T>> = listOf(entry)

    private val overlaidKeys: List<Any> = overlaidEntries.map { it.contentKey }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SignInOverlayScene<*>) return false
        return key == other.key && overlaidKeys == other.overlaidKeys
    }

    override fun hashCode(): Int = 31 * key.hashCode() + overlaidKeys.hashCode()

    override val content: @Composable () -> Unit = {
        SignInOverlay(onBack = onBack) { entry.Content() }
    }
}

@Composable
private fun SignInOverlay(
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val isDialog =
        currentWindowAdaptiveInfoV2()
            .windowSizeClass
            .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val currentOnBack by rememberUpdatedState(onBack)

    // Whatever had focus beneath would otherwise keep it, and a key press would
    // act on the screen the guest cannot see.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focusManager.clearFocus(force = true) }

    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f) }

    var backProgress by remember { mutableFloatStateOf(0f) }
    // Registered after NavDisplay's own handler, so it gets the gesture first and
    // can preview it; completing the gesture pops the login entry as Back does.
    PredictiveBackHandler { progress ->
        try {
            progress.collect { event -> backProgress = event.progress }
            currentOnBack()
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                animate(initialValue = backProgress, targetValue = 0f) { value, _ -> backProgress = value }
            }
            throw cancelled
        }
    }

    SignInOverlayFrame(
        isDialog = isDialog,
        onDismiss = currentOnBack,
        appear = { appear.value },
        backProgress = { backProgress },
        content = content,
    )
}

/**
 * Draws an entry tagged [SignInOverlayKey] as a [SignInOverlayScene] when there
 * is something beneath it to keep; a login screen alone on the stack falls
 * through to the normal scene. Register before any non-overlay strategy.
 */
internal class SignInOverlaySceneStrategy<T : Any> : SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        if (entries.size < 2) return null
        val top = entries.last()
        if (SignInOverlayKey !in top.metadata) return null
        val beneath = entries.dropLast(1)
        return SignInOverlayScene(
            entry = top,
            previousEntries = beneath,
            overlaidEntries = beneath,
            onBack = onBack,
        )
    }
}
