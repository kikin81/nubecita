package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.designsystem.component.NubecitaWavyProgressIndicator
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.feature.composer.impl.R

/**
 * The composer's authoring actions as an M3 Expressive floating toolbar
 * (standard colors), with Post as the toolbar's FAB. The caller anchors it
 * bottom-center and applies `imePadding()`, so it sits on top of the keyboard
 * when it is open and at the bottom of the composer otherwise. Always visible:
 * no scroll-away behaviour, so Post never leaves the screen.
 *
 * Each action is an icon-only [IconButton] named by its icon's content
 * description, which the button merges, so the label is announced once with
 * the button role (GIF is named by its visible text).
 *
 * @param canAddImage false while a GIF is attached (GIF and photos share the
 *   embed slot) or while submitting.
 * @param canAddGif false while photos are attached or while submitting.
 * @param showAudience false in reply mode: threadgate/postgate belong to the
 *   thread root.
 * @param canAddPost false at the thread's post limit or while submitting.
 * @param showAddPost false in edit mode: an edit is one post.
 * @param containerColor the bar's background. Lighter in Android XR Full Space, where it floats in the room.
 * @param counter shown before the actions, where the bar floats away from the composer's top bar.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ComposerFloatingToolbar(
    canPost: Boolean,
    isSubmitting: Boolean,
    canAddImage: Boolean,
    canAddGif: Boolean,
    showAudience: Boolean,
    onPostClick: () -> Unit,
    onAddImageClick: () -> Unit,
    onGifClick: () -> Unit,
    onLanguageClick: () -> Unit,
    onAudienceClick: () -> Unit,
    modifier: Modifier = Modifier,
    // Edit mode: the FAB saves the edit instead of posting.
    isEdit: Boolean = false,
    canAddPost: Boolean = false,
    showAddPost: Boolean = false,
    onAddPostClick: () -> Unit = {},
    // Accessible name of the FAB when it posts a thread ("Post thread of 3");
    // null names it plainly.
    postLabel: String? = null,
    containerColor: Color = Color.Unspecified,
    counter: (@Composable () -> Unit)? = null,
) {
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier.fitWithinNarrowWindow(),
        colors =
            FloatingToolbarDefaults.standardFloatingToolbarColors().let { colors ->
                if (containerColor.isSpecified) colors.copy(toolbarContainerColor = containerColor) else colors
            },
        floatingActionButton = {
            ComposerPostFab(
                enabled = canPost && !isSubmitting,
                isSubmitting = isSubmitting,
                onClick = onPostClick,
                isEdit = isEdit,
                label = postLabel,
            )
        },
    ) {
        if (counter != null) {
            Box(modifier = Modifier.padding(horizontal = 8.dp)) { counter() }
        }
        IconButton(onClick = onAddImageClick, enabled = canAddImage) {
            NubecitaIcon(
                name = NubecitaIconName.AddPhotoAlternate,
                contentDescription = stringResource(R.string.composer_add_image_action),
            )
        }
        IconButton(onClick = onGifClick, enabled = canAddGif) {
            Text(text = stringResource(R.string.composer_gif_chip), style = MaterialTheme.typography.labelLarge)
        }
        IconButton(onClick = onLanguageClick, enabled = !isSubmitting) {
            NubecitaIcon(
                name = NubecitaIconName.Language,
                contentDescription = stringResource(R.string.composer_language_action),
            )
        }
        if (showAudience) {
            IconButton(onClick = onAudienceClick, enabled = !isSubmitting) {
                NubecitaIcon(
                    name = NubecitaIconName.Settings,
                    contentDescription = stringResource(R.string.composer_audience_title),
                )
            }
        }
        if (showAddPost) {
            // Set apart from the per-post tools: it adds a post, it doesn't edit one.
            VerticalDivider(modifier = Modifier.padding(horizontal = 4.dp).height(ADD_POST_DIVIDER_HEIGHT))
            IconButton(onClick = onAddPostClick, enabled = canAddPost) {
                NubecitaIcon(
                    name = NubecitaIconName.PostAdd,
                    contentDescription = stringResource(R.string.composer_add_post_action),
                )
            }
        }
    }
}

/** The divider before the add-post button: the height of an icon, not of the bar. */
private val ADD_POST_DIVIDER_HEIGHT = 24.dp

/**
 * Keeps the toolbar and its Post FAB inside a narrow window (nubecita-3aa1.7).
 *
 * M3's `HorizontalFloatingToolbar` with a FAB reports its full natural width
 * (tools + gap + FAB) even when it is given less, so in a ~280–310dp window the
 * framework centred an over-wide layout: the image button was cut on the left
 * and Post on the right. The tools sit in M3's own horizontal scroll, which only
 * scrolls when the toolbar is measured narrower than its tools.
 *
 * So, only when the natural width (read with an intrinsic query, which is what
 * the M3 layout itself measures) does not fit inside [NARROW_WINDOW_MARGIN] on
 * each side, this measures the toolbar with room for the tools alone minus the
 * gap and FAB, which makes the tools scroll, and places the result so the tools'
 * start edge and Post's end edge land inside the window. Post never scrolls.
 * Whenever it fits — every phone width — the toolbar is measured and placed
 * exactly as before.
 *
 * Depends on two values M3 1.5.0 keeps internal (the toolbar-to-FAB gap and the
 * FAB's width) and on the over-wide report; the 280dp screenshot fixture pins
 * the result, so a Material update that changes either shows up there.
 */
private fun Modifier.fitWithinNarrowWindow(): Modifier =
    layout { measurable, constraints ->
        val available = constraints.maxWidth - 2 * NARROW_WINDOW_MARGIN.roundToPx()
        val natural =
            if (constraints.hasBoundedWidth) {
                measurable.maxIntrinsicWidth(if (constraints.hasBoundedHeight) constraints.maxHeight else Constraints.Infinity)
            } else {
                0
            }
        if (!constraints.hasBoundedWidth || natural <= available) {
            val placeable = measurable.measure(constraints)
            return@layout layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
        }
        val gapAndFab = (M3_TOOLBAR_TO_FAB_GAP + M3_TOOLBAR_FAB_WIDTH).roundToPx()
        val target = available.coerceAtLeast(gapAndFab)
        val toolbarWidth = (target - gapAndFab).coerceAtLeast(0)
        val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = toolbarWidth))
        // The M3 layout is `natural` wide but was handed `toolbarWidth`, so the
        // framework centres it: its own x = 0 sits at (toolbarWidth - natural) / 2.
        // Its tools now start at natural - target, and Post ends at natural.
        val centringOffset = (toolbarWidth - natural) / 2
        val x = -(centringOffset + natural - target)
        layout(target, placeable.height) { placeable.placeRelative(x, 0) }
    }

/**
 * How much of the bottom of the composer's body the floating toolbar covers:
 * the body's bottom padding, and the room kept below a field brought into view.
 */
internal val ComposerToolbarClearance = 104.dp

/** Space kept between a narrowed toolbar and each side of the window. */
private val NARROW_WINDOW_MARGIN = 16.dp

/** `FloatingToolbarDefaults.ToolbarToFabGap` (internal in Material3 1.5.0). */
private val M3_TOOLBAR_TO_FAB_GAP = 8.dp

/** The expanded toolbar's FAB width, `FabBaselineTokens.ContainerWidth` (internal in Material3 1.5.0). */
private val M3_TOOLBAR_FAB_WIDTH = 56.dp

/**
 * Post as the toolbar's FAB. The toolbar FAB has no `enabled` parameter, so a
 * draft that can't be posted renders at reduced emphasis, is announced as
 * disabled and swallows taps (no ripple). While submitting it swaps to the brand wavy
 * spinner, announced as "Submitting".
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ComposerPostFab(
    enabled: Boolean,
    isSubmitting: Boolean,
    onClick: () -> Unit,
    isEdit: Boolean,
    label: String?,
) {
    // M3's disabled colors, composited opaque over the canvas: an alpha layer
    // would clip the FAB's shadow to its bounds.
    val dimmed = !enabled && !isSubmitting
    val toolbarColors = FloatingToolbarDefaults.standardFloatingToolbarColors()
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    FloatingToolbarDefaults.StandardFloatingActionButton(
        onClick = { if (enabled) onClick() },
        containerColor =
            if (dimmed) onSurface.copy(alpha = DISABLED_CONTAINER_ALPHA).compositeOver(surface) else toolbarColors.fabContainerColor,
        contentColor = if (dimmed) onSurface.copy(alpha = DISABLED_CONTENT_ALPHA) else toolbarColors.fabContentColor,
        modifier =
            Modifier
                .semantics { if (!enabled) disabled() }
                .then(if (enabled) Modifier else Modifier.blockTouches()),
    ) {
        val submittingDescription = stringResource(R.string.composer_submitting)
        AnimatedContent(
            targetState = isSubmitting,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "composer-post-fab-content",
        ) { submitting ->
            if (submitting) {
                NubecitaWavyProgressIndicator(
                    modifier =
                        Modifier
                            .size(24.dp)
                            .semantics { contentDescription = submittingDescription },
                )
            } else {
                NubecitaIcon(
                    name = if (isEdit) NubecitaIconName.Check else NubecitaIconName.Send,
                    contentDescription =
                        label ?: stringResource(if (isEdit) R.string.composer_edit_save_action else R.string.composer_post_action),
                )
            }
        }
    }
}

private const val DISABLED_CONTAINER_ALPHA = 0.12f
private const val DISABLED_CONTENT_ALPHA = 0.38f

/**
 * Consumes every pointer change in the Initial pass, before the FAB's own
 * clickable sees it. The clickable ignores an already-consumed press, so a
 * disabled FAB neither ripples nor clicks.
 */
private fun Modifier.blockTouches(): Modifier =
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
    }
