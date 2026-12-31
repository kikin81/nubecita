package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import net.kikin.nubecita.core.common.navigation.LocalAppWindowOpener
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.designsystem.icon.NubecitaIcon

/** Test tag on a post's right-click context menu; absent from composition while it is closed. */
const val POST_CONTEXT_MENU_TAG: String = "postContextMenu"

/**
 * A post's right-click context menu: the rows of [postOverflowGroups], the same actions as
 * the "…" sheet, in a Material dropdown that opens where the pointer pressed, and that
 * flips to stay inside the window near its edges. Composes nothing while
 * [PostOverflowMenu.contextMenuAt] is null, so a closed menu costs the scroll path one
 * state read.
 *
 * Call it as the last child of the post's outermost column. It lays out a zero-size box
 * there, at the end of the column, and moves the menu's anchor from that box to the
 * pointer. The distance is taken once, when the menu opens, so the menu moves with the
 * post if the list scrolls under it.
 *
 * Picking a row closes the menu, then calls [onAction] exactly once.
 */
@Composable
internal fun PostContextMenu(
    post: PostUi,
    menu: PostOverflowMenu,
    onAction: (PostOverflowAction) -> Unit,
) {
    val pointer = menu.contextMenuAt ?: return
    var toPointer by remember(pointer) { mutableStateOf<IntOffset?>(null) }
    val canOpenInNewWindow = LocalAppWindowOpener.current != null
    val groups = remember(post, canOpenInNewWindow) { postOverflowGroups(post, canOpenInNewWindow = canOpenInNewWindow) }
    Box(
        Modifier.onPlaced { coordinates ->
            if (toPointer == null) toPointer = (pointer - coordinates.positionInWindow()).round()
        },
    ) {
        val offset = toPointer ?: return@Box
        // absoluteOffset: the distance is in window pixels, which do not mirror in a right-to-left layout.
        Box(Modifier.absoluteOffset { offset }) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = { menu.contextMenuAt = null },
                modifier = Modifier.testTag(POST_CONTEXT_MENU_TAG),
            ) {
                groups.forEachIndexed { index, group ->
                    if (index > 0) HorizontalDivider()
                    group.actions.forEach { action ->
                        DropdownMenuItem(
                            text = { Text(postOverflowLabel(action, post.author.handle)) },
                            onClick = {
                                // Close first: a fast second click on the row still
                                // inside the closing popup must not run it again.
                                if (menu.contextMenuAt != null) {
                                    menu.contextMenuAt = null
                                    onAction(action)
                                }
                            },
                            trailingIcon = { NubecitaIcon(name = action.iconName(), contentDescription = null) },
                        )
                    }
                }
            }
        }
    }
}
