package net.kikin.nubecita.core.drafts.internal

import io.github.kikin81.atproto.app.bsky.draft.Draft
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedExternal
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedImage
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedLocalRef
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedRecord
import io.github.kikin81.atproto.app.bsky.draft.DraftPost
import io.github.kikin81.atproto.app.bsky.draft.DraftView
import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import io.github.kikin81.atproto.runtime.Datetime
import io.github.kikin81.atproto.runtime.Tid
import io.github.kikin81.atproto.runtime.Uri
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

/**
 * Offline stand-in for the drafts endpoints. It behaves like the server where
 * that matters to the logic above it: newest first, and an update to an id it
 * doesn't have is swallowed without an error.
 *
 * Seeded with one draft of each kind the list has to show: a link, a quote, a
 * three-post thread (opens as a thread), images saved on another device, and a
 * 26-post draft, one over the thread limit, which is listed but can't be opened.
 */
@Singleton
internal class BenchFakeDraftRemote
    @Inject
    constructor(
        private val clock: Clock,
    ) : DraftRemote {
        private val mutex = Mutex()
        private var nextId = 0
        private val drafts = seed().toMutableList()

        override suspend fun list(
            cursor: String?,
            limit: Int,
        ): DraftRemotePage {
            // A further page takes as long as a request does. The list's
            // loading row is only laid out if the wait outlasts a frame, and
            // the endless load-more loop needed that row to appear and go.
            if (cursor != null) delay(NEXT_PAGE_DELAY)
            return mutex.withLock {
                val from = cursor?.toIntOrNull() ?: 0
                val to = minOf(from + limit, drafts.size)
                // Always a cursor, even past the end, where the page is empty:
                // the real server hands one back when there is nothing more,
                // and a list that trusts a non-null cursor pages forever.
                DraftRemotePage(drafts = drafts.subList(from.coerceAtMost(to), to).toList(), cursor = to.toString())
            }
        }

        override suspend fun create(draft: Draft): String =
            mutex.withLock {
                val id = "bench-draft-${++nextId}"
                drafts.add(0, view(id, draft, age = Duration.ZERO))
                id
            }

        override suspend fun update(
            id: String,
            draft: Draft,
        ) {
            mutex.withLock {
                val index = drafts.indexOfFirst { it.id.raw == id }
                if (index < 0) return@withLock
                drafts.removeAt(index)
                drafts.add(0, view(id, draft, age = Duration.ZERO))
            }
        }

        override suspend fun delete(id: String) {
            mutex.withLock { drafts.removeAll { it.id.raw == id } }
        }

        private companion object {
            val NEXT_PAGE_DELAY = 400.milliseconds

            // One more than a thread can hold (25).
            const val TOO_MANY_POSTS = 26
        }

        private fun seed(): List<DraftView> =
            listOf(
                view(
                    id = "bench-seed-link",
                    age = 2.hours,
                    draft =
                        Draft(
                            posts =
                                listOf(
                                    DraftPost(
                                        text = "Thinking about the fold transition animation, and whether the hinge angle should drive it directly.",
                                        embedExternals =
                                            listOf(DraftEmbedExternal(Uri("https://developer.android.com/develop/ui/compose/layouts/adaptive"))),
                                    ),
                                ),
                        ),
                ),
                view(
                    id = "bench-seed-quote",
                    age = 1.days,
                    draft =
                        Draft(
                            posts =
                                listOf(
                                    DraftPost(
                                        text = "Great write-up on scene strategies",
                                        embedRecords =
                                            listOf(
                                                DraftEmbedRecord(
                                                    StrongRef(
                                                        cid = Cid("bafyreibenchquote0000000000000000000000000000000"),
                                                        uri = AtUri("at://did:plc:lang00000000000000000002/app.bsky.feed.post/3klang0002"),
                                                    ),
                                                ),
                                            ),
                                    ),
                                ),
                        ),
                ),
                view(
                    id = "bench-seed-thread",
                    age = 5.days,
                    draft =
                        Draft(
                            posts =
                                listOf(
                                    DraftPost(text = "Notes from the conference, part 1"),
                                    DraftPost(text = "Part 2: the adaptive layouts talk"),
                                    DraftPost(text = "Part 3: performance"),
                                ),
                        ),
                ),
                view(
                    id = "bench-seed-other-device",
                    age = 17.days,
                    draft =
                        Draft(
                            deviceId = "bench-other-device",
                            deviceName = "Google Pixel 8",
                            posts =
                                listOf(
                                    DraftPost(
                                        text = "Trip photos",
                                        embedImages =
                                            listOf(
                                                DraftEmbedImage(alt = "Harbour at dusk", localRef = DraftEmbedLocalRef("IMG_0412.jpg")),
                                                DraftEmbedImage(localRef = DraftEmbedLocalRef("IMG_0413.jpg")),
                                            ),
                                    ),
                                ),
                        ),
                ),
                view(
                    id = "bench-seed-too-many",
                    age = 30.days,
                    draft = Draft(posts = (1..TOO_MANY_POSTS).map { DraftPost(text = "Post $it of $TOO_MANY_POSTS") }),
                ),
            )

        private fun view(
            id: String,
            draft: Draft,
            age: Duration,
        ): DraftView {
            val at = Datetime((clock.now() - age).toString())
            return DraftView(createdAt = at, draft = draft, id = Tid(id), updatedAt = at)
        }
    }
