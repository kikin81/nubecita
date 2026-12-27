package net.kikin.nubecita.core.common.navigation

import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.serialization.NavKeySerializer
import kotlinx.serialization.Serializable

/**
 * What a guest was doing when sign-in started, finished once they are signed
 * in. At most one is pending at a time; see [SignInLauncher.request].
 *
 * Saved with the rest of the navigation state, so every variant is
 * `@Serializable` and holds only plain values: a pending action survives the
 * process being killed while the browser is open for sign-in.
 */
@Serializable
sealed interface PendingAction {
    /** A plain "Sign in": nothing to finish. */
    @Serializable
    data object None : PendingAction

    /** Open [route] on [stack], the stack the push that started sign-in was headed for. */
    @Serializable
    data class Open(
        @Serializable(with = PendingRouteSerializer::class) val route: NavKey,
        val stack: TargetStack,
    ) : PendingAction

    @Serializable
    data class Like(
        val uri: String,
        val cid: String,
    ) : PendingAction

    @Serializable
    data class Repost(
        val uri: String,
        val cid: String,
    ) : PendingAction

    @Serializable
    data class Bookmark(
        val uri: String,
        val cid: String,
    ) : PendingAction

    @Serializable
    data class Follow(
        val did: String,
    ) : PendingAction

    /** Subscribe to the publication the post at [uri] links to. */
    @Serializable
    data class Subscribe(
        val uri: String,
    ) : PendingAction
}

/** The two back stacks a route can be pushed on. */
enum class TargetStack {
    /** The app's outer stack (`Navigator`): login, media viewer, video player. */
    Outer,

    /** The active tab's stack inside `MainShell` (`MainShellNavState`). */
    Shell,
}

/**
 * What started a sign-in, as the analytics `trigger` param reports it. Each
 * value is the param's string bucket.
 */
enum class SignInTrigger(
    val value: String,
) {
    Like("like"),
    Repost("repost"),
    Bookmark("bookmark"),
    Follow("follow"),
    Subscribe("subscribe"),
    Reply("reply"),
    Quote("quote"),
    Compose("compose"),
    TabNotifications("tab_notifications"),
    TabChats("tab_chats"),
    TabProfile("tab_profile"),
    SearchPosts("search_posts"),
    Videos("videos"),
    Hashtag("hashtag"),
    FeedAuthRequired("feed_auth_required"),
    AuthorSignedInOnly("author_signed_in_only"),
    SessionEnded("session_ended"),
    TopBar("top_bar"),
    Other("other"),
}

/**
 * Decides whether a push may happen. `Navigator.goTo` and
 * `MainShellNavState.add` ask it before every push, so a guest's push of a
 * private route can start sign-in instead, wherever the push came from.
 */
fun interface PushGuard {
    /** True to push [key] onto [stack]; false when the guard took the push over. */
    fun mayPush(
        key: NavKey,
        stack: TargetStack,
    ): Boolean

    companion object {
        /** Lets every push through. */
        val AllowAll: PushGuard = PushGuard { _, _ -> true }
    }
}

/** Saves a pending route by its class name, the way Navigation 3 saves back stacks. */
internal object PendingRouteSerializer : NavKeySerializer<NavKey>()
