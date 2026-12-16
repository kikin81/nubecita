package net.kikin.nubecita.core.feedmapping

import io.github.kikin81.atproto.com.atproto.label.Label

/**
 * The account label by which someone asks not to be shown to logged-out
 * readers. Bluesky's own apps honour it; the public AppView still returns the
 * account and its posts to an unauthenticated caller, so honouring it is the
 * client's job.
 */
public const val NO_UNAUTHENTICATED_LABEL: String = "!no-unauthenticated"

/**
 * Whether these **account** labels ask for signed-in viewers only. Pass the
 * author's or the profile's labels (`author.labels`, `ProfileView.labels`),
 * not a post's: the AppView does not copy this label onto the post.
 *
 * A negated label withdraws the request. Whether to act on the answer is the
 * caller's decision, and only ever for a reader known to be signed out.
 */
public fun List<Label>?.asksForSignedInViewers(): Boolean = this?.any { it.`val` == NO_UNAUTHENTICATED_LABEL && it.neg != true } == true
