package net.kikin.nubecita.appfunctions

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import net.kikin.nubecita.MainActivity
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import java.util.Objects

/**
 * The intent that opens the composer with a post an agent prepared. Built by
 * the AppFunction service and read back by [MainActivity].
 *
 * [MainActivity] is exported, so any app can send this action: [routeFor]
 * treats every extra as untrusted input. That gives another app nothing the
 * share target doesn't already — text in the composer that the user still has
 * to send — plus the choice of which post it replies to or quotes.
 */
internal object PreparePostIntents {
    const val ACTION = "net.kikin.nubecita.action.PREPARE_POST"

    private const val EXTRA_TEXT = "net.kikin.nubecita.extra.POST_TEXT"
    private const val EXTRA_REPLY_TO = "net.kikin.nubecita.extra.REPLY_TO_POST_URI"
    private const val EXTRA_QUOTE = "net.kikin.nubecita.extra.QUOTE_POST_URI"

    /**
     * Upper bound on prepared text, the same guard the share target applies.
     * Far above what a post holds; the composer enforces the real limit.
     */
    const val MAX_TEXT_LENGTH = 10_000

    fun pendingIntent(
        context: Context,
        request: PreparedPostRequest,
    ): PendingIntent {
        // Explicit and immutable, so whoever holds it can't change where it leads.
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION)
                .putExtra(EXTRA_TEXT, request.text)
                .putExtra(EXTRA_REPLY_TO, request.replyToPostUri)
                .putExtra(EXTRA_QUOTE, request.quotePostUri)
        // Extras don't count towards PendingIntent identity, so the request code
        // carries the content: two different prepared posts don't overwrite each other.
        val requestCode = Objects.hash(request.text, request.replyToPostUri, request.quotePostUri)
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** The composer route [intent] asks for, or null when it carries nothing usable. */
    fun routeOrNull(intent: Intent): ComposerRoute? =
        routeFor(
            text = intent.getCharSequenceExtra(EXTRA_TEXT),
            replyToPostUri = intent.getStringExtra(EXTRA_REPLY_TO),
            quotePostUri = intent.getStringExtra(EXTRA_QUOTE),
        )

    /**
     * The composer route for untrusted values read off an intent, or null when
     * there is no usable text. A reply or quote target that isn't a post's
     * canonical AT URI — the only form the service writes — is dropped rather
     * than failing the whole request: the user still gets their text.
     */
    fun routeFor(
        text: CharSequence?,
        replyToPostUri: String?,
        quotePostUri: String?,
    ): ComposerRoute? {
        val postText =
            text
                ?.takeIf { it.length <= MAX_TEXT_LENGTH }
                ?.toString()
                ?.takeIf { it.isNotBlank() }
                ?: return null
        return ComposerRoute(
            sharedText = postText,
            replyToUri = replyToPostUri?.takeIf(PostReference::isCanonicalPostAtUri),
            quotePostUri = quotePostUri?.takeIf(PostReference::isCanonicalPostAtUri),
        )
    }

    /** Strips the payload so a rotation or re-delivery can't open the composer twice. */
    fun consume(intent: Intent) {
        intent.removeExtra(EXTRA_TEXT)
        intent.removeExtra(EXTRA_REPLY_TO)
        intent.removeExtra(EXTRA_QUOTE)
    }
}
