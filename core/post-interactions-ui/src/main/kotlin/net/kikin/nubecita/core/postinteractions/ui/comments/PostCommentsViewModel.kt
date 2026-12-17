package net.kikin.nubecita.core.postinteractions.ui.comments

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.viewerIsGuest
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.posting.OutgoingPost
import net.kikin.nubecita.core.posting.OutgoingPostStatus
import net.kikin.nubecita.core.posting.OutgoingPostStore
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.postinteractions.mergeInteractionState
import net.kikin.nubecita.core.posts.PostThreadRepository
import net.kikin.nubecita.data.models.ThreadItem
import javax.inject.Inject

/**
 * Presenter / ViewModel for the post comments sheet.
 *
 * Responsibilities:
 * - Fetches thread replies via [PostThreadRepository.getPostThread].
 * - Projects replies into [CommentItemUi] and seeds [PostInteractionsCache].
 * - Reconciles SWR background fetches with optimistic user likes and current scroll state.
 * - Manages detents ([PostCommentsDetent.Hidden], [PostCommentsDetent.PartiallyExpanded], [PostCommentsDetent.Expanded]).
 */
@HiltViewModel
class PostCommentsViewModel
    @Inject
    constructor(
        private val postThreadRepository: PostThreadRepository,
        private val postInteractionsCache: PostInteractionsCache,
        private val outgoingPostStore: OutgoingPostStore,
        private val sessionStateProvider: SessionStateProvider,
    ) : MviViewModel<PostCommentsState, PostCommentsEvent, PostCommentsEffect>(PostCommentsState()) {
        private var loadJob: Job? = null

        init {
            // Reload the open thread once a reply the user sent to it lands, so
            // the new comment shows. Posts already sent when the sheet's VM starts
            // don't count as new.
            viewModelScope.launch {
                val seen =
                    outgoingPostStore.posts.value
                        .sentIds()
                        .toMutableSet()
                outgoingPostStore.posts.collect { posts ->
                    val newlySent = posts.filter { it.status is OutgoingPostStatus.Sent && it.localId !in seen }
                    seen += newlySent.map { it.localId }
                    val uri = uiState.value.postUri ?: return@collect
                    if (newlySent.any { it.replyToUri == uri }) {
                        setState { copy(isRefreshing = true) }
                        loadThread(uri, isInitial = false)
                    }
                }
            }

            // Collect interactions cache updates (e.g. from optimistic likes) and reconcile into current comments list
            viewModelScope.launch {
                postInteractionsCache.state.collect { interactionMap ->
                    setState {
                        if (comments.isEmpty()) {
                            this
                        } else {
                            val updated =
                                comments
                                    .map { comment ->
                                        val interaction = interactionMap[comment.id]
                                        if (interaction != null) {
                                            val updatedPost = comment.post.mergeInteractionState(interaction)
                                            comment.copy(
                                                post = updatedPost,
                                                isLiked = updatedPost.viewer.isLikedByViewer,
                                                likeCount = updatedPost.stats.likeCount.toLong(),
                                            )
                                        } else {
                                            comment
                                        }
                                    }.toImmutableList()
                            copy(
                                comments = updated,
                                status =
                                    if (status is PostCommentsStatus.Loaded) {
                                        PostCommentsStatus.Loaded(updated)
                                    } else {
                                        status
                                    },
                            )
                        }
                    }
                }
            }
        }

        override fun handleEvent(event: PostCommentsEvent) {
            when (event) {
                is PostCommentsEvent.OpenComments -> {
                    val currentUri = uiState.value.postUri
                    if (currentUri == event.postUri && uiState.value.comments.isNotEmpty()) {
                        // SWR revalidation: keep current comments visible, expand sheet, fetch fresh in background
                        setState {
                            copy(
                                detent = event.initialDetent,
                                isRefreshing = true,
                            )
                        }
                        loadThread(event.postUri, isInitial = false)
                    } else {
                        setState {
                            copy(
                                postUri = event.postUri,
                                detent = event.initialDetent,
                                status = PostCommentsStatus.Loading,
                                comments = persistentListOf(),
                                isRefreshing = false,
                            )
                        }
                        loadThread(event.postUri, isInitial = true)
                    }
                }

                PostCommentsEvent.DismissComments -> {
                    setState { copy(detent = PostCommentsDetent.Hidden) }
                }

                is PostCommentsEvent.SetDetent -> {
                    setState { copy(detent = event.detent) }
                }

                is PostCommentsEvent.LikeComment -> {
                    val comment = uiState.value.comments.find { it.id == event.commentId }
                    if (comment != null) {
                        if (sessionStateProvider.viewerIsGuest) {
                            sendEffect(PostCommentsEffect.RequireSignIn(PendingAction.Like(comment.id, comment.cid), SignInTrigger.Like))
                        } else {
                            viewModelScope.launch {
                                postInteractionsCache
                                    .toggleLike(comment.id, comment.cid)
                                    .onFailure { error ->
                                        sendEffect(
                                            PostCommentsEffect.ShowError(
                                                error.message ?: "Failed to like comment",
                                            ),
                                        )
                                    }
                            }
                        }
                    }
                }

                PostCommentsEvent.RetryLoad -> {
                    val uri = uiState.value.postUri
                    if (uri != null) {
                        setState {
                            copy(
                                status = PostCommentsStatus.Loading,
                                isRefreshing = false,
                            )
                        }
                        loadThread(uri, isInitial = true)
                    }
                }

                PostCommentsEvent.Refresh -> {
                    val uri = uiState.value.postUri
                    if (uri != null) {
                        setState { copy(isRefreshing = true) }
                        loadThread(uri, isInitial = false)
                    }
                }

                PostCommentsEvent.OpenComposer -> {
                    val uri = uiState.value.postUri
                    if (uri != null) {
                        // A guest's push is turned into sign-in by the push guard, which
                        // opens over the screen, so the sheet must close first.
                        sendEffect(PostCommentsEffect.NavigateToComposer(uri, closeSheet = sessionStateProvider.viewerIsGuest))
                    }
                }
            }
        }

        private fun loadThread(
            uri: String,
            isInitial: Boolean,
        ) {
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    postThreadRepository
                        .getPostThread(uri)
                        .onSuccess { items ->
                            val replies = items.filterIsInstance<ThreadItem.Reply>()
                            val commentItems = replies.map { it.toCommentItemUi() }

                            // Seed interactions cache with wire posts so like state is tracked
                            postInteractionsCache.seed(replies.map { it.post })

                            // Apply any existing optimistic interaction overrides from cache
                            val snapshot = postInteractionsCache.state.value
                            val reconciled =
                                commentItems
                                    .map { comment ->
                                        val interaction = snapshot[comment.id]
                                        if (interaction != null) {
                                            val updatedPost = comment.post.mergeInteractionState(interaction)
                                            comment.copy(
                                                post = updatedPost,
                                                isLiked = updatedPost.viewer.isLikedByViewer,
                                                likeCount = updatedPost.stats.likeCount.toLong(),
                                            )
                                        } else {
                                            comment
                                        }
                                    }.toImmutableList()

                            setState {
                                copy(
                                    comments = reconciled,
                                    status =
                                        if (reconciled.isEmpty()) {
                                            PostCommentsStatus.Empty
                                        } else {
                                            PostCommentsStatus.Loaded(reconciled)
                                        },
                                    isRefreshing = false,
                                )
                            }
                        }.onFailure { error ->
                            if (error is CancellationException) throw error
                            val hasExistingComments = uiState.value.comments.isNotEmpty()
                            setState {
                                if (hasExistingComments) {
                                    copy(isRefreshing = false)
                                } else {
                                    copy(
                                        status =
                                            PostCommentsStatus.Error(
                                                message = error.message ?: "Failed to load comments",
                                                cause = error,
                                            ),
                                        isRefreshing = false,
                                    )
                                }
                            }
                            if (hasExistingComments) {
                                sendEffect(
                                    PostCommentsEffect.ShowError(
                                        error.message ?: "Failed to refresh comments",
                                    ),
                                )
                            }
                        }
                }
        }
    }

private fun List<OutgoingPost>.sentIds(): List<String> = filter { it.status is OutgoingPostStatus.Sent }.map { it.localId }
