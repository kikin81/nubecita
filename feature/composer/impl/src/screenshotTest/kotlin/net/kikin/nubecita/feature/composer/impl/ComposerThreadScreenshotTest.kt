package net.kikin.nubecita.feature.composer.impl

import android.content.res.Configuration
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import net.kikin.nubecita.designsystem.preview.PreviewNubecitaScreenPreviews
import net.kikin.nubecita.feature.composer.impl.internal.ComposerPostMenuItems
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import net.kikin.nubecita.feature.composer.impl.state.ComposerState

/**
 * The composer writing a thread: a row per post on an avatar rail, the second
 * post active (its text in `onSurface`, the ⋮ menu beside it), the others in
 * `onSurfaceVariant`. The languages and audience show once, under the first
 * post; the toolbar carries the add-post button and Post is announced as
 * "Post thread of 3".
 */
@PreviewTest
@Preview(name = "thread-light", showBackground = true)
@Preview(name = "thread-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerThreadScreenshot() {
    NubecitaCanvasPreviewTheme {
        ThreadContent(state = threadState(), textFieldStateOf = rememberThreadFields(ENGLISH_POSTS))
    }
}

/**
 * The ⋮ menu open on the active (middle) post: Move up and Move down are both
 * on. Layoutlib can't host the menu's popup, so its items are drawn in a menu
 * surface where the popup opens.
 */
@PreviewTest
@Preview(name = "thread-menu-open-light", showBackground = true)
@Preview(name = "thread-menu-open-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerThreadMenuOpenScreenshot() {
    NubecitaCanvasPreviewTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            ThreadContent(state = threadState(), textFieldStateOf = rememberThreadFields(ENGLISH_POSTS))
            Surface(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = MENU_TOP, end = 8.dp)
                        .width(IntrinsicSize.Max),
                shape = MenuDefaults.shape,
                color = MenuDefaults.containerColor,
                tonalElevation = MenuDefaults.TonalElevation,
                shadowElevation = MenuDefaults.ShadowElevation,
            ) {
                ComposerPostMenuItems(
                    canMoveUp = true,
                    canMoveDown = true,
                    onMove = {},
                    onDelete = {},
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }
}

/**
 * A post that isn't active and is over the limit: Post is off, and the top
 * bar's counter shows the active post, so the blocking post shows its own count
 * under its text in the error colour.
 */
@PreviewTest
@Preview(name = "thread-blocking-inactive-light", showBackground = true)
@Preview(name = "thread-blocking-inactive-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerThreadBlockingInactiveScreenshot() {
    val longText = "Release notes, the long version. ".repeat(10).trim()
    NubecitaCanvasPreviewTheme {
        ThreadContent(
            state =
                threadState().let { state ->
                    state.copy(
                        posts =
                            persistentListOf(
                                ComposerPostState(id = "p1", graphemeCount = longText.length, isOverLimit = true),
                                state.posts[1],
                                state.posts[2],
                            ),
                    )
                },
            textFieldStateOf =
                rememberThreadFields(listOf(longText, ENGLISH_POSTS[1], ENGLISH_POSTS[2])),
        )
    }
}

/**
 * The thread in the composer's adaptive container: full screen on a phone and
 * a foldable, the centred 640dp card over a scrim on a tablet. The thread
 * scrolls inside the card and the toolbar stays at the card's bottom edge.
 */
@PreviewTest
@PreviewNubecitaScreenPreviews
@Composable
private fun ComposerThreadAdaptivePreviews() {
    // The fixture stands in for the scene strategy, which picks by window width.
    val dialog = LocalConfiguration.current.screenWidthDp >= DIALOG_MIN_WINDOW_WIDTH_DP
    NubecitaCanvasPreviewTheme {
        Box(
            modifier = Modifier.fillMaxSize().then(if (dialog) Modifier.background(Color.Black.copy(alpha = SCRIM_ALPHA)) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier =
                    Modifier
                        .then(if (dialog) Modifier.widthIn(max = DIALOG_CARD_WIDTH) else Modifier)
                        .fillMaxWidth()
                        .fillMaxHeight(),
            ) {
                ThreadContent(state = threadState(), textFieldStateOf = rememberThreadFields(ENGLISH_POSTS))
            }
        }
    }
}

/** The thread in es-419: the languages line, the "Post i of n" rows and the toolbar. */
@PreviewTest
@Preview(name = "thread-es419", showBackground = true, locale = "b+es+419")
@Composable
private fun ComposerThreadLocalizedScreenshot() {
    NubecitaCanvasPreviewTheme {
        ThreadContent(
            state = threadState().copy(selectedLangs = persistentListOf("es")),
            textFieldStateOf = rememberThreadFields(SPANISH_POSTS),
            deviceLocaleTag = "es-419",
        )
    }
}

@Composable
private fun ThreadContent(
    state: ComposerState,
    textFieldStateOf: (postId: String) -> TextFieldState,
    deviceLocaleTag: String = "en-US",
) {
    ComposerScreenContent(
        state = state,
        textFieldStateOf = textFieldStateOf,
        snackbarHostState = remember { SnackbarHostState() },
        deviceLocaleTag = deviceLocaleTag,
        onSubmit = {},
        onCloseClick = {},
        onAddImageClick = {},
        onSuggestionClick = {},
        onRetryParentLoad = {},
        onLanguageChipClick = {},
        onAudienceChipClick = {},
    )
}

/** The three posts' fields, in post order (ids p1, p2, p3). */
@Composable
private fun rememberThreadFields(texts: List<String>): (postId: String) -> TextFieldState = rememberFixtureFields(*texts.mapIndexed { index, text -> "p${index + 1}" to text }.toTypedArray())

/** Three posts, the second active; the first carries three images. */
private fun threadState(): ComposerState =
    ComposerState(
        posts =
            persistentListOf(
                ComposerPostState(
                    id = "p1",
                    graphemeCount = ENGLISH_POSTS[0].length,
                    attachments =
                        persistentListOf(
                            ComposerAttachment(uri = Uri.parse("content://fixture/0"), mimeType = "image/jpeg"),
                            ComposerAttachment(uri = Uri.parse("content://fixture/1"), mimeType = "image/jpeg"),
                            ComposerAttachment(uri = Uri.parse("content://fixture/2"), mimeType = "image/jpeg"),
                        ),
                ),
                ComposerPostState(id = "p2", graphemeCount = ENGLISH_POSTS[1].length),
                ComposerPostState(id = "p3", graphemeCount = ENGLISH_POSTS[2].length),
            ),
        activePostId = "p2",
        author = THREAD_AUTHOR,
        selectedLangs = persistentListOf("en"),
    )

private val ENGLISH_POSTS =
    listOf(
        "Nubecita 1.398 is out: edit a post within five minutes of posting it.",
        "Editing: you get one edit, within the first five minutes, and the text and languages are all that change.",
        "Logged-out browsing: open the app and read Discover before you sign in.",
    )

private val SPANISH_POSTS =
    listOf(
        "Ya salió Nubecita 1.398: edita una publicación en los primeros cinco minutos.",
        "Edición: tienes una edición, en los primeros cinco minutos, y solo cambian el texto y los idiomas.",
        "Navegación sin sesión: abre la app y lee Descubrir antes de iniciar sesión.",
    )

/** No avatar URL, so the avatars render the initial: deterministic, no network image. */
private val THREAD_AUTHOR =
    AuthorUi(did = "did:plc:preview", handle = "preview.bsky.social", displayName = "Preview Author", avatarUrl = null)

/** Where the open menu sits: under the top bar, beside the active post's ⋮. */
private val MENU_TOP = 240.dp

/** The adaptive dialog card's width (`AdaptiveDialogSceneStrategy` in `:app`). */
private val DIALOG_CARD_WIDTH = 640.dp

/** From this window width the composer is a dialog card (Expanded). */
private const val DIALOG_MIN_WINDOW_WIDTH_DP = 840

/** The adaptive dialog's scrim (`AdaptiveDialogSceneStrategy` in `:app`). */
private const val SCRIM_ALPHA = 0.5f
