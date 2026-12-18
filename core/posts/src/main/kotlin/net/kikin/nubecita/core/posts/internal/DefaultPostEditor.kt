package net.kikin.nubecita.core.posts.internal

import io.github.kikin81.atproto.app.bsky.richtext.Facet
import io.github.kikin81.atproto.runtime.AtUri
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.coroutines.runCatchingCancellable
import net.kikin.nubecita.core.database.dao.CachedPostDao
import net.kikin.nubecita.core.posting.ComposerError
import net.kikin.nubecita.core.posting.EditBlockReason
import net.kikin.nubecita.core.posting.EditablePost
import net.kikin.nubecita.core.posting.EditedPostRecord
import net.kikin.nubecita.core.posting.PostEditor
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.core.postinteractions.PostEditOverlay
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.profile.ActorProfileRepository
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.POST_EDIT_MIN_ACCOUNT_AGE
import net.kikin.nubecita.data.models.POST_EDIT_WINDOW
import net.kikin.nubecita.data.models.PostUi
import timber.log.Timber
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * Production [PostEditor]. Flavor-agnostic like the outgoing-post store: the
 * bench build gets its offline behavior from the bench [PostingRepository]
 * and [PostRepository] it depends on.
 *
 * Saving follows the official client (social-app `useEditPostMutation`): the
 * PDS accepts any update, so success is only reported once the AppView serves
 * the new CID. Then the edit is applied to every cached copy — the in-memory
 * interaction cache, which every post surface merges, and the stored post the
 * feed and thread caches render from — and to the posts sent from this
 * process, which render from the outgoing store until their screen reloads.
 */
internal class DefaultPostEditor
    @Inject
    constructor(
        private val postRepository: PostRepository,
        private val postingRepository: PostingRepository,
        private val actorProfileRepository: ActorProfileRepository,
        private val sessionStateProvider: SessionStateProvider,
        private val postInteractionsCache: PostInteractionsCache,
        private val cachedPostDao: CachedPostDao,
        private val sentPostEdits: SentPostEdits,
        private val clock: Clock,
    ) : PostEditor {
        override suspend fun load(postUri: String): Result<EditablePost> =
            runCatchingCancellable {
                val post =
                    postRepository.getPost(postUri).getOrElse {
                        throw ComposerError.EditNotAllowed(EditBlockReason.NotFound)
                    }
                val indexedAt = post.indexedAt ?: throw ComposerError.EditNotAllowed(EditBlockReason.NotFound)
                when {
                    !post.viewer.isOwnPost -> throw ComposerError.EditNotAllowed(EditBlockReason.NotOwnPost)
                    post.editedAt != null -> throw ComposerError.EditNotAllowed(EditBlockReason.AlreadyEdited)
                    clock.now() >= indexedAt + POST_EDIT_WINDOW -> throw ComposerError.EditNotAllowed(EditBlockReason.WindowClosed)
                    isAccountTooNew() -> throw ComposerError.EditNotAllowed(EditBlockReason.AccountTooNew)
                }
                EditablePost(
                    uri = post.id,
                    cid = post.cid,
                    text = editableText(post.text, post.facets),
                    langs = post.langs,
                    indexedAt = indexedAt,
                    hasEmbed = post.embed !is EmbedUi.Empty,
                )
            }

        override suspend fun save(
            post: EditablePost,
            text: String,
            langs: List<String>,
        ): Result<Unit> =
            runCatchingCancellable {
                // The AppView keeps accepting edits a little past the window the UI
                // shows; past that grace it would quietly reject this one.
                if (clock.now() >= post.indexedAt + POST_EDIT_WINDOW + ACCEPTANCE_GRACE) {
                    throw ComposerError.EditNotAllowed(EditBlockReason.WindowClosed)
                }
                val record = postingRepository.editPost(AtUri(post.uri), post.cid, text, langs).getOrThrow()
                val served = awaitServed(post.uri, record.cid) ?: throw ComposerError.EditNotConfirmed
                val overlay =
                    PostEditOverlay(
                        cid = record.cid,
                        text = record.text,
                        facets = record.facets.toImmutableList(),
                        langs = record.langs.toImmutableList(),
                        editedAt = served.editedAt ?: clock.now(),
                    )
                postInteractionsCache.markEdited(post.uri, overlay)
                // A post sent from this process renders from the outgoing store
                // until its screen reloads, out of the cache's reach.
                sentPostEdits.onPostEdited(served)
                updateStoredPost(post.uri, record, overlay)
            }.onFailure { throwable ->
                Timber.tag(TAG).w(throwable, "save(rkey=%s) failed: %s", post.uri.substringAfterLast('/'), throwable.javaClass.name)
            }

        /**
         * The post as the AppView serves it once its CID is [cid], polling up to
         * [CONFIRM_ATTEMPTS] times [CONFIRM_INTERVAL] apart; null if it never
         * does. A failed read counts as not yet.
         */
        private suspend fun awaitServed(
            uri: String,
            cid: String,
        ): PostUi? {
            repeat(CONFIRM_ATTEMPTS) { attempt ->
                if (attempt > 0) delay(CONFIRM_INTERVAL)
                postRepository
                    .getPost(uri)
                    .getOrNull()
                    ?.takeIf { it.cid == cid }
                    ?.let { return it }
            }
            return null
        }

        /** An account under a week old can't edit; an unknown age is allowed, as in the official client. */
        private suspend fun isAccountTooNew(): Boolean {
            val did = (sessionStateProvider.state.value as? SessionState.SignedIn)?.did ?: return false
            val createdAt = actorProfileRepository.fetchProfile(did).getOrNull()?.createdAt ?: return false
            return clock.now() < createdAt + POST_EDIT_MIN_ACCOUNT_AGE
        }

        /**
         * Rewrite the stored copy of the post (`cached_post.post_blob`, the full
         * `PostView` JSON) with the edit, so the feed and thread caches show it
         * after a restart too, before their next refresh. Best effort: a failure
         * leaves the old copy, which the next refresh replaces.
         */
        private suspend fun updateStoredPost(
            uri: String,
            record: EditedPostRecord,
            overlay: PostEditOverlay,
        ) {
            val account = (sessionStateProvider.state.value as? SessionState.SignedIn)?.did ?: return
            runCatchingCancellable {
                val stored = cachedPostDao.byUri(account, uri) ?: return@runCatchingCancellable
                // No blob: a tombstone, which an edit doesn't revive.
                val raw = stored.postBlob ?: return@runCatchingCancellable
                val blob = BlobJson.parseToJsonElement(raw).jsonObject
                val recordJson = blob[KEY_RECORD]?.jsonObject ?: return@runCatchingCancellable
                val editedRecord =
                    JsonObject(
                        buildMap {
                            putAll(recordJson)
                            put(KEY_TEXT, JsonPrimitive(record.text))
                            putOrRemove(KEY_FACETS, record.facets.takeIf { it.isNotEmpty() }?.let(::encodeFacets))
                            putOrRemove(KEY_LANGS, record.langs.takeIf { it.isNotEmpty() }?.let { tags -> JsonArray(tags.map(::JsonPrimitive)) })
                        },
                    )
                val editedBlob =
                    JsonObject(
                        blob +
                            mapOf(
                                KEY_RECORD to editedRecord,
                                KEY_CID to JsonPrimitive(record.cid),
                                KEY_EDITED_AT to JsonPrimitive(overlay.editedAt.toString()),
                            ),
                    )
                cachedPostDao.upsert(
                    listOf(stored.copy(cid = record.cid, text = record.text, postBlob = BlobJson.encodeToString(JsonObject.serializer(), editedBlob))),
                )
            }.onFailure { throwable ->
                Timber.tag(TAG).w(throwable, "stored post update failed: %s", throwable.javaClass.name)
            }
        }

        private fun encodeFacets(facets: List<Facet>): JsonElement = BlobJson.encodeToJsonElement(ListSerializer(Facet.serializer()), facets)

        private fun MutableMap<String, JsonElement>.putOrRemove(
            key: String,
            value: JsonElement?,
        ) {
            if (value == null) remove(key) else put(key, value)
        }

        private companion object {
            const val TAG = "PostEditor"
            const val CONFIRM_ATTEMPTS = 15
            val CONFIRM_INTERVAL = 1.seconds

            /** How long past the window the AppView still accepts an edit (social-app `EDIT_WINDOW_MS`). */
            val ACCEPTANCE_GRACE = 30.seconds

            const val KEY_RECORD = "record"
            const val KEY_TEXT = "text"
            const val KEY_FACETS = "facets"
            const val KEY_LANGS = "langs"
            const val KEY_CID = "cid"
            const val KEY_EDITED_AT = "editedAt"

            /** Mirrors the `CacheJson` configs that write `post_blob`. */
            val BlobJson: Json =
                Json {
                    ignoreUnknownKeys = true
                    explicitNulls = false
                }
        }
    }
