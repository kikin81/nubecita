package net.kikin.nubecita.core.postinteractions.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import net.kikin.nubecita.core.analytics.ReviewTrigger
import net.kikin.nubecita.core.common.navigation.LocalAppWindowOpener
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.LocalSignInLauncher
import net.kikin.nubecita.core.common.navigation.openBesideApp
import net.kikin.nubecita.core.postinteractions.InteractionEffect
import net.kikin.nubecita.core.postinteractions.InteractionError
import net.kikin.nubecita.core.postinteractions.InteractionNotice
import net.kikin.nubecita.core.postinteractions.PostInteractionHandler
import net.kikin.nubecita.core.postinteractions.PostTapMarkers
import net.kikin.nubecita.core.postinteractions.sharing.launchPostShare
import net.kikin.nubecita.core.review.requestReviewIfEligible
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.designsystem.component.NubecitaAlertDialog
import net.kikin.nubecita.designsystem.component.PostCallbacks
import net.kikin.nubecita.designsystem.component.PostOverflowAction
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.livenow.api.LiveNow
import net.kikin.nubecita.feature.moderation.api.Block
import net.kikin.nubecita.feature.moderation.api.Report
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import net.kikin.nubecita.designsystem.R as DesignSystemR

/**
 * Pre-resolved snackbar / clipboard strings for [rememberPostInteractions].
 *
 * Callers resolve every field via `stringResource(...)` at composition time
 * and pass the resulting [InteractionStrings] in. This keeps
 * `:core:post-interactions-ui` resource-free (no `R.string.*` of its own)
 * and lets each surface keep its OWN existing string values — PR1's feed
 * migration passes its current `R.string.feed_snackbar_*` values so
 * snackbar text stays byte-identical, while later surfaces pass theirs.
 *
 * @property errorNetwork Copy shown when a like/repost toggle fails due to a
 *   network/transport error.
 * @property errorUnauthenticated Copy shown when the user's session has expired.
 * @property errorUnknown Copy shown for all other toggle failures.
 * @property linkCopied Copy shown after a permalink is copied to the clipboard.
 * @property clipLabel Label used as the `ClipData` description (visible in
 *   clipboard history on Android 13+).
 * @property reportComingSoon "Coming soon" copy for [PostOverflowAction.ReportPost].
 * @property muteComingSoon "Coming soon" copy for [PostOverflowAction.MuteAuthor].
 * @property unmuteComingSoon "Coming soon" copy for [PostOverflowAction.UnmuteAuthor].
 * @property blockComingSoon "Coming soon" copy for [PostOverflowAction.BlockAuthor].
 * @property unblockComingSoon "Coming soon" copy for [PostOverflowAction.UnblockAuthor].
 * @property muteThreadComingSoon "Coming soon" copy for [PostOverflowAction.MuteThread].
 * @property unmuteThreadComingSoon "Coming soon" copy for [PostOverflowAction.UnmuteThread].
 * @property textCopied Copy shown after a post's text is copied to the clipboard.
 */
data class InteractionStrings(
    val errorNetwork: String,
    val errorUnauthenticated: String,
    val errorUnknown: String,
    val linkCopied: String,
    val clipLabel: String,
    val reportComingSoon: String,
    val muteComingSoon: String,
    val unmuteComingSoon: String,
    val blockComingSoon: String,
    val unblockComingSoon: String,
    val muteThreadComingSoon: String,
    val unmuteThreadComingSoon: String,
    val textCopied: String,
    val deleteTitle: String,
    val deleteBody: String,
    val deleteConfirm: String,
    val deleteCancel: String,
    val deleteSuccess: String,
    /** Shown when no browser can open the translator. */
    val translationUnavailable: String,
)

/**
 * Derived state returned by [rememberPostInteractions].
 *
 * @property callbacks The [PostCallbacks] block to pass to every [net.kikin.nubecita.designsystem.component.PostCard]
 *   on the screen.
 * @property tapMarkers The most-recently-tapped post URIs for like / repost,
 *   updated synchronously on each tap so the count ±1 animation fires before
 *   the network resolves.
 */
data class PostInteractions(
    val callbacks: PostCallbacks,
    val tapMarkers: PostTapMarkers,
)

/**
 * Feature-agnostic Compose helper that wires a [PostInteractionHandler] into
 * a screen's [PostCallbacks] block, tap-marker state, and effect collector
 * (snackbars + navigation + share sheet + clipboard).
 *
 * This is the generalization of `rememberFeedInteractions`'s post-interaction
 * half (excluding the feed-local video-coordinator and composer-submit bus).
 * Each feed-like surface calls this once at the top of its `@Composable`
 * function and unpacks the returned [PostInteractions] into the stateless
 * content composable below.
 *
 * **Effect mapping:**
 * - [InteractionEffect.ShowError] → replace-not-stack snackbar (dismisses any
 *   current snackbar then shows the error copy from [strings]).
 * - [InteractionEffect.SharePost] → fire the system share sheet via
 *   `Context.launchPostShare`.
 * - [InteractionEffect.CopyPermalink] → write to [ClipboardManager] + show a
 *   replace-not-stack snackbar with [InteractionStrings.linkCopied].
 * - [InteractionEffect.ShowComingSoon] → replace-not-stack snackbar with the
 *   per-action copy from [strings].
 * - [InteractionEffect.RequireSignIn] → hand the action to
 *   `LocalSignInLauncher`, which signs the guest in and finishes it.
 * - [InteractionEffect.OpenInNewWindow] → open the post with [LocalAppWindowOpener].
 * - [InteractionEffect.NavigateToComposer] → push [ComposerRoute] onto
 *   [LocalMainShellNavState].
 * - [InteractionEffect.NavigateToReport] → push [Report.forPost] onto
 *   [LocalMainShellNavState].
 * - [InteractionEffect.NavigateToBlock] → push [Block.forAccount] onto
 *   [LocalMainShellNavState].
 *
 * @param handler The [PostInteractionHandler] bound in the ViewModel's `init`.
 * @param snackbarHostState The screen's [SnackbarHostState]; snackbars from
 *   this helper replace any currently visible snackbar (replace-not-stack).
 * @param strings All snackbar / clipboard strings pre-resolved via
 *   `stringResource(...)` by the caller so locale changes participate in
 *   recomposition.
 * @param onInteractionError Optional hook invoked at the start of the
 *   [InteractionEffect.ShowError] arm, before the snackbar is shown. Callers
 *   may pass `{ haptics.rejected() }` here to restore the deliberate
 *   "toggle-was-rejected" haptic cue without coupling this helper to
 *   [net.kikin.nubecita.core.common.haptic.PostHaptics] directly.
 * @param onNavigate Where composer, report, block, live card, feed and starter pack
 *   routes go. Defaults to
 *   the `MainShell` stack; an `@OuterShell` screen must pass its own, because
 *   [LocalMainShellNavState] throws there.
 */
@Composable
fun rememberPostInteractions(
    handler: PostInteractionHandler,
    snackbarHostState: SnackbarHostState,
    strings: InteractionStrings,
    onInteractionError: () -> Unit = {},
    onNavigate: (NavKey) -> Unit = LocalMainShellNavState.current::add,
): PostInteractions {
    val context = LocalContext.current

    // Stable wrapper so the long-lived LaunchedEffect below always calls the
    // most recent lambda the caller passed without restarting the collector
    // on every recomposition (compose:lambda-param-in-effect).
    val currentOnInteractionError by rememberUpdatedState(onInteractionError)
    // Wrap strings the same way: locale/config changes recompose with new
    // InteractionStrings, but the running collector keeps using the latest
    // copy without restarting (which would drop in-flight effects).
    val currentStrings by rememberUpdatedState(strings)
    val currentNoticeText by rememberUpdatedState(rememberInteractionNoticeText())
    // Read by the callbacks below and by the long-lived collector further down,
    // so a re-provided nav state is used without rebuilding either.
    val currentOnNavigate by rememberUpdatedState(onNavigate)
    val currentContext by rememberUpdatedState(context)

    val callbacks =
        remember(handler) {
            PostCallbacks(
                onLike = { post -> handler.onLike(post) },
                onBookmark = { post -> handler.onBookmark(post) },
                onRepost = { post -> handler.onRepost(post) },
                onQuote = { post -> handler.onQuote(post) },
                onReply = { post -> handler.onReply(post) },
                onShare = { post -> handler.onShare(post) },
                onShareLongPress = { post -> handler.onShareLongPress(post) },
                onOverflowAction = { post, action ->
                    handler.recordOverflowAction(action)
                    handler.onOverflowAction(post, action)
                },
                // PostCard calls this only for an author who is live at the tap
                // (PostCallbacks.avatarTap); a status that is missing after all
                // opens nothing. Straight to navigation: the card is a route, and
                // nothing about opening it needs the handler.
                onLiveAvatarTap = { author ->
                    author.liveStatus?.let { status -> currentOnNavigate(LiveNow.from(author, status)) }
                },
                onRecordCardTap = { card -> currentContext.openRecordCard(card, currentOnNavigate) },
                onSubscribe = { post -> handler.onSubscribe(post) },
                onExternalEmbedTap = { uri, target ->
                    handler.recordLinkCardTap(target)
                    currentContext.openLinkCard(uri)
                },
            )
        }

    val tapMarkers by handler.tapMarkers.collectAsStateWithLifecycle()

    // The post awaiting delete confirmation, or null. Held here rather than in
    // each screen's UiState so every surface that renders post cards gets the
    // confirmation without wiring one, and so the destructive call has exactly
    // one gate in the app.
    var pendingDelete by remember { mutableStateOf<PostUi?>(null) }

    val clipboardManager =
        remember(context) {
            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        }

    // Wrap the composition-scoped captures the long-lived collector reads so a
    // config/context change is reflected without restarting the collector — same
    // rationale as currentStrings above (currentOnNavigate and currentContext are
    // declared with it).
    val currentSignInLauncher by rememberUpdatedState(LocalSignInLauncher.current)
    val currentWindowOpener by rememberUpdatedState(LocalAppWindowOpener.current)

    // Sharing is the strongest positive signal we have. Ask on the way back
    // from the share sheet, a natural pause, never while it is open.
    val reviewActivity = LocalActivity.current
    // Saveable: the Activity can be recreated while the share sheet is up.
    var returningFromShare by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (returningFromShare) {
            returningFromShare = false
            reviewActivity?.requestReviewIfEligible(ReviewTrigger.Share)
        }
        onPauseOrDispose { }
    }
    val currentClipboardManager by rememberUpdatedState(clipboardManager)

    LaunchedEffect(handler, snackbarHostState) {
        handler.interactionEffects.collect { effect ->
            when (effect) {
                is InteractionEffect.ShowError -> {
                    val message =
                        when (effect.error) {
                            InteractionError.Network -> currentStrings.errorNetwork
                            InteractionError.Unauthenticated -> currentStrings.errorUnauthenticated
                            InteractionError.Unknown -> currentStrings.errorUnknown
                        }
                    // Fire the caller-supplied error hook (e.g. haptics.rejected())
                    // before the snackbar so the tactile cue is synchronous with
                    // the visual one. Default is a no-op. Routed through
                    // currentOnInteractionError (rememberUpdatedState) so
                    // the latest lambda is always called without restarting
                    // the effect collector.
                    currentOnInteractionError()
                    // Replace, don't stack — successive errors during a flapping
                    // network spell would otherwise queue snackbars indefinitely.
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message = message)
                }

                is InteractionEffect.SharePost -> {
                    returningFromShare = true
                    currentContext.launchPostShare(effect.intent)
                }

                is InteractionEffect.CopyPermalink -> {
                    currentClipboardManager.setPrimaryClip(
                        ClipData.newPlainText(currentStrings.clipLabel, effect.permalink),
                    )
                    snackbarHostState.showCopyConfirmation(currentStrings.linkCopied)
                }

                is InteractionEffect.CopyPostText -> {
                    currentClipboardManager.setPrimaryClip(
                        ClipData.newPlainText(currentStrings.clipLabel, effect.text),
                    )
                    snackbarHostState.showCopyConfirmation(currentStrings.textCopied)
                }

                is InteractionEffect.OpenTranslation -> {
                    try {
                        CustomTabsIntent
                            .Builder()
                            .build()
                            .apply { intent.openBesideApp(currentContext) }
                            .launchUrl(currentContext, effect.url.toUri())
                    } catch (notFound: ActivityNotFoundException) {
                        // No browser / Custom Tabs provider on the device.
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(message = currentStrings.translationUnavailable)
                    } catch (denied: SecurityException) {
                        // A managed or hardened device can refuse the VIEW intent
                        // outright rather than simply having nothing to handle it.
                        // Same recoverable outcome for the user either way, so it
                        // takes the same path rather than crashing.
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(message = currentStrings.translationUnavailable)
                    }
                }

                // Null only if the device changed under the open menu; the row isn't offered then.
                is InteractionEffect.OpenInNewWindow ->
                    currentWindowOpener?.open(PostDetailRoute(effect.postUri))

                is InteractionEffect.ShowComingSoon -> {
                    val message =
                        when (effect.action) {
                            PostOverflowAction.ReportPost -> currentStrings.reportComingSoon
                            PostOverflowAction.ReportAuthor -> currentStrings.reportComingSoon
                            PostOverflowAction.MuteAuthor -> currentStrings.muteComingSoon
                            PostOverflowAction.UnmuteAuthor -> currentStrings.unmuteComingSoon
                            PostOverflowAction.BlockAuthor -> currentStrings.blockComingSoon
                            PostOverflowAction.UnblockAuthor -> currentStrings.unblockComingSoon
                            PostOverflowAction.MuteThread -> currentStrings.muteThreadComingSoon
                            PostOverflowAction.UnmuteThread -> currentStrings.unmuteThreadComingSoon
                            // CopyPostText is handled by the CopyPostText effect above
                            // (it copies), never as a coming-soon; kept for exhaustiveness.
                            PostOverflowAction.CopyPostText -> currentStrings.textCopied
                            // Handled by the OpenTranslation effect above (it opens a
                            // Custom Tab), never as a coming-soon; kept for exhaustiveness.
                            PostOverflowAction.TranslatePost -> currentStrings.translationUnavailable
                            // DeletePost is never a coming-soon: it routes
                            // through ConfirmDeletePost → onConfirmDeletePost.
                            // Present only to keep this when exhaustive.
                            PostOverflowAction.DeletePost -> currentStrings.deleteTitle
                            // Pin / unpin report through ShowNotice, never as a
                            // coming-soon; present only to keep this when exhaustive.
                            // Pin / unpin report through ShowNotice and Edit opens the
                            // composer, or another window; none is a coming-soon.
                            PostOverflowAction.PinPost,
                            PostOverflowAction.UnpinPost,
                            PostOverflowAction.EditPost,
                            PostOverflowAction.OpenInNewWindow,
                            -> currentStrings.errorUnknown
                        }
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message = message)
                }

                is InteractionEffect.ShowNotice -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message = currentNoticeText.getValue(effect.notice))
                }

                is InteractionEffect.RequireSignIn ->
                    currentSignInLauncher.request(effect.action, effect.trigger)

                is InteractionEffect.NavigateToComposer ->
                    currentOnNavigate(
                        ComposerRoute(
                            replyToUri = effect.replyToUri,
                            quotePostUri = effect.quoteUri,
                            editPostUri = effect.editPostUri,
                        ),
                    )

                is InteractionEffect.NavigateToReport ->
                    currentOnNavigate(Report.forPost(effect.post))

                is InteractionEffect.NavigateToReportAccount ->
                    currentOnNavigate(Report.forAccount(effect.did))

                is InteractionEffect.NavigateToBlock ->
                    currentOnNavigate(Block.forAccount(did = effect.did, handle = effect.handle))

                is InteractionEffect.ConfirmDeletePost -> pendingDelete = effect.post

                // The surface removes the item (or pops, in post detail); this
                // only confirms it happened. Replace-not-stack, matching the
                // other confirmations here.
                is InteractionEffect.PostDeleted -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message = currentStrings.deleteSuccess)
                }
            }
        }
    }

    pendingDelete?.let { post ->
        NubecitaAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(currentStrings.deleteTitle) },
            text = { Text(currentStrings.deleteBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        // Clear first: the dialog must not linger while the
                        // request is in flight, and a second tap must not be
                        // able to fire deleteRecord twice.
                        pendingDelete = null
                        handler.onConfirmDeletePost(post)
                    },
                ) {
                    Text(
                        text = currentStrings.deleteConfirm,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(currentStrings.deleteCancel)
                }
            },
        )
    }

    return PostInteractions(
        callbacks = callbacks,
        tapMarkers = tapMarkers,
    )
}

/**
 * Show a "copied" confirmation for a clipboard action — but only below Android
 * 13. On API 33+ the system shows its own clipboard-confirmation overlay
 * automatically, so an app-level snackbar would double-confirm (Gemini review,
 * #752). Replaces any pending snackbar (a fresh confirmation outranks a stale
 * error). Shared by the copy-link and copy-text effects so both behave the same.
 */
private suspend fun SnackbarHostState.showCopyConfirmation(message: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
    currentSnackbarData?.dismiss()
    showSnackbar(message = message)
}

/**
 * Copy for every [InteractionNotice], resolved from `:designsystem` strings so
 * the per-surface [InteractionStrings] need no new fields.
 */
@Composable
private fun rememberInteractionNoticeText(): Map<InteractionNotice, String> {
    val threadMuted = stringResource(DesignSystemR.string.post_notice_thread_muted)
    val threadUnmuted = stringResource(DesignSystemR.string.post_notice_thread_unmuted)
    val muteThreadFailed = stringResource(DesignSystemR.string.post_notice_mute_thread_failed)
    val unmuteThreadFailed = stringResource(DesignSystemR.string.post_notice_unmute_thread_failed)
    val postPinned = stringResource(DesignSystemR.string.post_notice_post_pinned)
    val postUnpinned = stringResource(DesignSystemR.string.post_notice_post_unpinned)
    val pinFailed = stringResource(DesignSystemR.string.post_notice_pin_failed)
    val unpinFailed = stringResource(DesignSystemR.string.post_notice_unpin_failed)
    return remember(threadMuted, threadUnmuted, muteThreadFailed, unmuteThreadFailed, postPinned, postUnpinned, pinFailed, unpinFailed) {
        mapOf(
            InteractionNotice.ThreadMuted to threadMuted,
            InteractionNotice.ThreadUnmuted to threadUnmuted,
            InteractionNotice.MuteThreadFailed to muteThreadFailed,
            InteractionNotice.UnmuteThreadFailed to unmuteThreadFailed,
            InteractionNotice.PostPinned to postPinned,
            InteractionNotice.PostUnpinned to postUnpinned,
            InteractionNotice.PinFailed to pinFailed,
            InteractionNotice.UnpinFailed to unpinFailed,
        )
    }
}
