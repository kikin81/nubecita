package net.kikin.nubecita.feature.profile.impl.data

import io.github.kikin81.atproto.app.bsky.actor.ActorService
import io.github.kikin81.atproto.app.bsky.actor.GetProfilesRequest
import io.github.kikin81.atproto.app.bsky.actor.ProfileViewDetailed
import io.github.kikin81.atproto.app.bsky.feed.FeedService
import io.github.kikin81.atproto.app.bsky.feed.GetActorLikesRequest
import io.github.kikin81.atproto.com.atproto.repo.CreateRecordRequest
import io.github.kikin81.atproto.com.atproto.repo.DeleteRecordRequest
import io.github.kikin81.atproto.com.atproto.repo.GetRecordRequest
import io.github.kikin81.atproto.com.atproto.repo.PutRecordRequest
import io.github.kikin81.atproto.com.atproto.repo.RepoService
import io.github.kikin81.atproto.runtime.AtIdentifier
import io.github.kikin81.atproto.runtime.Blob
import io.github.kikin81.atproto.runtime.Cid
import io.github.kikin81.atproto.runtime.Nsid
import io.github.kikin81.atproto.runtime.RecordKey
import io.github.kikin81.atproto.runtime.XrpcError
import io.ktor.http.ContentType
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.auth.viewerIsGuest
import net.kikin.nubecita.core.common.coroutines.IoDispatcher
import net.kikin.nubecita.core.common.coroutines.runCatchingCancellable
import net.kikin.nubecita.core.feedmapping.asksForSignedInViewers
import net.kikin.nubecita.core.image.ImageEncoder
import net.kikin.nubecita.core.moderation.ModerationPreferencesRepository
import net.kikin.nubecita.core.postinteractions.FollowRepository
import net.kikin.nubecita.core.profile.ProfileCache
import net.kikin.nubecita.core.profile.ProfileRecordWriter
import net.kikin.nubecita.core.profile.SignedInOnlyProfileException
import net.kikin.nubecita.data.models.VerifierUi
import net.kikin.nubecita.feature.profile.impl.ProfileTab
import net.kikin.nubecita.feature.profile.impl.VerifierRef
import timber.log.Timber
import javax.inject.Inject
import kotlin.time.Clock
import kotlinx.serialization.json.Json as KotlinxJson

/**
 * Default [ProfileRepository] backed by the authenticated `XrpcClient`
 * provided by `:core:auth`. Mirrors the structure of
 * `:feature:feed:impl/data/DefaultFeedRepository` — same `runCatching`
 * + Timber error-identity logging pattern.
 *
 * No caching here; the upstream [net.kikin.nubecita.feature.profile.impl.ProfileViewModel]
 * holds the per-tab state and decides when to fetch. Repository
 * stays stateless so future multi-account swaps don't have to
 * invalidate any in-repo cache.
 *
 * Follow/unfollow delegate to the shared
 * `:core:post-interactions` [FollowRepository] so profile and
 * group-details (chats) write follows through one implementation.
 */
internal class DefaultProfileRepository
    @Inject
    constructor(
        private val xrpcClientProvider: XrpcClientProvider,
        private val sessionStateProvider: SessionStateProvider,
        private val moderationPreferences: ModerationPreferencesRepository,
        private val encoder: ImageEncoder,
        private val followRepository: FollowRepository,
        private val profileRecordWriter: ProfileRecordWriter,
        private val profileCache: ProfileCache,
        @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
    ) : ProfileRepository {
        // replay = 0 (only live collectors react) + extraBufferCapacity = 1
        // so tryEmit never drops the signal under a momentary slow collector.
        private val _ownProfileUpdates = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        override val ownProfileUpdates: SharedFlow<Unit> = _ownProfileUpdates.asSharedFlow()

        override suspend fun fetchHeader(actor: String): Result<ProfileHeaderWithViewer> =
            withContext(dispatcher) {
                runCatchingCancellable {
                    val client = xrpcClientProvider.reader()
                    val response = ActorService(client).getProfile(buildGetProfileRequest(actor))
                    // Before the cache write: a guest never stores a profile it may not show.
                    if (response.isHiddenFromViewer()) throw SignedInOnlyProfileException()
                    cacheSafely { profileCache.write(response) }
                    response.toProfileHeaderWithViewer(
                        viewerDid = (sessionStateProvider.state.value as? SessionState.SignedIn)?.did,
                        moderationPrefs = moderationPreferences.prefs.value,
                    )
                }.onFailure { throwable ->
                    // A definitive "gone" answer must not leave the dead profile
                    // renderable from cache; a transient failure keeps it.
                    if (throwable.isDefinitiveProfileGone()) cacheSafely { profileCache.remove(actor) }
                    // `actor` is a raw DID or handle (PII). Log only the
                    // error identity — matches the redaction discipline
                    // applied to DIDs in `:core:auth/DefaultXrpcClientProvider`.
                    Timber.tag(TAG).w(throwable, "fetchHeader failed: %s", throwable.javaClass.name)
                }
            }

        override suspend fun cachedHeader(actor: String): ProfileHeaderWithViewer? =
            withContext(dispatcher) {
                // A cache that can't be read is a miss, never a crash.
                val cached =
                    try {
                        profileCache.read(actor)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Exception) {
                        Timber.tag(TAG).w(error, "Profile cache read failed: %s", error.javaClass.name)
                        null
                    }
                // The cache outlives a sign-out, so a profile stored for a signed-in
                // reader can be on disk when a guest asks for it.
                cached?.takeUnless { it.isHiddenFromViewer() }?.toProfileHeaderWithViewer(
                    viewerDid = (sessionStateProvider.state.value as? SessionState.SignedIn)?.did,
                    moderationPrefs = moderationPreferences.prefs.value,
                )
            }

        /** True for a signed-out reader when the account asks for signed-in viewers only. */
        private fun ProfileViewDetailed.isHiddenFromViewer(): Boolean = sessionStateProvider.viewerIsGuest && labels.asksForSignedInViewers()

        /** The header cache is a speed layer: a storage failure is logged, never surfaced. */
        private suspend fun cacheSafely(block: suspend () -> Unit) {
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "Profile cache write failed: %s", error.javaClass.name)
            }
        }

        override suspend fun resolveVerifiers(refs: ImmutableList<VerifierRef>): Result<ImmutableList<VerifierUi>> =
            withContext(dispatcher) {
                if (refs.isEmpty()) return@withContext Result.success(persistentListOf())
                runCatchingCancellable {
                    val client = xrpcClientProvider.reader()
                    // getProfiles is capped at 25 actors/call; chunk defensively even though a
                    // profile realistically carries only a handful of verifiers.
                    val resolved =
                        buildList {
                            refs.map { AtIdentifier(it.did) }.chunked(GET_PROFILES_MAX).forEach { chunk ->
                                addAll(ActorService(client).getProfiles(GetProfilesRequest(chunk)).profiles)
                            }
                        }
                    val viewerIsGuest = sessionStateProvider.viewerIsGuest
                    val byDid =
                        resolved
                            .filterNot { viewerIsGuest && it.labels.asksForSignedInViewers() }
                            .associateBy { it.did.raw }
                    // Preserve the verifications' order; skip DIDs the appview didn't return
                    // (deleted / unresolvable accounts) rather than showing a bare DID.
                    refs
                        .mapNotNull { ref ->
                            val profile = byDid[ref.did] ?: return@mapNotNull null
                            VerifierUi(
                                did = ref.did,
                                handle = profile.handle.raw,
                                displayName = profile.displayName?.takeUnless { it.isBlank() },
                                verifiedAt = ref.verifiedAt,
                            )
                        }.toImmutableList()
                }.onFailure { throwable ->
                    Timber.tag(TAG).w(throwable, "resolveVerifiers failed: %s", throwable.javaClass.name)
                }
            }

        override suspend fun fetchTab(
            actor: String,
            tab: ProfileTab,
            cursor: String?,
            limit: Int,
        ): Result<ProfileTabPage> =
            withContext(dispatcher) {
                runCatchingCancellable {
                    // The Likes tab is a distinct endpoint (getActorLikes, own-profile
                    // only), not a getAuthorFeed filter; both return the same
                    // List<FeedViewPost> + cursor, so downstream mapping is identical.
                    // getActorLikes needs the session; the author feed is public, so a
                    // guest reads it through the public AppView.
                    val (feed, nextCursor) =
                        if (tab == ProfileTab.Likes) {
                            val response =
                                FeedService(xrpcClientProvider.authenticated()).getActorLikes(
                                    GetActorLikesRequest(
                                        actor = AtIdentifier(actor),
                                        cursor = cursor,
                                        limit = limit.toLong(),
                                    ),
                                )
                            response.feed to response.cursor
                        } else {
                            val response =
                                FeedService(xrpcClientProvider.reader())
                                    .getAuthorFeed(buildAuthorFeedRequest(actor, tab, cursor, limit))
                            response.feed to response.cursor
                        }
                    // Drop hard-filtered posts and cover warned media off the
                    // render path, against the cached prefs + viewer DID.
                    val prefs = moderationPreferences.prefs.value
                    val viewerDid = (sessionStateProvider.state.value as? SessionState.SignedIn)?.did
                    ProfileTabPage(
                        items = feed.toTabItems(tab, prefs, viewerDid, sessionStateProvider.viewerIsGuest),
                        nextCursor = nextCursor,
                    )
                }.onFailure { throwable ->
                    // (matches resolveVerifiers in this file + the repo-wide convention).
                    // `actor` is a raw DID or handle (PII); `cursor` is
                    // opaque appview state, also withheld. `tab` is a
                    // closed enum — safe to include for triage.
                    Timber.tag(TAG).w(
                        throwable,
                        "fetchTab(tab=%s) failed: %s",
                        tab,
                        throwable.javaClass.name,
                    )
                }
            }

        // Follow/unfollow delegate to the shared :core:post-interactions
        // FollowRepository so profile and group-details (chats) write follows
        // through one path. The redaction discipline + redaction-safe URI
        // parsing live there.
        override suspend fun follow(subjectDid: String): Result<String> = followRepository.follow(subjectDid)

        override suspend fun unfollow(followUri: String): Result<Unit> = followRepository.unfollow(followUri)

        override suspend fun updateProfile(
            displayName: String?,
            description: String?,
            avatar: ImageChange,
            banner: ImageChange,
            links: LinksChange,
            pronouns: String?,
        ): Result<Unit> =
            withContext(dispatcher) {
                // Explicit try/catch (not runCatching) so cancellation
                // propagates structurally — and so the swap-conflict /
                // create-if-missing XrpcError discrimination stays at the
                // top level rather than buried in onFailure. All failures
                // map to a typed ProfileUpdateError; the raw record body,
                // DID, and AT-URI are never logged (only the error
                // identity), matching the file's redaction discipline.
                try {
                    val selfDid =
                        when (val state = sessionStateProvider.state.value) {
                            is SessionState.SignedIn -> state.did
                            else -> return@withContext Result.failure(ProfileUpdateError.Unauthorized)
                        }
                    val client = xrpcClientProvider.authenticated()
                    val repo = RepoService(client)

                    // Read-modify-write through the shared :core:profile writer:
                    // it fetches the record (+ its CID for compare-and-swap, or
                    // null on a brand-new account), applies the merge below, and
                    // writes back with swapRecord. Unmanaged keys are copied
                    // verbatim, so pinnedPost / labels / createdAt / unknown
                    // future keys all survive.
                    var deletes: List<String> = emptyList()
                    profileRecordWriter
                        .update { existing ->
                            val merged =
                                buildMergedRecord(
                                    repo = repo,
                                    existing = existing ?: JsonObject(emptyMap()),
                                    isCreate = existing == null,
                                    displayName = displayName,
                                    description = description,
                                    avatar = avatar,
                                    banner = banner,
                                    pronouns = pronouns,
                                ).toMutableMap()
                            // Links: write link records BEFORE the profile so the
                            // profile never points at a record that doesn't exist yet.
                            deletes =
                                when (links) {
                                    LinksChange.Unchanged -> emptyList()
                                    is LinksChange.Replaced -> {
                                        val plan = planLinkWrites(links.links, links.original)
                                        val refs = writeLinkRecords(repo, selfDid, plan)
                                        if (refs.isEmpty()) merged.remove(KEY_LINKS) else merged[KEY_LINKS] = JsonArray(refs)
                                        plan.deletes
                                    }
                                }
                            JsonObject(merged)
                        }.getOrThrow()
                    // Tell any live own-profile screen to refetch its header so
                    // the saved fields (incl. the new avatar/banner CDN URLs)
                    // show without a manual refresh.
                    // Only now that the profile no longer references them.
                    deleteLinkRecords(repo, selfDid, deletes)
                    _ownProfileUpdates.tryEmit(Unit)
                    Result.success(Unit)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    Timber.tag(TAG).w(throwable, "updateProfile failed: %s", throwable.javaClass.name)
                    Result.failure(mapToProfileUpdateError(throwable))
                }
            }

        override suspend fun fetchOwnLinks(): Result<List<EditableProfileLink>> =
            withContext(dispatcher) {
                runCatchingCancellable {
                    val selfDid =
                        (sessionStateProvider.state.value as? SessionState.SignedIn)?.did
                            ?: throw ProfileUpdateError.Unauthorized
                    val client = xrpcClientProvider.authenticated()
                    val repo = RepoService(client)
                    val (profile, _) = fetchProfileRecord(repo, selfDid)
                    val refs =
                        (profile[KEY_LINKS] as? JsonArray)
                            .orEmpty()
                            .mapNotNull { (it as? JsonObject)?.get("uri").stringOrNull() }
                    if (refs.isEmpty()) return@runCatchingCancellable emptyList()
                    coroutineScope {
                        // Best-effort: the AppView's view carries the icon CDN URLs the
                        // records (blob refs) can't render. Missing → globe. Fetched in
                        // parallel with the (up to 10) link records.
                        val icons =
                            async {
                                runCatchingCancellable {
                                    ActorService(client)
                                        .getProfile(buildGetProfileRequest(selfDid))
                                        .links
                                        .orEmpty()
                                        .associate { it.uri.raw to it.icon?.raw }
                                }.getOrDefault(emptyMap())
                            }
                        val records = refs.map { uri -> async { fetchLinkRecord(repo, selfDid, uri) } }.awaitAll()
                        val iconByUri = icons.await()
                        refs.zip(records).mapNotNull { (uri, record) ->
                            val (value, cid) = record ?: return@mapNotNull null
                            val url = value[KEY_URL].stringOrNull() ?: return@mapNotNull null
                            EditableProfileLink(
                                localId = uri,
                                url = url,
                                title = value[KEY_TITLE].stringOrNull(),
                                uri = uri,
                                cid = cid,
                                record = value,
                                iconPreviewUrl = iconByUri[uri],
                            )
                        }
                    }
                }.onFailure { throwable ->
                    Timber.tag(TAG).w(throwable, "fetchOwnLinks failed: %s", throwable.javaClass.name)
                }
            }

        /** One link record + its current CID, or null when it no longer exists. */
        private suspend fun fetchLinkRecord(
            repo: RepoService,
            selfDid: String,
            uri: String,
        ): Pair<JsonObject, String?>? =
            try {
                val response =
                    repo.getRecord(
                        GetRecordRequest(
                            collection = Nsid(LINK_NSID),
                            repo = AtIdentifier(selfDid),
                            rkey = RecordKey(uri.substringAfterLast('/')),
                        ),
                    )
                response.value to response.cid?.raw
            } catch (error: XrpcError) {
                // The profile can point at a record that was since deleted.
                if (error.errorName == ERROR_RECORD_NOT_FOUND) null else throw error
            }

        /**
         * Executes [plan]'s link writes in display order and returns the
         * strongRefs for the profile's `links` field.
         */
        private suspend fun writeLinkRecords(
            repo: RepoService,
            selfDid: String,
            plan: LinkWritePlan,
        ): List<JsonObject> =
            // Independent writes run concurrently; awaitAll keeps display order.
            // Any failure cancels the rest and fails the save before the profile write.
            coroutineScope {
                plan.writes
                    .map { write -> async { writeLinkRecord(repo, selfDid, write) } }
                    .awaitAll()
            }

        private suspend fun writeLinkRecord(
            repo: RepoService,
            selfDid: String,
            write: LinkWrite,
        ): JsonObject {
            val link = write.link
            return when (write) {
                is LinkWrite.Reuse -> strongRef(requireNotNull(link.uri), requireNotNull(link.cid))
                is LinkWrite.Create -> {
                    val response =
                        repo.createRecord(
                            CreateRecordRequest(
                                collection = Nsid(LINK_NSID),
                                repo = AtIdentifier(selfDid),
                                record = buildLinkRecord(repo, link),
                            ),
                        )
                    strongRef(response.uri.raw, response.cid.raw)
                }
                is LinkWrite.Put -> {
                    val uri = requireNotNull(link.uri)
                    val response =
                        repo.putRecord(
                            PutRecordRequest(
                                collection = Nsid(LINK_NSID),
                                repo = AtIdentifier(selfDid),
                                rkey = RecordKey(uri.substringAfterLast('/')),
                                record = buildLinkRecord(repo, link),
                            ),
                        )
                    strongRef(response.uri.raw, response.cid.raw)
                }
            }
        }

        /**
         * The `app.bsky.actor.link` body for a create / put. A put merges onto
         * the record as read (keeping self-labels and unknown keys). The icon:
         * a pending favicon is uploaded and set; otherwise an unchanged URL keeps
         * the stored icon and a changed URL drops it (it was the old site's).
         * An icon upload failure drops the icon rather than failing the save.
         */
        private suspend fun buildLinkRecord(
            repo: RepoService,
            link: EditableProfileLink,
        ): JsonObject {
            val base = link.record
            val record = base?.toMutableMap() ?: mutableMapOf()
            record[KEY_TYPE] = JsonPrimitive(LINK_NSID)
            val urlChanged = base?.get(KEY_URL).stringOrNull() != link.url
            record[KEY_URL] = JsonPrimitive(link.url)
            val title = link.title?.trim()
            if (title.isNullOrEmpty()) record.remove(KEY_TITLE) else record[KEY_TITLE] = JsonPrimitive(title)
            val pending = link.pendingIcon
            val uploaded = pending?.let { uploadLinkIcon(repo, it) }
            when {
                uploaded != null -> record[KEY_ICON] = blobJson.encodeToJsonElement(Blob.serializer(), uploaded)
                pending != null || urlChanged -> record.remove(KEY_ICON)
            }
            if (record[KEY_CREATED_AT] == null) record[KEY_CREATED_AT] = JsonPrimitive(Clock.System.now().toString())
            return JsonObject(record)
        }

        private suspend fun uploadLinkIcon(
            repo: RepoService,
            icon: PendingIcon,
        ): Blob? =
            try {
                repo.uploadBlob(input = icon.bytes, inputContentType = ContentType.Image.PNG).blob
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                Timber.tag(TAG).w("link icon upload failed: %s", throwable.javaClass.name)
                null
            }

        /** Deletes unreferenced link records, concurrently. Best-effort: an orphan is invisible. */
        private suspend fun deleteLinkRecords(
            repo: RepoService,
            selfDid: String,
            uris: List<String>,
        ) {
            if (uris.isEmpty()) return
            coroutineScope {
                uris
                    .map { uri ->
                        async {
                            try {
                                repo.deleteRecord(
                                    DeleteRecordRequest(
                                        collection = Nsid(LINK_NSID),
                                        repo = AtIdentifier(selfDid),
                                        rkey = RecordKey(uri.substringAfterLast('/')),
                                    ),
                                )
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (throwable: Throwable) {
                                Timber.tag(TAG).w("link record delete failed: %s", throwable.javaClass.name)
                            }
                        }
                    }.awaitAll()
            }
        }

        /**
         * The string value of a field read from the PDS, or null when it's absent
         * or not a string. Records are untrusted: a malformed field must skip the
         * link, not throw (`jsonPrimitive` throws on objects and arrays).
         */
        private fun JsonElement?.stringOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

        private fun strongRef(
            uri: String,
            cid: String,
        ): JsonObject = JsonObject(mapOf("uri" to JsonPrimitive(uri), "cid" to JsonPrimitive(cid)))

        /**
         * Fetches the `app.bsky.actor.profile`/`self` record. Returns the
         * raw record body paired with its CID for compare-and-swap. A
         * `RecordNotFound` XRPC error (brand-new account) is the
         * create-if-missing signal: returns an empty record with a `null`
         * CID so the caller writes without a swap.
         */
        private suspend fun fetchProfileRecord(
            repo: RepoService,
            selfDid: String,
        ): Pair<JsonObject, Cid?> =
            try {
                val response =
                    repo.getRecord(
                        GetRecordRequest(
                            collection = Nsid(PROFILE_NSID),
                            repo = AtIdentifier(selfDid),
                            rkey = RecordKey(PROFILE_RKEY),
                        ),
                    )
                response.value to response.cid
            } catch (error: XrpcError) {
                if (error.errorName == ERROR_RECORD_NOT_FOUND) {
                    // No profile record yet — start from an empty body and
                    // signal "no swap" via a null CID.
                    JsonObject(emptyMap()) to null
                } else {
                    throw error
                }
            }

        /**
         * Builds the record to write: a copy of [existing] with only the
         * managed keys overridden. Everything else (pinnedPost, labels,
         * createdAt, pronouns when not edited, unknown future keys) is preserved
         * byte-for-byte. On the create path `$type` is stamped so the
         * fresh record is a valid `app.bsky.actor.profile`.
         */
        private suspend fun buildMergedRecord(
            repo: RepoService,
            existing: JsonObject,
            isCreate: Boolean,
            displayName: String?,
            description: String?,
            avatar: ImageChange,
            banner: ImageChange,
            pronouns: String?,
        ): JsonObject {
            val merged = existing.toMutableMap()

            if (isCreate) {
                merged[KEY_TYPE] = JsonPrimitive(PROFILE_NSID)
            }

            mergeText(merged, KEY_DISPLAY_NAME, displayName)
            mergeText(merged, KEY_DESCRIPTION, description)
            mergeImage(merged, KEY_AVATAR, avatar, repo)
            mergeImage(merged, KEY_BANNER, banner, repo)
            // Null = not edited: the key stays as fetched. Otherwise blank removes it.
            if (pronouns != null) mergeText(merged, KEY_PRONOUNS, pronouns.trim())

            return JsonObject(merged)
        }

        /** Set [key] to a non-blank [value], else drop it from [record]. */
        private fun mergeText(
            record: MutableMap<String, JsonElement>,
            key: String,
            value: String?,
        ) {
            if (value.isNullOrBlank()) {
                record.remove(key)
            } else {
                record[key] = JsonPrimitive(value)
            }
        }

        /**
         * Applies one [ImageChange] to [key]:
         *  - [ImageChange.Unchanged] — leave the existing value (or
         *    absence) untouched; no upload.
         *  - [ImageChange.Removed] — drop the key.
         *  - [ImageChange.Replaced] — encode under the blob cap, upload,
         *    and write the returned [Blob] ref as the new value.
         */
        private suspend fun mergeImage(
            record: MutableMap<String, JsonElement>,
            key: String,
            change: ImageChange,
            repo: RepoService,
        ) {
            when (change) {
                ImageChange.Unchanged -> Unit
                ImageChange.Removed -> record.remove(key)
                is ImageChange.Replaced -> {
                    val blob = uploadImage(repo, change)
                    record[key] = blobJson.encodeToJsonElement(Blob.serializer(), blob)
                }
            }
        }

        /**
         * Encodes a replaced image under Bluesky's ~1 MB blob cap, uploads
         * it, and returns the resulting [Blob] ref. A failure here surfaces
         * as [ProfileUpdateError.BlobUploadFailed] so the upstream form
         * stays populated.
         */
        private suspend fun uploadImage(
            repo: RepoService,
            change: ImageChange.Replaced,
        ): Blob =
            try {
                val encoded = encoder.encodeForUpload(bytes = change.bytes, sourceMimeType = change.mimeType)
                repo
                    .uploadBlob(
                        input = encoded.bytes,
                        inputContentType = ContentType.parse(encoded.mimeType),
                    ).blob
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                // Deliberately not logged here: nothing about a user's image upload
                // (byte sizes, mime, blob ids) should reach logcat. The failure
                // still surfaces via updateProfile()'s top-level catch, which logs
                // only the error identity (`throwable.javaClass.name`).
                throw ProfileUpdateError.BlobUploadFailed(throwable)
            }

        private fun mapToProfileUpdateError(throwable: Throwable): ProfileUpdateError =
            when (throwable) {
                is ProfileUpdateError -> throwable
                is NoSessionException -> ProfileUpdateError.Unauthorized
                is XrpcError ->
                    if (throwable.errorName == ERROR_INVALID_SWAP) {
                        ProfileUpdateError.SwapConflict
                    } else {
                        ProfileUpdateError.WriteFailed(throwable)
                    }
                else -> ProfileUpdateError.WriteFailed(throwable)
            }

        private companion object {
            const val TAG = "ProfileRepository"

            /** `app.bsky.actor.getProfiles` accepts at most 25 actors per call. */
            const val GET_PROFILES_MAX = 25
            const val PROFILE_NSID = "app.bsky.actor.profile"
            const val PROFILE_RKEY = "self"

            const val KEY_TYPE = "\$type"
            const val KEY_DISPLAY_NAME = "displayName"
            const val KEY_DESCRIPTION = "description"
            const val KEY_AVATAR = "avatar"
            const val KEY_BANNER = "banner"
            const val KEY_PRONOUNS = "pronouns"
            const val KEY_LINKS = "links"

            const val LINK_NSID = "app.bsky.actor.link"
            const val KEY_URL = "url"
            const val KEY_TITLE = "title"
            const val KEY_ICON = "icon"
            const val KEY_CREATED_AT = "createdAt"

            // XRPC error names discriminated on the write path. getRecord
            // on a brand-new account returns RecordNotFound (→ create);
            // putRecord with a stale swapRecord CID returns InvalidSwap
            // (→ surfaced distinctly so we never silently overwrite a
            // concurrent edit).
            const val ERROR_RECORD_NOT_FOUND = "RecordNotFound"
            const val ERROR_INVALID_SWAP = "InvalidSwap"

            // Local Json used only to serialize an uploaded Blob into the
            // record's JsonObject. The SDK already serializes Blob this way
            // on its own records; we mirror its defaults (no pretty-print,
            // encodeDefaults so the `$type` discriminator is emitted).
            val blobJson =
                KotlinxJson {
                    encodeDefaults = true
                }
        }
    }
