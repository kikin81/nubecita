package net.kikin.nubecita.feature.composer.impl

import android.content.res.Configuration
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.EditBlockReason
import net.kikin.nubecita.core.posting.EditablePost
import net.kikin.nubecita.core.posting.LinkPreview
import net.kikin.nubecita.data.models.ActorUi
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import net.kikin.nubecita.feature.composer.impl.internal.ComposerDialogAction
import net.kikin.nubecita.feature.composer.impl.internal.ComposerDiscardDialogContent
import net.kikin.nubecita.feature.composer.impl.state.AltEditTarget
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import net.kikin.nubecita.feature.composer.impl.state.ComposerState
import net.kikin.nubecita.feature.composer.impl.state.ComposerSubmitStatus
import net.kikin.nubecita.feature.composer.impl.state.EditLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.ExternalLinkStatus
import net.kikin.nubecita.feature.composer.impl.state.ParentLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.ParentPostUi
import net.kikin.nubecita.feature.composer.impl.state.QuoteLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.QuotePostUi
import net.kikin.nubecita.feature.composer.impl.state.TypeaheadStatus
import kotlin.time.Instant

/**
 * Screenshot baselines for [ComposerScreenContent]'s V1 visual
 * states. Renders against fixture state — no Hilt, no ViewModel.
 *
 * V1 fixtures (per the spec's screenshot-test contract):
 *
 * - **Empty composer** (new-post mode, no text, no attachments, idle)
 * - **Near-limit composer** (new-post mode, `graphemeCount` pinned to
 *   295 — inside the error band (≥ 290) but still below the 300-char
 *   hard limit, so the counter renders in the error tone while the
 *   input border stays at the standard tone — the screen has not yet
 *   tipped into the over-limit state)
 * - **Submitting composer** (new-post mode, mid-submission — Post
 *   button morphs to inline circular progress, close button gates
 *   off while in flight, the text field is disabled). Catches
 *   regressions in spinner sizing/color, Post-button morph, and the
 *   close-disabled tonal swap that ships as part of this task.
 * - **With-images composer** (3 attachments, short text, idle).
 *   Fake content URIs that don't resolve, so each chip renders the
 *   `NubecitaAsyncImage` placeholder ColorPainter — same deterministic
 *   render as the design-system's own AsyncImage placeholder fixture.
 *   Locks chip sizing, spacing, the leading "Add image" affordance's
 *   visibility while still under the cap, and the per-chip remove-
 *   button overlay tonality.
 *
 * Each fixture renders in Light + Dark = 8 baselines total.
 *
 * Reply-mode fixtures and Expanded-Dialog fixtures land in
 * `nubecita-wtq.6` and `nubecita-wtq.7` respectively as those code
 * paths come online.
 *
 * **Text fixtures construct `TextFieldState` locally** rather than
 * pulling text off `ComposerState`. The composer's text ownership
 * lives in `ComposerViewModel.textFieldState` (see that class's
 * Kdoc); fixtures replicate the wiring by `remember { TextFieldState(initialText = …) }`.
 */

@PreviewTest
@Preview(name = "empty-light", showBackground = true)
@Preview(name = "empty-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenEmptyScreenshot() {
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state = ComposerState(author = PREVIEW_AUTHOR),
            textFieldState = remember { TextFieldState() },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "near-limit-light", showBackground = true)
@Preview(name = "near-limit-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenNearLimitScreenshot() {
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    posts =
                        persistentListOf(
                            ComposerPostState(
                                id = "p1",
                                graphemeCount = 295,
                                isOverLimit = false,
                            ),
                        ),
                    author = PREVIEW_AUTHOR,
                    submitStatus = ComposerSubmitStatus.Idle,
                ),
            textFieldState = remember { TextFieldState(initialText = "x".repeat(295)) },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

/** Edit mode: titled, no drafts / media / audience, a note that the embed stays, and a Save FAB. */
@PreviewTest
@Preview(name = "edit-light", showBackground = true)
@Preview(name = "edit-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenEditScreenshot() {
    ComposerEditFixture(editLoad = EditLoadStatus.Ready(PREVIEW_EDITABLE.copy(hasEmbed = true)), text = PREVIEW_EDITABLE.text)
}

/** Edit mode while the post loads: a blank, disabled field (no new-post prompt) above the spinner. */
@PreviewTest
@Preview(name = "edit-loading-light", showBackground = true)
@Preview(name = "edit-loading-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenEditLoadingScreenshot() {
    ComposerEditFixture(editLoad = EditLoadStatus.Loading, text = "")
}

/** Edit mode for a post that can no longer be edited: the text field is off and the reason shows. */
@PreviewTest
@Preview(name = "edit-unavailable-light", showBackground = true)
@Preview(name = "edit-unavailable-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenEditUnavailableScreenshot() {
    ComposerEditFixture(editLoad = EditLoadStatus.Unavailable(EditBlockReason.WindowClosed), text = "")
}

@Composable
private fun ComposerEditFixture(
    editLoad: EditLoadStatus,
    text: String,
) {
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    posts =
                        persistentListOf(
                            ComposerPostState(
                                id = "p1",
                                graphemeCount = text.length,
                            ),
                        ),
                    author = PREVIEW_AUTHOR,
                    selectedLangs = persistentListOf("en"),
                    editPostUri = PREVIEW_EDITABLE.uri,
                    editLoad = editLoad,
                ),
            textFieldState = remember { TextFieldState(initialText = text) },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

private val PREVIEW_EDITABLE =
    EditablePost(
        uri = "at://did:plc:preview/app.bsky.feed.post/3edit",
        cid = "bafypreview",
        text = "Fixing the typo in my last post, which is now spelled right.",
        langs = listOf("en"),
        indexedAt = Instant.parse("2026-12-17T12:00:00Z"),
        hasEmbed = false,
    )

@PreviewTest
@Preview(name = "submitting-light", showBackground = true)
@Preview(name = "submitting-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenSubmittingScreenshot() {
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    posts =
                        persistentListOf(
                            ComposerPostState(
                                id = "p1",
                                graphemeCount = 15,
                                isOverLimit = false,
                            ),
                        ),
                    author = PREVIEW_AUTHOR,
                    submitStatus = ComposerSubmitStatus.Submitting,
                ),
            textFieldState = remember { TextFieldState(initialText = "Hello, Bluesky.") },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

// Saving a draft: the progress line under the top bar, with close, drafts,
// Post and the attach actions all disabled.
@PreviewTest
@Preview(name = "saving-draft-light", showBackground = true)
@Preview(name = "saving-draft-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenSavingDraftScreenshot() {
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    posts =
                        persistentListOf(
                            ComposerPostState(
                                id = "p1",
                                graphemeCount = 15,
                                isOverLimit = false,
                            ),
                        ),
                    author = PREVIEW_AUTHOR,
                    submitStatus = ComposerSubmitStatus.SavingDraft,
                ),
            textFieldState = remember { TextFieldState(initialText = "Hello, Bluesky.") },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "typeahead-suggestions-light", showBackground = true)
@Preview(name = "typeahead-suggestions-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenTypeaheadSuggestionsScreenshot() {
    // Renders the composer mid-mention-authoring with a Suggestions
    // dropdown visible. Avatar URLs are null so each row falls back
    // to NubecitaAsyncImage's placeholder ColorPainter — same
    // deterministic render the design-system fixture uses.
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    posts =
                        persistentListOf(
                            ComposerPostState(
                                id = "p1",
                                graphemeCount = 6,
                            ),
                        ),
                    author = PREVIEW_AUTHOR,
                    typeahead =
                        TypeaheadStatus.Suggestions(
                            query = "al",
                            results =
                                persistentListOf(
                                    ActorUi(
                                        did = "did:plc:alice",
                                        handle = "alice.bsky.social",
                                        displayName = "Alice",
                                        avatarUrl = null,
                                    ),
                                    ActorUi(
                                        did = "did:plc:alex",
                                        handle = "alex.bsky.social",
                                        displayName = "Alex",
                                        avatarUrl = null,
                                    ),
                                    ActorUi(
                                        did = "did:plc:alvin",
                                        handle = "alvin.bsky.social",
                                        displayName = "Alvin",
                                        avatarUrl = null,
                                    ),
                                ),
                        ),
                ),
            textFieldState = remember { TextFieldState(initialText = "hi @al") },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

/**
 * The reply and quote headers rendered in a NON-DEFAULT locale.
 *
 * Regression for a FATAL shipped in 1.330.2: both translations of
 * `composer_reply_header` / `composer_quote_header` had dropped the conversion
 * from their positional specifier (`%1` instead of `%1$s`), so
 * `stringResource(id, displayName)` threw `UnknownFormatConversionException` for
 * every es-419 and pt-BR user opening the composer in reply or quote mode.
 *
 * Nothing in the default-locale suite could catch it — English was correct, and
 * every other screenshot renders in `en`. This one renders the same path in
 * es-419, so a malformed translation crashes the screenshot run rather than a
 * user's phone.
 *
 * `locale = "b+es+419"` is the Android resource-qualifier form, matching the
 * `values-b+es+419/` folder, not the BCP-47 `es-419`. It is what actually
 * resolves here: with the malformed string in place this fixture FAILS, and it
 * passes once repaired — which it could not do if the preview had silently
 * fallen back to the default locale. (Lint's StringFormatCount, now promoted to an error in the
 * convention plugins, is the broader net; this pins the actual render path.)
 */
@PreviewTest
@Preview(name = "quote-mode-es419", showBackground = true, locale = "b+es+419")
@Composable
private fun ComposerScreenQuoteModeLocalizedScreenshot() {
    // The quote header carried the identical defect as the reply header and was
    // fixed in the same commit, so it needs the same guard — otherwise a future
    // regression in composer_quote_header alone walks straight past this suite.
    val quoteRef = StrongRef(uri = AtUri("at://did:plc:bob/app.bsky.feed.post/xyz"), cid = Cid("bafxyz"))
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    posts =
                        persistentListOf(
                            ComposerPostState(
                                id = "p1",
                                quotePostLoad =
                                    QuoteLoadStatus.Loaded(
                                        QuotePostUi(
                                            ref = quoteRef,
                                            authorHandle = "bob.bsky.social",
                                            authorDisplayName = "Bob",
                                            text = "La publicación original que estoy citando.",
                                            avatarUrl = null,
                                            thumbnailUrl = null,
                                        ),
                                    ),
                            ),
                        ),
                    author = PREVIEW_AUTHOR,
                ),
            textFieldState = remember { TextFieldState() },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "es-419",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "reply-mode-es419", showBackground = true, locale = "b+es+419")
@Composable
private fun ComposerScreenReplyModeLocalizedScreenshot() {
    val parentRef = StrongRef(uri = AtUri("at://did:plc:alice/app.bsky.feed.post/abc"), cid = Cid("bafabc"))
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    author = PREVIEW_AUTHOR,
                    replyToUri = parentRef.uri.raw,
                    replyParentLoad =
                        ParentLoadStatus.Loaded(
                            ParentPostUi(
                                parentRef = parentRef,
                                rootRef = parentRef,
                                authorHandle = "alice.bsky.social",
                                authorDisplayName = "Alice",
                                text = "Una publicación de prueba para el encabezado de respuesta.",
                                avatarUrl = null,
                                thumbnailUrl = null,
                            ),
                        ),
                ),
            textFieldState = remember { TextFieldState() },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "es-419",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "reply-mode-loaded-light", showBackground = true)
@Preview(name = "reply-mode-loaded-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenReplyModeLoadedScreenshot() {
    // Reply-mode: parent post fetched + Loaded, the parent-card
    // renders above the text field. Single-author thread (target IS
    // the root) so parentRef and rootRef would be the same — fixture
    // doesn't surface that distinction visually but matches what
    // production renders for a top-level reply target.
    val parentRef = StrongRef(uri = AtUri("at://did:plc:alice/app.bsky.feed.post/abc"), cid = Cid("bafabc"))
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    author = PREVIEW_AUTHOR,
                    replyToUri = parentRef.uri.raw,
                    replyParentLoad =
                        ParentLoadStatus.Loaded(
                            ParentPostUi(
                                parentRef = parentRef,
                                rootRef = parentRef,
                                authorHandle = "alice.bsky.social",
                                authorDisplayName = "Alice",
                                text = "Just shipped a new feature today — would love feedback from anyone using the composer.",
                                avatarUrl = "content://fixture/avatar",
                                thumbnailUrl = "content://fixture/thumb",
                            ),
                        ),
                ),
            textFieldState = remember { TextFieldState() },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

// The reply parent's pronouns share the handle line: "@handle · pronouns".
@PreviewTest
@Preview(name = "reply-mode-parent-pronouns-light", showBackground = true)
@Composable
private fun ComposerScreenReplyModeParentPronounsScreenshot() {
    val parentRef = StrongRef(uri = AtUri("at://did:plc:cameron/app.bsky.feed.post/abc"), cid = Cid("bafabc"))
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    author = PREVIEW_AUTHOR,
                    replyToUri = parentRef.uri.raw,
                    replyParentLoad =
                        ParentLoadStatus.Loaded(
                            ParentPostUi(
                                parentRef = parentRef,
                                rootRef = parentRef,
                                authorHandle = "cameron.bsky.social",
                                authorDisplayName = "Cameron Banga",
                                text = "Please repost this post for science!",
                                pronouns = "He / Him",
                            ),
                        ),
                ),
            textFieldState = remember { TextFieldState() },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "with-images-light", showBackground = true)
@Preview(name = "with-images-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenWithImagesScreenshot() {
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    posts =
                        persistentListOf(
                            ComposerPostState(
                                id = "p1",
                                graphemeCount = 29,
                                attachments =
                                    persistentListOf(
                                        ComposerAttachment(uri = Uri.parse("content://fixture/0"), mimeType = "image/jpeg"),
                                        ComposerAttachment(uri = Uri.parse("content://fixture/1"), mimeType = "image/jpeg"),
                                        ComposerAttachment(uri = Uri.parse("content://fixture/2"), mimeType = "image/jpeg"),
                                    ),
                            ),
                        ),
                    author = PREVIEW_AUTHOR,
                ),
            textFieldState = remember { TextFieldState(initialText = "Three placeholder attachments") },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

// A full 10-image gallery's worth of attachments — the row is at the cap, so
// the "Add image" affordance is hidden and the chips scroll horizontally
// (each is long-press-draggable to reorder, which a static screenshot can't show).
@PreviewTest
@Preview(name = "gallery-cap-light", showBackground = true)
@Preview(name = "gallery-cap-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenGalleryCapScreenshot() {
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    posts =
                        persistentListOf(
                            ComposerPostState(
                                id = "p1",
                                graphemeCount = 22,
                                attachments =
                                    (0 until 10)
                                        .map { ComposerAttachment(uri = Uri.parse("content://fixture/$it"), mimeType = "image/jpeg") }
                                        .toImmutableList(),
                            ),
                        ),
                    author = PREVIEW_AUTHOR,
                ),
            textFieldState = remember { TextFieldState(initialText = "Ten image gallery") },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

// The per-photo alt editor layer (altEditTarget set): focused photo + its alt
// field, with the bottom filmstrip showing ✓ on the two described photos and
// the rest still needing alt.
@PreviewTest
@Preview(name = "alt-editor-light", showBackground = true)
@Preview(name = "alt-editor-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenAltEditorScreenshot() {
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    posts =
                        persistentListOf(
                            ComposerPostState(
                                id = "p1",
                                attachments =
                                    (0 until 6)
                                        .map {
                                            ComposerAttachment(
                                                uri = Uri.parse("content://fixture/$it"),
                                                mimeType = "image/jpeg",
                                                alt = if (it < 2) "Described photo $it" else "",
                                            )
                                        }.toImmutableList(),
                            ),
                        ),
                    author = PREVIEW_AUTHOR,
                    altEditTarget = AltEditTarget(postId = "p1", index = 0),
                ),
            textFieldState = remember { TextFieldState() },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "quote-mode-loaded-light", showBackground = true)
@Preview(name = "quote-mode-loaded-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenQuoteModeLoadedScreenshot() {
    // Quote-mode: the quoted post fetched + Loaded, the dismissible quote card
    // renders BELOW the text field (the reader's stacked layout). nubecita-8g28.7
    // upgrades this minimal card to a fuller post presentation.
    val quoteRef = StrongRef(uri = AtUri("at://did:plc:bob/app.bsky.feed.post/xyz"), cid = Cid("bafxyz"))
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    posts =
                        persistentListOf(
                            ComposerPostState(
                                id = "p1",
                                quotePostUri = quoteRef.uri.raw,
                                quotePostLoad =
                                    QuoteLoadStatus.Loaded(
                                        QuotePostUi(
                                            ref = quoteRef,
                                            authorHandle = "bob.bsky.social",
                                            authorDisplayName = "Bob",
                                            text = "The original take everyone is dunking on — adding my own commentary above.",
                                            avatarUrl = "content://fixture/avatar",
                                            thumbnailUrl = "content://fixture/thumb",
                                        ),
                                    ),
                            ),
                        ),
                    author = PREVIEW_AUTHOR,
                ),
            textFieldState = remember { TextFieldState(initialText = "Wild that this is still up.") },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "link-card-loaded-light", showBackground = true)
@Preview(name = "link-card-loaded-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenLinkCardLoadedScreenshot() {
    // A resolved external link-preview card below the text field, with its dismiss
    // ✕. (No thumbnail URL loads in the screenshot host — the card renders text-only.)
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state =
                ComposerState(
                    posts =
                        persistentListOf(
                            ComposerPostState(
                                id = "p1",
                                externalLink =
                                    ExternalLinkStatus.Loaded(
                                        LinkPreview(
                                            uri = "https://example.com/the-article",
                                            title = "An interesting article title that may wrap to two lines",
                                            description = "A short description of the linked page, also up to two lines long.",
                                            imageUrl = null,
                                        ),
                                    ),
                            ),
                        ),
                    author = PREVIEW_AUTHOR,
                ),
            textFieldState = remember { TextFieldState(initialText = "Worth a read: https://example.com/the-article") },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "link-card-loading-light", showBackground = true)
@Preview(name = "link-card-loading-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ComposerScreenLinkCardLoadingScreenshot() {
    NubecitaCanvasPreviewTheme {
        ComposerScreenContent(
            state = ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", externalLink = ExternalLinkStatus.Loading("https://example.com/the-article"))), author = PREVIEW_AUTHOR),
            textFieldState = remember { TextFieldState(initialText = "Worth a read: https://example.com/the-article") },
            snackbarHostState = remember { SnackbarHostState() },
            onSubmit = {},
            onCloseClick = {},
            onAddImageClick = {},
            onRemoveAttachment = {},
            onSuggestionClick = {},
            deviceLocaleTag = "en-US",
            onRetryParentLoad = {},
            onRetryQuoteLoad = {},
            onRemoveQuote = {},
            onLanguageChipClick = {},
            onAudienceChipClick = {},
        )
    }
}

// A 704dp window (a foldable's inner screen): from 840dp down the composer is a
// full-screen route, so closing it with text typed shows the regular alert
// dialog over the whole route, not the in-card popup. In the app the route sits
// beside the navigation rail (~624dp); the fixture gives the composer the whole
// 704dp so the alert's centering and scrim read against a full-width route.
// Layoutlib can't host BasicAlertDialog, so the card is drawn over a scrim
// with the M3 dialog dim (black at 32%).
@PreviewTest
@Preview(name = "full-screen-704dp-save-draft-dialog-light", showBackground = true, widthDp = 704, heightDp = 900)
@Preview(
    name = "full-screen-704dp-save-draft-dialog-dark",
    showBackground = true,
    widthDp = 704,
    heightDp = 900,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ComposerScreenFullScreenMediumSaveDraftDialogScreenshot() {
    NubecitaCanvasPreviewTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            ComposerScreenContent(
                state = ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", graphemeCount = 29)), author = PREVIEW_AUTHOR),
                textFieldState = remember { TextFieldState(initialText = "Half a thought I want to keep") },
                snackbarHostState = remember { SnackbarHostState() },
                onSubmit = {},
                onCloseClick = {},
                onAddImageClick = {},
                onRemoveAttachment = {},
                onSuggestionClick = {},
                deviceLocaleTag = "en-US",
                onRetryParentLoad = {},
                onRetryQuoteLoad = {},
                onRemoveQuote = {},
                onLanguageChipClick = {},
                onAudienceChipClick = {},
            )
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)),
                contentAlignment = Alignment.Center,
            ) {
                ComposerDiscardDialogContent(
                    actions =
                        persistentListOf(
                            ComposerDialogAction(label = R.string.composer_discard_cancel, onClick = {}),
                            ComposerDialogAction(label = R.string.composer_discard_confirm, destructive = true, onClick = {}),
                            ComposerDialogAction(label = R.string.composer_save_draft_action, emphasized = true, onClick = {}),
                        ),
                    title = R.string.composer_save_draft_title,
                )
            }
        }
    }
}

/**
 * The posting identity every fixture shows beside the text field. No avatar
 * URL, so the avatar renders its initial: deterministic, no network image.
 */
private val PREVIEW_AUTHOR =
    AuthorUi(did = "did:plc:preview", handle = "preview.bsky.social", displayName = "Preview Author", avatarUrl = null)
