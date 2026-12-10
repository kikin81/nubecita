package net.kikin.nubecita.feature.chats.impl.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.mock.BenchFixtureSet
import net.kikin.nubecita.core.common.coroutines.IoDispatcher
import net.kikin.nubecita.feature.chats.impl.ChatHeader
import net.kikin.nubecita.feature.chats.impl.ConvoRowUi
import net.kikin.nubecita.feature.chats.impl.FollowState
import net.kikin.nubecita.feature.chats.impl.GroupMemberUi
import net.kikin.nubecita.feature.chats.impl.GroupPublicInfoUi
import net.kikin.nubecita.feature.chats.impl.GroupRole
import net.kikin.nubecita.feature.chats.impl.JoinLinkUi
import net.kikin.nubecita.feature.chats.impl.JoinResult
import net.kikin.nubecita.feature.chats.impl.JoinRule
import net.kikin.nubecita.feature.chats.impl.MessageSendStatus
import net.kikin.nubecita.feature.chats.impl.MessageUi
import net.kikin.nubecita.feature.chats.impl.RepliedMessageUi
import timber.log.Timber
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

@Singleton
internal class BenchFakeChatRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val sessionStateProvider: SessionStateProvider,
        @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
    ) : ChatRepository {
        private val initMutex = Mutex()
        private var isInitialized = false

        // Direct AND group fixtures; the sealed [ConvoRowUi] is patched via the
        // `withMuted` / `withUnread` / `withLastMessage` extensions (the sealed type
        // has no shared `copy`), matching the production cache patches.
        private val convosCache = ConcurrentHashMap<String, ConvoRowUi>()
        private val messagesCache = ConcurrentHashMap<String, List<MessageUi>>()
        private val didToConvoId = ConcurrentHashMap<String, String>()

        // Reactive published view of [convosCache], so the bench inbox updates
        // live on send just like production. null = not yet refreshed.
        private val convosFlow = MutableStateFlow<ImmutableList<ConvoRowUi>?>(null)

        private val requestConvosFlow =
            MutableStateFlow<ImmutableList<ConvoRowUi>?>(null)

        // Which convos in [convosCache] are pending requests. Requests stay in the
        // same cache rather than a separate one so getConvo/resolveConvo can still
        // open a request thread — the thread is where a request gets accepted.
        private val requestConvoIds = ConcurrentHashMap.newKeySet<String>()

        private fun sortedRows(ids: (String) -> Boolean): ImmutableList<ConvoRowUi> =
            convosCache.values
                .filter { ids(it.convoId) }
                .sortedWith(compareByDescending<ConvoRowUi> { it.sentAt }.thenBy { it.convoId })
                .toImmutableList()

        private fun publishConvos() {
            convosFlow.value = sortedRows { it !in requestConvoIds }
        }

        private fun publishRequestConvos() {
            requestConvosFlow.value = sortedRows { it in requestConvoIds }
        }

        private suspend fun ensureLoaded() =
            withContext(dispatcher) {
                if (isInitialized) return@withContext
                initMutex.withLock {
                    if (isInitialized) return@withLock
                    try {
                        // The marketing scenario has its own conversations; the
                        // set is fixed by the launch that first opens Chats.
                        val asset = if (BenchFixtureSet.current == BenchFixtureSet.Marketing) MARKETING_CHATS_ASSET_PATH else CHATS_ASSET_PATH
                        val stream = context.assets.open(asset)
                        val dto =
                            stream.use { input ->
                                @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
                                JSON.decodeFromStream(BenchConvoListDto.serializer(), input)
                            }
                        val viewerDid = currentViewerDid()
                        requestConvoIds.addAll(dto.convos.requestConvoIds())
                        dto.convos.forEach { convoDto ->
                            val convoItem = BenchChatsMapper.toConvoListItem(convoDto)
                            convosCache[convoDto.convoId] = convoItem
                            // Only direct convos are reachable by peer DID (groups open
                            // by convoId from the list), so map by DID for direct only.
                            if (convoDto.kind == "direct" && convoDto.otherUserDid.isNotEmpty()) {
                                didToConvoId[convoDto.otherUserDid] = convoDto.convoId
                            }

                            val msgUis = convoDto.messages.map { BenchChatsMapper.toMessage(it, viewerDid) }
                            messagesCache[convoDto.convoId] = msgUis
                        }
                        // Only mark initialized after a successful load so a
                        // failed parse (e.g. fixture not yet packaged) retries
                        // on the next call rather than pinning an empty cache —
                        // mirrors BenchFakeFeedRepository's cache-on-success shape.
                        isInitialized = true
                    } catch (e: FileNotFoundException) {
                        Timber.tag(TAG).e(e, "chats.json asset not found")
                    } catch (e: Exception) {
                        Timber.tag(TAG).e(e, "Failed to load bench chats")
                    }
                }
            }

        override fun observeConvos(): StateFlow<ImmutableList<ConvoRowUi>?> = convosFlow.asStateFlow()

        override fun observeRequestConvos(): StateFlow<ImmutableList<ConvoRowUi>?> = requestConvosFlow.asStateFlow()

        override suspend fun refreshRequestConvos(): Result<Unit> {
            ensureLoaded()
            publishRequestConvos()
            return Result.success(Unit)
        }

        override suspend fun leaveConvo(convoId: String): Result<Unit> {
            convosCache.remove(convoId)
            // Leaving is also how a request is declined. A row lives in exactly one
            // of the two published flows, so republish only the one it was in.
            val wasRequest = requestConvoIds.remove(convoId)
            if (wasRequest) {
                if (requestConvosFlow.value != null) publishRequestConvos()
            } else {
                if (convosFlow.value != null) publishConvos()
            }
            return Result.success(Unit)
        }

        /**
         * Moves a pending request into the accepted segment, mirroring what
         * production's `acceptConvo` cache patch does. Accepting an unknown or
         * already-accepted convo is a no-op success — production treats an absent
         * `rev` in the response the same way.
         */
        override suspend fun acceptConvo(convoId: String): Result<Unit> {
            if (!requestConvoIds.remove(convoId)) return Result.success(Unit)
            if (convosFlow.value != null) publishConvos()
            if (requestConvosFlow.value != null) publishRequestConvos()
            return Result.success(Unit)
        }

        override suspend fun setMuted(
            convoId: String,
            muted: Boolean,
        ): Result<Unit> {
            convosCache[convoId]?.let { convosCache[convoId] = it.withMuted(muted) }
            if (convosFlow.value != null) publishConvos()
            return Result.success(Unit)
        }

        override suspend fun refreshConvos(): Result<Unit> {
            ensureLoaded()
            publishConvos()
            return Result.success(Unit)
        }

        override suspend fun resolveConvo(otherUserDid: String): Result<ConvoResolution> {
            ensureLoaded()
            val convoId = didToConvoId[otherUserDid]
            if (convoId != null) {
                // Only direct convos are reachable by peer DID; a group never maps here.
                val convo = convosCache[convoId] as? ConvoRowUi.Direct
                if (convo != null) {
                    return Result.success(
                        ConvoResolution(
                            convoId = convo.convoId,
                            otherUserHandle = convo.otherUserHandle,
                            otherUserDisplayName = convo.displayName,
                            otherUserAvatarUrl = convo.avatarUrl,
                        ),
                    )
                }
            }

            // Fallback for unmapped users
            val handle = "${otherUserDid.takeLast(6)}.bsky.social"
            val newConvoId = "convo_dyn_$otherUserDid"
            val resolution =
                ConvoResolution(
                    convoId = newConvoId,
                    otherUserHandle = handle,
                    otherUserDisplayName = "User ${otherUserDid.takeLast(4)}",
                    otherUserAvatarUrl = null,
                )

            val newConvo =
                ConvoRowUi.Direct(
                    convoId = newConvoId,
                    otherUserDid = otherUserDid,
                    otherUserHandle = handle,
                    displayName = resolution.otherUserDisplayName,
                    avatarUrl = null,
                    lastMessageSnippet = null,
                    lastMessageFromViewer = false,
                    lastMessageIsAttachment = false,
                    sentAt = null,
                )
            convosCache[newConvoId] = newConvo
            didToConvoId[otherUserDid] = newConvoId
            messagesCache[newConvoId] = emptyList()

            return Result.success(resolution)
        }

        override suspend fun getConvo(convoId: String): Result<ChatConvo> {
            ensureLoaded()
            // Unknown convoId → a real failure (surfaces the thread's InitialError),
            // not a blank dummy header. Mirrors production's error routing.
            val header =
                when (val convo = convosCache[convoId]) {
                    is ConvoRowUi.Group ->
                        ChatHeader.Group(name = convo.name, members = convo.members)
                    is ConvoRowUi.Direct ->
                        ChatHeader.Direct(
                            did = convo.otherUserDid,
                            handle = convo.otherUserHandle,
                            displayName = convo.displayName,
                            avatarUrl = convo.avatarUrl,
                        )
                    null ->
                        return Result.failure(NoSuchElementException("Unknown convoId: $convoId"))
                }
            // A pending request is not postable and drives the thread's accept
            // surface — without this the bench build would render a composer for a
            // request and the flow would be untestable off-device.
            val isRequest = convoId in requestConvoIds
            return Result.success(
                ChatConvo(
                    convoId = convoId,
                    header = header,
                    canPost = !isRequest,
                    isRequest = isRequest,
                ),
            )
        }

        // Bench fixtures embed every sender in the convo, so no out-of-roster
        // hydration is ever needed — return empty so the VM keeps its seeded profiles.
        override suspend fun getProfiles(dids: List<String>): Result<List<net.kikin.nubecita.data.models.AuthorUi>> = Result.success(emptyList())

        override suspend fun getMessages(
            convoId: String,
            cursor: String?,
            limit: Int,
        ): Result<MessagePage> {
            ensureLoaded()
            val msgs = messagesCache[convoId] ?: emptyList()
            return Result.success(
                MessagePage(
                    messages = msgs.toImmutableList(),
                    nextCursor = null,
                ),
            )
        }

        override suspend fun sendMessage(
            convoId: String,
            text: String,
            replyToMessageId: String?,
        ): Result<MessageUi> {
            ensureLoaded()
            val viewerDid = currentViewerDid()
            val now = Clock.System.now()
            val currentMsgs = messagesCache[convoId] ?: emptyList()
            // Build the reply preview from the target already in the cache so a bench
            // reply renders its quote card immediately (mirrors the real send path).
            val replyTo =
                replyToMessageId?.let { id ->
                    currentMsgs.firstOrNull { it.id == id }?.let { target ->
                        RepliedMessageUi(
                            id = target.id,
                            senderDid = target.senderDid,
                            text = target.text,
                            isDeleted = target.isDeleted,
                            isFromViewer = target.isOutgoing,
                        )
                    }
                }
            val newMsg =
                MessageUi(
                    id = "msg_${now.toEpochMilliseconds()}",
                    senderDid = viewerDid,
                    isOutgoing = true,
                    text = text,
                    isDeleted = false,
                    sentAt = now,
                    embed = null,
                    sendStatus = MessageSendStatus.Sent,
                    replyTo = replyTo,
                )

            messagesCache[convoId] = listOf(newMsg) + currentMsgs

            val convo = convosCache[convoId]
            if (convo != null) {
                convosCache[convoId] =
                    convo.withLastMessage(
                        snippet = text,
                        fromViewer = true,
                        isAttachment = false,
                        sentAt = now,
                    )
                // Republish so an open inbox reflects the send live (only when the
                // list has been refreshed at least once — convosFlow is non-null).
                if (convosFlow.value != null) publishConvos()
            }

            return Result.success(newMsg)
        }

        override suspend fun markConvoRead(convoId: String): Result<Unit> {
            ensureLoaded()
            val convo = convosCache[convoId]
            if (convo != null && convo.unreadCount != 0) {
                convosCache[convoId] = convo.withUnread(0)
                if (convosFlow.value != null) publishConvos()
            }
            return Result.success(Unit)
        }

        // Bench has no real reactions backend; the toggle just no-ops visually. Echo
        // a minimal outgoing Sent message keyed by id so the VM's reconcile is benign.
        override suspend fun addReaction(
            convoId: String,
            messageId: String,
            emoji: String,
        ): Result<MessageUi> = Result.success(benchReactionEcho(messageId))

        override suspend fun removeReaction(
            convoId: String,
            messageId: String,
            emoji: String,
        ): Result<MessageUi> = Result.success(benchReactionEcho(messageId))

        private fun benchReactionEcho(messageId: String): MessageUi =
            MessageUi(
                id = messageId,
                senderDid = currentViewerDid(),
                isOutgoing = true,
                text = "",
                isDeleted = false,
                sentAt = Clock.System.now(),
            )

        // Bench has no firehose/log fixture and never registers the poll worker;
        // the inbox is fully served by the chats.json convo cache. Empty page.
        override suspend fun getLog(cursor: String?): Result<ChatLogPage> = Result.success(ChatLogPage())

        // Roster for the bench group-details screen: the signed-in viewer as owner
        // (so the owner-only Add / Remove affordances render for manual capture),
        // followed by the convo's facepile members as standard, removable members.
        override suspend fun getConvoMembers(
            convoId: String,
            cursor: String?,
        ): Result<MemberPage> {
            ensureLoaded()
            val viewerDid = currentViewerDid()
            val group = convosCache[convoId] as? ConvoRowUi.Group ?: return Result.success(MemberPage())
            val viewer =
                GroupMemberUi(
                    did = viewerDid,
                    handle = "you.bsky.social",
                    displayName = "You",
                    avatarUrl = null,
                    role = GroupRole.Owner,
                    addedByName = null,
                    isViewer = true,
                    followState = FollowState.NotFollowing,
                    followUri = null,
                )
            val others =
                group.members
                    .filter { it.did != viewerDid }
                    .map { author ->
                        GroupMemberUi(
                            did = author.did,
                            handle = author.handle,
                            displayName = author.displayName,
                            avatarUrl = author.avatarUrl,
                            role = GroupRole.Member,
                            addedByName = null,
                            isViewer = false,
                            followState = FollowState.NotFollowing,
                            followUri = null,
                        )
                    }
            return Result.success(MemberPage(members = (listOf(viewer) + others).toImmutableList(), cursor = null))
        }

        // Bench seeds no member fixtures yet; member management is a no-op success.
        override suspend fun createGroup(
            name: String,
            dids: List<String>,
        ): Result<String> = Result.success("bench:new-group")

        override suspend fun addMembers(
            convoId: String,
            dids: List<String>,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun removeMembers(
            convoId: String,
            dids: List<String>,
        ): Result<Unit> = Result.success(Unit)

        // Bench seeds no join-request fixtures; the join-requests screen renders its
        // empty state and approve/reject are no-op successes.
        override suspend fun getJoinRequests(
            convoId: String,
            cursor: String?,
        ): Result<JoinRequestPage> = Result.success(JoinRequestPage())

        override suspend fun approveJoinRequest(
            convoId: String,
            did: String,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun rejectJoinRequest(
            convoId: String,
            did: String,
        ): Result<Unit> = Result.success(Unit)

        // Bench has no join-link fixtures; link management is a no-op success.
        override suspend fun getJoinLink(convoId: String): Result<JoinLinkUi?> = Result.success(null)

        override suspend fun createJoinLink(
            convoId: String,
            joinRule: JoinRule,
            requireApproval: Boolean,
        ): Result<JoinLinkUi> = Result.success(STUB_JOIN_LINK)

        override suspend fun editJoinLink(
            convoId: String,
            joinRule: JoinRule?,
            requireApproval: Boolean?,
        ): Result<JoinLinkUi> = Result.success(STUB_JOIN_LINK)

        override suspend fun enableJoinLink(convoId: String): Result<JoinLinkUi> = Result.success(STUB_JOIN_LINK)

        override suspend fun disableJoinLink(convoId: String): Result<JoinLinkUi> = Result.success(STUB_JOIN_LINK)

        // Bench has no joiner fixtures; group-public-info and requestJoin are no-op successes.
        override suspend fun getJoinLinkPreview(code: String): Result<GroupPublicInfoUi> = Result.success(STUB_GROUP_PUBLIC_INFO)

        override suspend fun requestJoin(code: String): Result<JoinResult> = Result.success(JoinResult.Pending)

        private fun currentViewerDid(): String {
            val signedIn =
                sessionStateProvider.state.value as? SessionState.SignedIn
                    ?: throw NoSessionException()
            return signedIn.did
        }

        private companion object {
            private const val TAG = "BenchFakeChatRepository"
            private const val CHATS_ASSET_PATH = "chats.json"
            private const val MARKETING_CHATS_ASSET_PATH = "chats-marketing.json"

            private val JSON =
                Json {
                    ignoreUnknownKeys = true
                    coerceInputValues = true
                }

            // Duplicated per source set — source-set isolation prevents sharing the JVM test fixture.
            private val STUB_JOIN_LINK =
                JoinLinkUi(
                    code = "stub",
                    url = "https://nubecita.app/group/join/stub",
                    enabled = true,
                    joinRule = JoinRule.Anyone,
                    requireApproval = true,
                    createdAt = Instant.parse("2026-05-13T12:00:00Z"),
                )

            // Duplicated per source set — source-set isolation prevents sharing the JVM test fixture.
            private val STUB_GROUP_PUBLIC_INFO =
                GroupPublicInfoUi("Group", 1, null, "stub.bsky.social", null, false)
        }
    }
