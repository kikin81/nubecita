package net.kikin.nubecita.feature.videoplayer.impl

import androidx.lifecycle.ViewModelStore
import androidx.media3.common.PlaybackException
import app.cash.turbine.Event
import app.cash.turbine.test
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.kikin.nubecita.core.analytics.NoOpAnalyticsClient
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.input.MediaKeyAction
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.postinteractions.PostInteractionState
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.postinteractions.sharing.toShareIntent
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.preferences.CurvedScreenPreference
import net.kikin.nubecita.core.video.PlaybackMode
import net.kikin.nubecita.core.video.SharedVideoPlayer
import net.kikin.nubecita.core.video.VideoWindows
import net.kikin.nubecita.core.video.WindowPlayback
import net.kikin.nubecita.core.videofeed.VideoFeedPage
import net.kikin.nubecita.core.videofeed.VideoFeedSource
import net.kikin.nubecita.core.videofeed.VideoFeedSourceFactory
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.ContentWarningCategory
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.MediaContentWarning
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.feature.videoplayer.api.VideoPlayerRoute
import net.kikin.nubecita.feature.videoplayer.api.VideoQueue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class VideoPlayerViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val postRepository = mockk<PostRepository>()
    private val postInteractionsCache = FakePostInteractionsCache()
    private val session =
        object : SessionStateProvider {
            override val state = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "me.test", did = "did:plc:me"))

            override suspend fun refresh() = Unit
        }

    private val videoSources by lazy { FakeVideoSources(byAuthor = listOf(videoPost(OTHER_URI))) }
    private val curvedScreen = FakeCurvedScreenPreference()

    private lateinit var isPlayingFlow: MutableStateFlow<Boolean>
    private lateinit var positionMsFlow: MutableStateFlow<Long>
    private lateinit var durationMsFlow: MutableStateFlow<Long>
    private lateinit var playbackErrorFlow: MutableStateFlow<PlaybackException?>
    private lateinit var boundPlaylistUrlFlow: MutableStateFlow<String?>
    private lateinit var videoAspectRatioFlow: MutableStateFlow<Float?>
    private lateinit var hasRenderedFrameFlow: MutableStateFlow<Boolean>
    private lateinit var isEndedFlow: MutableStateFlow<Boolean>
    private lateinit var holder: SharedVideoPlayer
    private val windows = VideoWindows()
    private val thisWindow = WindowPlayback(windows)
    private val otherWindow = WindowPlayback(windows)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        isPlayingFlow = MutableStateFlow(false)
        positionMsFlow = MutableStateFlow(0L)
        durationMsFlow = MutableStateFlow(0L)
        playbackErrorFlow = MutableStateFlow<PlaybackException?>(null)
        boundPlaylistUrlFlow = MutableStateFlow<String?>(null)
        videoAspectRatioFlow = MutableStateFlow<Float?>(null)
        hasRenderedFrameFlow = MutableStateFlow(false)
        isEndedFlow = MutableStateFlow(false)

        holder = mockk(relaxed = true)
        every { holder.isPlaying } returns isPlayingFlow.asStateFlow()
        every { holder.positionMs } returns positionMsFlow.asStateFlow()
        every { holder.durationMs } returns durationMsFlow.asStateFlow()
        every { holder.playbackError } returns playbackErrorFlow.asStateFlow()
        every { holder.boundPlaylistUrl } returns boundPlaylistUrlFlow.asStateFlow()
        every { holder.videoAspectRatio } returns videoAspectRatioFlow.asStateFlow()
        every { holder.hasRenderedFrame } returns hasRenderedFrameFlow.asStateFlow()
        every { holder.isEnded } returns isEndedFlow.asStateFlow()
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun init_resolveSucceeds_bindsPlayerSetModeFullscreen_andEntersReady() =
        runTest {
            stubVideo(
                playlistUrl = "https://video.cdn/hls/a.m3u8",
                posterUrl = "https://video.cdn/poster/a.jpg",
            )

            val vm = newVm()
            runCurrent()

            verify { holder.bind("https://video.cdn/hls/a.m3u8", "https://video.cdn/poster/a.jpg") }
            verify { holder.setMode(PlaybackMode.Fullscreen) }
            verify { holder.attachSurface() }
            verify { holder.play() }
            assertEquals(VideoPlayerLoadStatus.Ready, vm.uiState.value.loadStatus)
        }

    @Test
    fun init_resolveSucceeds_holderAlreadyBoundToSameUrl_skipsRebind() =
        runTest {
            // Instance-transfer payoff: holder already has the right URL set BEFORE VM creation.
            boundPlaylistUrlFlow.value = "https://video.cdn/hls/a.m3u8"
            stubVideo(playlistUrl = "https://video.cdn/hls/a.m3u8")

            newVm()
            runCurrent()

            verify(exactly = 0) { holder.bind(any(), any()) }
            verify { holder.setMode(PlaybackMode.Fullscreen) }
            verify { holder.attachSurface() }
            verify { holder.play() }
        }

    // ---------- several app windows ----------

    @Test
    fun anotherWindowPlaysAVideo_thisOneStopsAtItsPlace() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            isPlayingFlow.value = true
            positionMsFlow.value = 42_000L
            runCurrent()

            otherWindow.take(mockk(relaxed = true))
            // The other window's video, from its start.
            positionMsFlow.value = 0L
            runCurrent()

            val state = vm.uiState.value
            assertEquals(false, state.hasPlayer)
            assertEquals(false, state.isPlaying)
            assertEquals(42_000L, state.positionMs)
            assertTrue(state.chromeVisible)
            verify(exactly = 1) { holder.detachSurface() }
        }

    @Test
    fun play_afterAnotherWindowTookThePlayer_goesOnFromTheSamePlace() =
        runTest {
            stubVideo(playlistUrl = "https://video.cdn/hls/a.m3u8")
            val vm = newVm()
            runCurrent()
            vm.handleEvent(VideoPlayerEvent.MuteClicked)
            positionMsFlow.value = 42_000L
            runCurrent()
            otherWindow.take(mockk(relaxed = true))
            boundPlaylistUrlFlow.value = "https://video.cdn/hls/b.m3u8"
            runCurrent()
            clearMocks(holder, answers = false, recordedCalls = true)

            vm.handleEvent(VideoPlayerEvent.PlayPauseClicked)
            runCurrent()

            verifyOrder {
                holder.bind("https://video.cdn/hls/a.m3u8", any())
                holder.setMode(PlaybackMode.Fullscreen)
                holder.setMuted(true)
                holder.attachSurface()
                holder.play()
                holder.seekTo(42_000L)
            }
            assertTrue(vm.uiState.value.hasPlayer)
            assertTrue(thisWindow.hasPlayerNow)
        }

    @Test
    fun controls_whileAnotherWindowHasThePlayer_leaveItsVideoAlone() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            durationMsFlow.value = 60_000L
            positionMsFlow.value = 20_000L
            runCurrent()
            otherWindow.take(mockk(relaxed = true))
            runCurrent()
            clearMocks(holder, answers = false, recordedCalls = true)

            vm.handleEvent(VideoPlayerEvent.SeekTo(30_000L))
            vm.handleEvent(VideoPlayerEvent.MuteClicked)
            vm.handleEvent(VideoPlayerEvent.MediaKey(MediaKeyAction.Pause))
            runCurrent()

            assertEquals(30_000L, vm.uiState.value.positionMs)
            assertTrue(vm.uiState.value.isMuted)
            verify(exactly = 0) { holder.seekTo(any()) }
            verify(exactly = 0) { holder.toggleMute() }
            verify(exactly = 0) { holder.pause() }
        }

    @Test
    fun closing_afterAnotherWindowTookThePlayer_leavesItsVideoPlaying() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            otherWindow.take(mockk(relaxed = true))
            runCurrent()
            clearMocks(holder, answers = false, recordedCalls = true)

            ViewModelStore().apply { put("vm", vm) }.clear()

            verify(exactly = 0) { holder.setMode(any()) }
            verify(exactly = 0) { holder.detachSurface() }
            assertTrue(otherWindow.hasPlayerNow)
        }

    @Test
    fun closing_givesThePlayerBackToTheFeeds() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()

            ViewModelStore().apply { put("vm", vm) }.clear()

            verify { holder.setMode(PlaybackMode.FeedPreview) }
            verify(exactly = 1) { holder.detachSurface() }
            assertEquals(false, thisWindow.hasPlayerNow)
        }

    @Test
    fun init_resolveFailsWithIOException_entersErrorNetwork() =
        runTest {
            stubFailure(IOException("disconnected"))

            val vm = newVm()
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is VideoPlayerLoadStatus.Error)
            assertEquals(VideoPlayerError.Network, (status as VideoPlayerLoadStatus.Error).error)
        }

    @Test
    fun init_postWithoutVideoEmbed_entersError_andDoesNotBind() =
        runTest {
            // getPost succeeds but the post isn't a video post — a non-video
            // URI was routed here. The VM must error out, never bind/play.
            coEvery { postRepository.getPost(AT_URI) } returns
                Result.success(postUi(embed = EmbedUi.Empty))

            val vm = newVm()
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is VideoPlayerLoadStatus.Error)
            assertTrue((status as VideoPlayerLoadStatus.Error).error is VideoPlayerError.Unknown)
            verify(exactly = 0) { holder.bind(any(), any()) }
            verify(exactly = 0) { holder.attachSurface() }
        }

    @Test
    fun init_quotePostWithVideo_bindsTheVideo() =
        runTest {
            // A quote-post carrying a video maps to RecordWithMedia, whose
            // video sits in the `media` slot. The video is genuinely there, so
            // the player MUST bind it — regression for nubecita-o91i, where a
            // flat `as? EmbedUi.Video` cast returned null and surfaced
            // "Something went wrong" for every video in a quote-post.
            coEvery { postRepository.getPost(AT_URI) } returns
                Result.success(
                    postUi(
                        embed =
                            EmbedUi.RecordWithMedia(
                                record =
                                    EmbedUi.RecordUnavailable(
                                        reason = EmbedUi.RecordUnavailable.Reason.NotFound,
                                    ),
                                media =
                                    EmbedUi.Video(
                                        posterUrl = "https://cdn/poster.jpg",
                                        playlistUrl = QUOTED_PLAYLIST_URL,
                                        aspectRatio = 16f / 9f,
                                        durationSeconds = 30,
                                        altText = null,
                                    ),
                            ),
                    ),
                )

            val vm = newVm()
            runCurrent()

            assertEquals(VideoPlayerLoadStatus.Ready, vm.uiState.value.loadStatus)
            verify(exactly = 1) { holder.bind(QUOTED_PLAYLIST_URL, "https://cdn/poster.jpg") }
        }

    @Test
    fun init_quotePostWithNonVideoMedia_entersError_andDoesNotBind() =
        runTest {
            // RecordWithMedia whose media slot holds IMAGES, not video. There
            // is no video to play, so this must still error — unwrapping the
            // media slot must not turn every quote-post into a video post.
            coEvery { postRepository.getPost(AT_URI) } returns
                Result.success(
                    postUi(
                        embed =
                            EmbedUi.RecordWithMedia(
                                record =
                                    EmbedUi.RecordUnavailable(
                                        reason = EmbedUi.RecordUnavailable.Reason.NotFound,
                                    ),
                                media = EmbedUi.Images(items = persistentListOf()),
                            ),
                    ),
                )

            val vm = newVm()
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is VideoPlayerLoadStatus.Error)
            assertTrue((status as VideoPlayerLoadStatus.Error).error is VideoPlayerError.Unknown)
            verify(exactly = 0) { holder.bind(any(), any()) }
        }

    @Test
    fun init_resolveCancelled_staysLoading_andDoesNotPaintAnError() =
        runTest {
            // DefaultPostRepository.getPost wraps its body in runCatching
            // without rethrowing, so navigating away mid-resolve surfaces as
            // Result.failure(CancellationException). That is not a failure and
            // must not paint "Something went wrong" (nor emit a WARN, which
            // CrashlyticsTree would turn into a false-positive breadcrumb).
            coEvery { postRepository.getPost(AT_URI) } returns
                Result.failure(CancellationException("navigated away"))

            val vm = newVm()
            runCurrent()

            assertEquals(VideoPlayerLoadStatus.Resolving, vm.uiState.value.loadStatus)
            verify(exactly = 0) { holder.bind(any(), any()) }
        }

    @Test
    fun init_resolveSuccess_populatesAuthorStatsViewerIntoState() =
        runTest {
            stubVideo(
                author = AUTHOR,
                stats = PostStatsUi(replyCount = 42, repostCount = 128, likeCount = 2400),
                viewer = ViewerStateUi(isLikedByViewer = true, likeUri = "at://did:plc:abc/app.bsky.feed.like/1"),
            )

            val vm = newVm()
            runCurrent()

            assertEquals(AUTHOR, vm.uiState.value.author)
            assertEquals(PostStatsUi(replyCount = 42, repostCount = 128, likeCount = 2400), vm.uiState.value.stats)
            assertEquals(
                ViewerStateUi(isLikedByViewer = true, likeUri = "at://did:plc:abc/app.bsky.feed.like/1"),
                vm.uiState.value.viewer,
            )
        }

    @Test
    fun retryClicked_afterError_reResolvesAndBinds() =
        runTest {
            stubFailure(IOException("disconnected"))
            val vm = newVm()
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is VideoPlayerLoadStatus.Error)

            // Swap stub to success.
            stubVideo(playlistUrl = "https://video.cdn/hls/a.m3u8")

            vm.handleEvent(VideoPlayerEvent.RetryClicked)
            runCurrent()

            verify { holder.clearPlaybackError() }
            assertEquals(VideoPlayerLoadStatus.Ready, vm.uiState.value.loadStatus)
        }

    @Test
    fun retryClicked_doesNotDoubleAttachSurface() =
        runTest {
            // First success: attach happens once.
            stubVideo()
            val vm = newVm()
            runCurrent()
            verify(exactly = 1) { holder.attachSurface() }

            // Trigger another successful resolve via Retry — the success
            // branch must NOT call attachSurface again, otherwise the
            // holder refcount drifts and the idle-release timer never
            // fires after onCleared.
            vm.handleEvent(VideoPlayerEvent.RetryClicked)
            runCurrent()

            verify(exactly = 1) { holder.attachSurface() }
        }

    @Test
    fun retryClicked_afterPlaybackError_callsPrepareCurrentWhenAlreadyBound() =
        runTest {
            // Initial bind + Ready.
            stubVideo()
            boundPlaylistUrlFlow.value = "https://video.cdn/hls/a.m3u8"
            val vm = newVm()
            runCurrent()
            assertEquals(VideoPlayerLoadStatus.Ready, vm.uiState.value.loadStatus)

            // Simulate the holder surfacing a playback error.
            val pe = mockk<PlaybackException>(relaxed = true)
            val errorCodeField = PlaybackException::class.java.getField("errorCode")
            errorCodeField.isAccessible = true
            errorCodeField.set(pe, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
            playbackErrorFlow.value = pe
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is VideoPlayerLoadStatus.Error)

            // Retry: holder is already bound to the same URL, so the VM
            // must ask the player to re-prepare instead of skipping the
            // bind silently.
            vm.handleEvent(VideoPlayerEvent.RetryClicked)
            runCurrent()

            verify { holder.clearPlaybackError() }
            verify { holder.prepareCurrent() }
        }

    @Test
    fun decodedVideoAspectRatio_overridesLexiconHint() =
        runTest {
            // Resolver hands back a 16:9 lexicon hint (the FeedMapping
            // fallback when app.bsky.embed.video#view.aspectRatio is
            // absent).
            stubVideo(aspectRatio = 16f / 9f)
            val vm = newVm()
            runCurrent()
            assertEquals(16f / 9f, vm.uiState.value.aspectRatio)

            // ExoPlayer decodes the first frame and reports the real
            // dimensions (e.g. 9:16 portrait shot). The VM must replace
            // the lexicon hint with the measured value.
            videoAspectRatioFlow.value = 9f / 16f
            runCurrent()
            assertEquals(9f / 16f, vm.uiState.value.aspectRatio)
        }

    @Test
    fun init_resolveSuccess_propagatesAltTextIntoState() =
        runTest {
            stubVideo(
                posterUrl = "https://video.cdn/poster/a.jpg",
                altText = "Two cats wrestling on a couch",
            )

            val vm = newVm()
            runCurrent()

            assertEquals("Two cats wrestling on a couch", vm.uiState.value.altText)
        }

    @Test
    fun init_resolveFails_doesNotArmChromeAutoHide() =
        runTest {
            stubFailure(IOException("disconnected"))
            val vm = newVm()
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is VideoPlayerLoadStatus.Error)
            assertEquals(true, vm.uiState.value.chromeVisible)

            // No Ready state has been reached, so the auto-hide timer must
            // not have armed during init — chrome stays visible even past
            // the 3s mark, otherwise the retry button would vanish before
            // the user could tap it.
            advanceTimeBy(5_000L)
            runCurrent()
            assertEquals(true, vm.uiState.value.chromeVisible)
        }

    @Test
    fun playPauseClicked_whenPlaying_callsPauseAndResetsAutoHide() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            isPlayingFlow.value = true
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.PlayPauseClicked)
            runCurrent()

            verify { holder.pause() }
            assertEquals(true, vm.uiState.value.chromeVisible)
        }

    @Test
    fun playPauseClicked_whenPaused_callsPlay() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            isPlayingFlow.value = false
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.PlayPauseClicked)
            runCurrent()

            // play() was called once on init and once now — verify at least 2.
            verify(atLeast = 2) { holder.play() }
        }

    @Test
    fun seekTo_callsHolderSeekTo_andResetsAutoHide() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.SeekTo(positionMs = 12_345L))
            runCurrent()

            verify { holder.seekTo(12_345L) }
            assertEquals(true, vm.uiState.value.chromeVisible)
        }

    @Test
    fun skipForward_advances10s_andResetsAutoHide() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            positionMsFlow.value = 60_000L
            durationMsFlow.value = 200_000L
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.SkipForward)
            runCurrent()

            verify { holder.seekTo(70_000L) }
            assertEquals(true, vm.uiState.value.chromeVisible)
        }

    @Test
    fun skipForward_clampsAtDuration() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            positionMsFlow.value = 195_000L
            durationMsFlow.value = 200_000L
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.SkipForward)
            runCurrent()

            verify { holder.seekTo(200_000L) }
        }

    @Test
    fun skipBack_rewinds10s() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            positionMsFlow.value = 60_000L
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.SkipBack)
            runCurrent()

            verify { holder.seekTo(50_000L) }
        }

    @Test
    fun skipBack_clampsAtZero() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            positionMsFlow.value = 5_000L
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.SkipBack)
            runCurrent()

            verify { holder.seekTo(0L) }
        }

    @Test
    fun clipEnds_showsTheControls_andKeepsThemUp() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            isPlayingFlow.value = true
            vm.handleEvent(VideoPlayerEvent.ToggleChrome) // hidden while it plays
            runCurrent()
            assertEquals(false, vm.uiState.value.chromeVisible)

            isPlayingFlow.value = false
            isEndedFlow.value = true
            runCurrent()
            assertEquals(true, vm.uiState.value.hasEnded)
            assertEquals(true, vm.uiState.value.chromeVisible)

            // No fade while the clip is over, even after a tap restarted it.
            vm.handleEvent(VideoPlayerEvent.SkipBack)
            isEndedFlow.value = true
            advanceTimeBy(5_000L)
            runCurrent()
            assertEquals(true, vm.uiState.value.chromeVisible)
        }

    @Test
    fun replay_afterTheEnd_playsAgain_andTheControlsFadeOnceItPlays() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            isEndedFlow.value = true
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.PlayPauseClicked)
            verify(atLeast = 2) { holder.play() } // once on Ready, once for Replay
            isEndedFlow.value = false
            isPlayingFlow.value = true
            runCurrent()
            assertEquals(false, vm.uiState.value.hasEnded)

            vm.handleEvent(VideoPlayerEvent.PlayPauseClicked) // pause...
            isPlayingFlow.value = false
            vm.handleEvent(VideoPlayerEvent.PlayPauseClicked) // ...and play, arming the fade
            isPlayingFlow.value = true
            advanceTimeBy(5_000L)
            runCurrent()
            assertEquals(false, vm.uiState.value.chromeVisible)
        }

    @Test
    fun mediaKeyToggle_whenPlaying_pausesLikeThePauseButton_andShowsChrome() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            isPlayingFlow.value = true
            vm.handleEvent(VideoPlayerEvent.ToggleChrome) // hide the controls
            runCurrent()
            assertEquals(false, vm.uiState.value.chromeVisible)

            vm.handleEvent(VideoPlayerEvent.MediaKey(MediaKeyAction.TogglePlayPause))
            runCurrent()

            verify { holder.pause() }
            assertEquals(true, vm.uiState.value.chromeVisible)
        }

    @Test
    fun mediaKeyPlay_whenPaused_plays() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            isPlayingFlow.value = false
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.MediaKey(MediaKeyAction.Play))
            runCurrent()

            verify(exactly = 2) { holder.play() } // once on init, once for the key
            verify(exactly = 0) { holder.pause() }
        }

    @Test
    fun mediaKeyPlay_whenAlreadyPlaying_doesNotTogglePaused_andShowsChrome() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            isPlayingFlow.value = true
            vm.handleEvent(VideoPlayerEvent.ToggleChrome) // hide the controls
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.MediaKey(MediaKeyAction.Play))
            runCurrent()

            verify(exactly = 0) { holder.pause() }
            assertEquals(true, vm.uiState.value.chromeVisible)
        }

    @Test
    fun mediaKeyPause_whenPlaying_pauses() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            isPlayingFlow.value = true
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.MediaKey(MediaKeyAction.Pause))
            runCurrent()

            verify(exactly = 1) { holder.pause() }
            verify(exactly = 1) { holder.play() } // init only
        }

    @Test
    fun mediaKeyPause_whileBuffering_stillPauses_andShowsChrome() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            // Buffering: the video is ready but isPlaying is false, play-when-ready still set.
            isPlayingFlow.value = false
            vm.handleEvent(VideoPlayerEvent.ToggleChrome) // hide the controls
            runCurrent()
            assertEquals(VideoPlayerLoadStatus.Ready, vm.uiState.value.loadStatus)

            vm.handleEvent(VideoPlayerEvent.MediaKey(MediaKeyAction.Pause))
            runCurrent()

            verify(exactly = 1) { holder.pause() }
            verify(exactly = 1) { holder.play() } // init only
            assertEquals(true, vm.uiState.value.chromeVisible)
        }

    @Test
    fun mediaKeySeeks_useTheSkipButtonsStep() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            positionMsFlow.value = 60_000L
            durationMsFlow.value = 200_000L
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.MediaKey(MediaKeyAction.SeekForward))
            runCurrent()
            verify { holder.seekTo(70_000L) }

            vm.handleEvent(VideoPlayerEvent.MediaKey(MediaKeyAction.SeekBack))
            runCurrent()
            verify { holder.seekTo(50_000L) }
        }

    @Test
    fun mediaKeyMute_togglesMute() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.MediaKey(MediaKeyAction.ToggleMute))
            runCurrent()

            verify { holder.toggleMute() }
            assertEquals(true, vm.uiState.value.isMuted)
        }

    @Test
    fun mediaKey_beforeTheVideoIsReady_doesNothing() =
        runTest {
            stubFailure(IOException("disconnected"))
            val vm = newVm()
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.MediaKey(MediaKeyAction.TogglePlayPause))
            vm.handleEvent(VideoPlayerEvent.MediaKey(MediaKeyAction.SeekForward))
            runCurrent()

            verify(exactly = 0) { holder.play() }
            verify(exactly = 0) { holder.pause() }
            verify(exactly = 0) { holder.seekTo(any()) }
        }

    @Test
    fun keyboardActivity_showsHiddenChrome_andRestartsTheFade() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            vm.handleEvent(VideoPlayerEvent.ToggleChrome) // hide the controls
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.KeyboardActivity)
            runCurrent()
            assertEquals(true, vm.uiState.value.chromeVisible)

            advanceTimeBy(3_000L)
            runCurrent()
            assertEquals(false, vm.uiState.value.chromeVisible)
        }

    @Test
    fun chromeHoldingKeyboardFocus_doesNotFade_untilFocusLeaves() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.ChromeKeyboardFocusChanged(hasFocus = true))
            advanceTimeBy(10_000L)
            runCurrent()
            assertEquals(true, vm.uiState.value.chromeVisible)

            // A key on a focused control (Space on the pause button) must not
            // re-arm the fade either.
            vm.handleEvent(VideoPlayerEvent.PlayPauseClicked)
            advanceTimeBy(10_000L)
            runCurrent()
            assertEquals(true, vm.uiState.value.chromeVisible)

            vm.handleEvent(VideoPlayerEvent.ChromeKeyboardFocusChanged(hasFocus = false))
            advanceTimeBy(3_000L)
            runCurrent()
            assertEquals(false, vm.uiState.value.chromeVisible)
        }

    @Test
    fun releasingTheKeyboardHold_letsTouchAutoHideAgain() =
        runTest {
            // The hold is released when the keyboard goes away (the content
            // disposes its keyboard handling and reports "no focus"); after that
            // a touch tap must auto-hide the controls as before.
            stubVideo()
            val vm = newVm()
            runCurrent()
            vm.handleEvent(VideoPlayerEvent.ChromeKeyboardFocusChanged(hasFocus = true))
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.ChromeKeyboardFocusChanged(hasFocus = false))
            vm.handleEvent(VideoPlayerEvent.ToggleChrome) // tap: hide
            vm.handleEvent(VideoPlayerEvent.ToggleChrome) // tap: show
            runCurrent()
            assertEquals(true, vm.uiState.value.chromeVisible)

            advanceTimeBy(3_000L)
            runCurrent()
            assertEquals(false, vm.uiState.value.chromeVisible)
        }

    @Test
    fun chromeKeyboardFocusLost_withoutHavingHeldIt_doesNotRearmTheFade() =
        runTest {
            // The content reports "no focus" when it first composes, possibly
            // while the post is still resolving; that must not start the fade
            // before the controls were ever shown with a ready video.
            stubVideo()
            val vm = newVm()
            runCurrent()
            advanceTimeBy(2_000L)

            vm.handleEvent(VideoPlayerEvent.ChromeKeyboardFocusChanged(hasFocus = false))
            advanceTimeBy(1_000L)
            runCurrent()

            assertEquals(false, vm.uiState.value.chromeVisible)
        }

    @Test
    fun chrome_autoHidesAfter3Seconds() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            assertEquals(true, vm.uiState.value.chromeVisible)

            advanceTimeBy(3_000L)
            runCurrent()

            assertEquals(false, vm.uiState.value.chromeVisible)
        }

    @Test
    fun toggleChrome_flipsVisible_andStopsAutoHideWhenHiding() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.ToggleChrome)
            runCurrent()
            assertEquals(false, vm.uiState.value.chromeVisible)

            // Now toggle back on — auto-hide should re-arm.
            vm.handleEvent(VideoPlayerEvent.ToggleChrome)
            runCurrent()
            assertEquals(true, vm.uiState.value.chromeVisible)

            advanceTimeBy(3_000L)
            runCurrent()
            assertEquals(false, vm.uiState.value.chromeVisible)
        }

    @Test
    fun backClicked_emitsNavigateBackEffect() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()

            vm.effects.test {
                vm.handleEvent(VideoPlayerEvent.BackClicked)
                runCurrent()
                assertEquals(VideoPlayerEffect.NavigateBack, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun playerError_clearedAfterReachingReady_autoRecoversToReady() =
        runTest {
            // Reach Ready, surfaceAttached = true.
            stubVideo()
            val vm = newVm()
            runCurrent()
            assertEquals(VideoPlayerLoadStatus.Ready, vm.uiState.value.loadStatus)

            // Transient playback error — VM enters Error.
            val pe = mockk<PlaybackException>(relaxed = true)
            val errorCodeField = PlaybackException::class.java.getField("errorCode")
            errorCodeField.isAccessible = true
            errorCodeField.set(pe, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
            playbackErrorFlow.value = pe
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is VideoPlayerLoadStatus.Error)

            // ExoPlayer internally recovers → STATE_READY clears
            // `_playbackError`. The VM's combine projection must bring
            // loadStatus back to Ready, not strand the user on the
            // error layout.
            playbackErrorFlow.value = null
            runCurrent()
            assertEquals(VideoPlayerLoadStatus.Ready, vm.uiState.value.loadStatus)
        }

    @Test
    fun resolverError_doesNotAutoRecoverFromHolderFlowEmissions() =
        runTest {
            // Resolver-failure path: surfaceAttached = false, loadStatus = Error.
            stubFailure(IOException("disconnected"))
            val vm = newVm()
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is VideoPlayerLoadStatus.Error)

            // An unrelated holder-flow tick fires combine (e.g. another
            // surface elsewhere paused the player) while playbackError
            // is null. We MUST NOT recover from a resolver-failure Error
            // — no playback has ever started for this screen. The user
            // has to tap Retry to escape this state.
            isPlayingFlow.value = false
            runCurrent()
            assertTrue(
                vm.uiState.value.loadStatus is VideoPlayerLoadStatus.Error,
                "resolver-failure Error must persist across combine emissions",
            )
        }

    @Test
    fun playerError_fromHolderFlow_mapsToErrorLoadStatus() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            assertEquals(VideoPlayerLoadStatus.Ready, vm.uiState.value.loadStatus)

            // PlaybackException.errorCode is a public final int field — MockK cannot stub final
            // Java fields, and the real constructor calls SystemClock.elapsedRealtime() which
            // isn't available in JVM unit tests. Use reflection to stamp the desired error code
            // onto a relaxed mock instance.
            val pe = mockk<PlaybackException>(relaxed = true)
            val errorCodeField = PlaybackException::class.java.getField("errorCode")
            errorCodeField.isAccessible = true
            errorCodeField.set(pe, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
            playbackErrorFlow.value = pe
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is VideoPlayerLoadStatus.Error)
            assertEquals(VideoPlayerError.Network, (status as VideoPlayerLoadStatus.Error).error)
        }

    // --- Stub helpers ---------------------------------------------------

    /** Stub [PostRepository.getPost] to return a video post for [AT_URI]. */
    private fun stubVideo(
        playlistUrl: String = "https://video.cdn/hls/a.m3u8",
        posterUrl: String? = null,
        altText: String? = null,
        aspectRatio: Float = 16f / 9f,
        author: AuthorUi = AUTHOR,
        stats: PostStatsUi = PostStatsUi(),
        viewer: ViewerStateUi = ViewerStateUi(),
    ) {
        coEvery { postRepository.getPost(AT_URI) } returns
            Result.success(
                postUi(
                    embed =
                        EmbedUi.Video(
                            posterUrl = posterUrl,
                            playlistUrl = playlistUrl,
                            aspectRatio = aspectRatio,
                            durationSeconds = 30,
                            altText = altText,
                        ),
                    author = author,
                    stats = stats,
                    viewer = viewer,
                ),
            )
    }

    private fun stubFailure(error: Throwable) {
        coEvery { postRepository.getPost(AT_URI) } returns Result.failure(error)
    }

    private fun postUi(
        embed: EmbedUi,
        author: AuthorUi = AUTHOR,
        stats: PostStatsUi = PostStatsUi(),
        viewer: ViewerStateUi = ViewerStateUi(),
    ): PostUi =
        PostUi(
            id = AT_URI,
            cid = CID,
            author = author,
            createdAt = Instant.parse("2026-05-16T12:00:00Z"),
            text = "Golden hour over the bay.",
            facets = persistentListOf(),
            embed = embed,
            stats = stats,
            viewer = viewer,
            repostedBy = null,
        )

    private fun newVm(queue: VideoQueue? = null): VideoPlayerViewModel =
        VideoPlayerViewModel(
            route = VideoPlayerRoute(postUri = AT_URI, queue = queue),
            sharedVideoPlayer = holder,
            windowPlayback = thisWindow,
            postRepository = postRepository,
            analytics = NoOpAnalyticsClient(),
            postInteractionsCache = postInteractionsCache,
            sessionStateProvider = session,
            videoFeedSources = videoSources,
            curvedScreenPreference = curvedScreen,
        )

    @Test
    fun cinema_keepsTheControls_untilItCloses() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            advanceTimeBy(10_000L)
            assertEquals(true, vm.uiState.value.chromeVisible)

            vm.handleEvent(VideoPlayerEvent.PlayPauseClicked)
            advanceTimeBy(10_000L)
            assertEquals(true, vm.uiState.value.chromeVisible)

            vm.handleEvent(VideoPlayerEvent.CinemaShown(false))
            advanceTimeBy(4_000L)
            assertEquals(false, vm.uiState.value.chromeVisible)
        }

    @Test
    fun cinema_openedBeforeTheVideoIsReady_keepsTheControls() =
        runTest {
            stubVideo()
            val vm = newVm()
            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            runCurrent()

            advanceTimeBy(10_000L)

            assertEquals(true, vm.uiState.value.chromeVisible)
            assertEquals(
                listOf(OTHER_URI),
                vm.uiState.value.moreVideos
                    .map { it.id },
            )
        }

    @Test
    fun cinema_closesTheCommentsSheet() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            vm.handleEvent(VideoPlayerEvent.CommentsClicked)

            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))

            assertEquals(false, vm.uiState.value.isCommentsOpen)
        }

    @Test
    fun moreVideos_areLoadedOnlyForTheCinema_andOnce() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            assertEquals(emptyList<String?>(), videoSources.loads)

            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            vm.handleEvent(VideoPlayerEvent.CinemaShown(false))
            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            runCurrent()

            assertEquals(listOf<String?>(AUTHOR.did), videoSources.loads)
        }

    @Test
    fun moreVideos_leaveOutTheOneBeingWatched_andVideosWithAWarning() =
        runTest {
            stubVideo()
            videoSources.byAuthor =
                listOf(
                    videoPost(AT_URI),
                    videoPost(OTHER_URI),
                    videoPost("at://did:plc:abc/app.bsky.feed.post/warned", contentWarning = MediaContentWarning(ContentWarningCategory.GRAPHIC_MEDIA, overridable = true)),
                )
            val vm = newVm()
            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            runCurrent()

            assertEquals(
                listOf(OTHER_URI),
                vm.uiState.value.moreVideos
                    .map { it.id },
            )
        }

    @Test
    fun moreVideos_showAPostOnce_whenTheFeedRepeatsIt() =
        runTest {
            stubVideo()
            videoSources.byAuthor = listOf(videoPost(OTHER_URI), videoPost(TRENDING_URI), videoPost(OTHER_URI))
            val vm = newVm()
            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            runCurrent()

            assertEquals(
                listOf(OTHER_URI, TRENDING_URI),
                vm.uiState.value.moreVideos
                    .map { it.id },
            )
        }

    @Test
    fun moreVideos_fallBackToTrending_whenTheAuthorHasNoOther() =
        runTest {
            stubVideo()
            videoSources.byAuthor = listOf(videoPost(AT_URI))
            videoSources.trending = listOf(videoPost(TRENDING_URI))
            val vm = newVm()
            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            runCurrent()

            assertEquals(
                listOf(TRENDING_URI),
                vm.uiState.value.moreVideos
                    .map { it.id },
            )
        }

    @Test
    fun moreVideos_stayEmpty_whenNothingLoads() =
        runTest {
            stubVideo()
            videoSources.byAuthor = null
            videoSources.trending = null
            val vm = newVm()
            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            runCurrent()

            assertEquals(
                emptyList<String>(),
                vm.uiState.value.moreVideos
                    .map { it.id },
            )
            assertEquals(VideoPlayerLoadStatus.Ready, vm.uiState.value.loadStatus)
        }

    @Test
    fun pickingAnotherVideo_playsItInPlace() =
        runTest {
            stubVideo()
            videoAspectRatioFlow.value = 9f / 16f
            videoSources.byAuthor = listOf(videoPost(AT_URI), videoPost(OTHER_URI))
            val vm = newVm()
            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            runCurrent()
            // What the holder does when it is given another video.
            every { holder.bind(any(), any()) } answers { videoAspectRatioFlow.value = null }

            vm.uiState.test {
                awaitItem()
                vm.handleEvent(
                    VideoPlayerEvent.MoreVideoClicked(
                        vm.uiState.value.moreVideos
                            .single(),
                    ),
                )
                runCurrent()
                val states = cancelAndConsumeRemainingEvents().filterIsInstance<Event.Item<VideoPlayerState>>().map { it.value }
                assertTrue(states.all { it.loadStatus == VideoPlayerLoadStatus.Ready }, "the layout would collapse for a moment")
            }

            verify { holder.bind("https://video.cdn/hls/other.m3u8", null) }
            val state = vm.uiState.value
            assertEquals(OTHER_URI, state.postUri)
            assertEquals(4f / 3f, state.aspectRatio)
            assertEquals("Text of $OTHER_URI", state.text)
            assertEquals(listOf(AT_URI), state.moreVideos.map { it.id })
        }

    @Test
    fun pickingAnotherVideo_neverPairsItsShapeWithTheOldPicture() =
        runTest {
            stubVideo()
            videoAspectRatioFlow.value = 9f / 16f
            hasRenderedFrameFlow.value = true
            videoSources.byAuthor = listOf(videoPost(AT_URI), videoPost(OTHER_URI))
            val vm = newVm()
            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            runCurrent()
            assertTrue(vm.uiState.value.hasPicture)
            every { holder.bind(any(), any()) } answers {
                videoAspectRatioFlow.value = null
                hasRenderedFrameFlow.value = false
            }

            // Not run on in between: this is what the screen draws next.
            vm.handleEvent(
                VideoPlayerEvent.MoreVideoClicked(
                    vm.uiState.value.moreVideos
                        .single(),
                ),
            )
            assertEquals(4f / 3f, vm.uiState.value.aspectRatio)
            assertEquals(false, vm.uiState.value.hasPicture)

            hasRenderedFrameFlow.value = true
            runCurrent()
            assertTrue(vm.uiState.value.hasPicture)
        }

    @Test
    fun afterPickingAnotherVideo_likeIsForThatOne() =
        runTest {
            stubVideo()
            val vm = newVm()
            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            runCurrent()

            vm.handleEvent(
                VideoPlayerEvent.MoreVideoClicked(
                    vm.uiState.value.moreVideos
                        .single(),
                ),
            )
            vm.handleEvent(VideoPlayerEvent.LikeClicked)
            runCurrent()

            assertEquals(listOf(OTHER_URI to CID), postInteractionsCache.toggleLikeCalls)
        }

    @Test
    fun curvedScreen_isOffAtFirst_andTheSwitchIsRemembered() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            assertEquals(false, vm.uiState.value.isScreenCurved)

            vm.handleEvent(VideoPlayerEvent.CurvedScreenClicked)
            runCurrent()
            assertEquals(true, curvedScreen.isCurved.value)
            assertEquals(true, vm.uiState.value.isScreenCurved)

            vm.handleEvent(VideoPlayerEvent.CurvedScreenClicked)
            runCurrent()
            assertEquals(false, curvedScreen.isCurved.value)
        }

    private fun videoPost(
        uri: String,
        contentWarning: MediaContentWarning? = null,
    ): PostUi =
        postUi(
            embed =
                EmbedUi.Video(
                    posterUrl = null,
                    playlistUrl = "https://video.cdn/hls/${uri.substringAfterLast('/')}.m3u8",
                    aspectRatio = 4f / 3f,
                    durationSeconds = 12,
                    altText = null,
                    contentWarning = contentWarning,
                ),
        ).copy(id = uri, text = "Text of $uri")

    @Test
    fun commentsClicked_opensTheComments_andCancelsChromeAutoHide() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.CommentsClicked)
            assertTrue(vm.uiState.value.isCommentsOpen)
            assertTrue(vm.uiState.value.chromeVisible)

            // Advance past auto-hide timeout: chrome stays visible while comments are open
            advanceTimeBy(4_000L)
            assertTrue(vm.uiState.value.chromeVisible)
        }

    /** Beside the video (600dp and wider) the button stays on screen, and it closes what it opened. */
    @Test
    fun commentsClicked_whileTheCommentsAreOpen_closesThem_andSchedulesChromeAutoHide() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()
            vm.handleEvent(VideoPlayerEvent.CommentsClicked)

            vm.handleEvent(VideoPlayerEvent.CommentsClicked)

            org.junit.jupiter.api.Assertions
                .assertFalse(vm.uiState.value.isCommentsOpen)
            advanceTimeBy(3_100L)
            org.junit.jupiter.api.Assertions
                .assertFalse(vm.uiState.value.chromeVisible)
        }

    @Test
    fun dismissComments_resetsIsCommentsOpen_andSchedulesChromeAutoHide() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.CommentsClicked)
            assertTrue(vm.uiState.value.isCommentsOpen)

            vm.handleEvent(VideoPlayerEvent.DismissComments)
            org.junit.jupiter.api.Assertions
                .assertFalse(vm.uiState.value.isCommentsOpen)

            advanceTimeBy(3_100L)
            org.junit.jupiter.api.Assertions
                .assertFalse(vm.uiState.value.chromeVisible)
        }

    @Test
    fun likeClicked_callsPostInteractionsCache() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.LikeClicked)
            runCurrent()

            assertEquals(1, postInteractionsCache.toggleLikeCalls.size)
            assertEquals(AT_URI to CID, postInteractionsCache.toggleLikeCalls.first())
        }

    @Test
    fun repostClicked_callsPostInteractionsCache() =
        runTest {
            stubVideo()
            val vm = newVm()
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.RepostClicked)
            runCurrent()

            assertEquals(1, postInteractionsCache.toggleRepostCalls.size)
            assertEquals(AT_URI to CID, postInteractionsCache.toggleRepostCalls.first())
        }

    @Test
    fun aGuestsLikeAndRepost_askForSignIn_andWriteNothing() =
        runTest {
            session.state.value = SessionState.SignedOut
            stubVideo()
            val vm = newVm()
            runCurrent()

            vm.effects.test {
                vm.handleEvent(VideoPlayerEvent.LikeClicked)
                runCurrent()
                assertEquals(VideoPlayerEffect.RequireSignIn(PendingAction.Like(AT_URI, CID), SignInTrigger.Like), awaitItem())
                vm.handleEvent(VideoPlayerEvent.RepostClicked)
                runCurrent()
                assertEquals(VideoPlayerEffect.RequireSignIn(PendingAction.Repost(AT_URI, CID), SignInTrigger.Repost), awaitItem())
            }
            assertEquals(0, postInteractionsCache.toggleLikeCalls.size)
            assertEquals(0, postInteractionsCache.toggleRepostCalls.size)
        }

    // --- Queue (opened from the vertical video feed, Android XR Full Space) -----

    /** The cinema, opened on [AT_URI] from a feed in [pages]. */
    private fun TestScope.queueVm(vararg pages: List<PostUi>?): VideoPlayerViewModel {
        stubVideo()
        videoSources.pages = pages.toList()
        val vm = newVm(queue = VideoQueue())
        vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
        advanceTimeBy(10 * PAGE_LOAD_MS)
        return vm
    }

    private fun videos(vararg names: String): List<PostUi> = names.map { if (it == "opened") videoPost(AT_URI) else videoPost(queueUri(it)) }

    private fun queueUri(name: String) = "at://did:plc:queue/app.bsky.feed.post/$name"

    private val VideoPlayerViewModel.upNext: List<String>
        get() =
            uiState.value.moreVideos
                .map { it.id.substringAfterLast('/') }

    private val VideoPlayerViewModel.watching: String
        get() =
            uiState.value.postUri
                .substringAfterLast('/')

    @Test
    fun queue_offersWhatComesAfterTheVideo_inTheFeedsOrder() =
        runTest {
            val vm = queueVm(videos("a", "opened", "b", "c"))

            assertEquals(listOf("b", "c"), vm.upNext)
            assertEquals(true, vm.uiState.value.hasQueue)
            assertEquals(true, vm.uiState.value.hasPreviousVideo)
            assertEquals(listOf<String?>(null), videoSources.loads)
        }

    @Test
    fun queue_ofAnAuthor_isTheirVideos() =
        runTest {
            stubVideo()
            videoSources.byAuthor = videos("opened", "b")
            val vm = newVm(queue = VideoQueue(authorDid = "did:plc:queue"))
            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            advanceTimeBy(10 * PAGE_LOAD_MS)

            assertEquals(listOf("b"), vm.upNext)
            assertEquals(listOf<String?>("did:plc:queue"), videoSources.loads)
        }

    @Test
    fun queue_isReadUpToTheVideo() =
        runTest {
            val vm = queueVm(videos("a", "b"), videos("c", "opened", "d", "e", "f", "g", "h", "i"), videos("j"))

            assertEquals(listOf("d", "e", "f", "g", "h", "i"), vm.upNext)
            assertEquals(2, videoSources.loads.size)
        }

    @Test
    fun queue_thatNoLongerHasTheVideo_startsWithIt() =
        runTest {
            val vm = queueVm(videos("a", "b"))
            assertEquals(listOf("a", "b"), vm.upNext)
            assertEquals(false, vm.uiState.value.hasPreviousVideo)

            vm.handleEvent(VideoPlayerEvent.NextVideoClicked)
            assertEquals("a", vm.watching)

            vm.handleEvent(VideoPlayerEvent.PreviousVideoClicked)
            assertEquals(AT_URI, vm.uiState.value.postUri)
        }

    @Test
    fun nextAndPrevious_goThroughTheQueue_andStopAtItsEnds() =
        runTest {
            val vm = queueVm(videos("opened", "b", "c"))

            vm.handleEvent(VideoPlayerEvent.NextVideoClicked)
            assertEquals("b", vm.watching)
            assertEquals(listOf("c"), vm.upNext)
            assertEquals(true, vm.uiState.value.hasPreviousVideo)
            verify { holder.bind("https://video.cdn/hls/b.m3u8", null) }

            vm.handleEvent(VideoPlayerEvent.NextVideoClicked)
            vm.handleEvent(VideoPlayerEvent.NextVideoClicked)
            assertEquals("c", vm.watching)
            assertEquals(emptyList<String>(), vm.upNext)

            repeat(5) { vm.handleEvent(VideoPlayerEvent.PreviousVideoClicked) }
            assertEquals(AT_URI, vm.uiState.value.postUri)
            assertEquals(false, vm.uiState.value.hasPreviousVideo)
        }

    @Test
    fun pickingAVideoOfTheQueue_goesOnFromThere() =
        runTest {
            val vm = queueVm(videos("opened", "b", "c", "d"))

            vm.handleEvent(VideoPlayerEvent.MoreVideoClicked(vm.uiState.value.moreVideos[1]))

            assertEquals(listOf("d"), vm.upNext)
            vm.handleEvent(VideoPlayerEvent.PreviousVideoClicked)
            assertEquals("b", vm.watching)
        }

    @Test
    fun queue_passesOverVideosWithAWarning_butNotTheOneThatWasOpened() =
        runTest {
            fun warned(uri: String) = videoPost(uri, contentWarning = MediaContentWarning(ContentWarningCategory.GRAPHIC_MEDIA, overridable = true))

            val vm = queueVm(videos("a") + warned(queueUri("w1")) + warned(AT_URI) + warned(queueUri("w2")) + videos("b"))
            assertEquals(listOf("b"), vm.upNext)

            vm.handleEvent(VideoPlayerEvent.PreviousVideoClicked)
            assertEquals("a", vm.watching)
        }

    @Test
    fun queue_passesOverPostsWithoutAVideo() =
        runTest {
            val text = videoPost(queueUri("text")).copy(embed = EmbedUi.Empty)
            val vm = queueVm(videos("opened") + text + videos("b"))
            assertEquals(listOf("b"), vm.upNext)

            vm.handleEvent(VideoPlayerEvent.NextVideoClicked)
            assertEquals("b", vm.watching)
        }

    @Test
    fun queue_loadsMore_whenFewAreLeft_andWhenItsEndIsInSight() =
        runTest {
            val vm = queueVm(videos("opened", "b", "c", "d", "e", "f"), videos("g", "h"), videos("i"))
            assertEquals(1, videoSources.loads.size)

            vm.handleEvent(VideoPlayerEvent.MoreVideosEndReached)
            advanceTimeBy(10 * PAGE_LOAD_MS)
            assertEquals(listOf("b", "c", "d", "e", "f", "g", "h"), vm.upNext)

            repeat(3) { vm.handleEvent(VideoPlayerEvent.NextVideoClicked) }
            advanceTimeBy(10 * PAGE_LOAD_MS)
            assertEquals(listOf("e", "f", "g", "h", "i"), vm.upNext)

            vm.handleEvent(VideoPlayerEvent.MoreVideosEndReached)
            advanceTimeBy(10 * PAGE_LOAD_MS)
            assertEquals(3, videoSources.loads.size)
        }

    @Test
    fun queue_endsAtAPageWithNothingNew() =
        runTest {
            val vm = queueVm(videos("opened", "b"), videos("b"), videos("c"))

            vm.handleEvent(VideoPlayerEvent.MoreVideosEndReached)
            advanceTimeBy(10 * PAGE_LOAD_MS)

            assertEquals(listOf("b"), vm.upNext)
            assertEquals(2, videoSources.loads.size)
        }

    @Test
    fun queue_triesAgain_afterAPageFailedToLoad() =
        runTest {
            val vm = queueVm(videos("opened", "b", "c"), null)
            assertEquals(listOf("b", "c"), vm.upNext)
            assertEquals(2, videoSources.loads.size)

            videoSources.pages = listOf(videos("opened", "b", "c"), videos("d"))
            vm.handleEvent(VideoPlayerEvent.NextVideoClicked)
            advanceTimeBy(10 * PAGE_LOAD_MS)

            assertEquals(listOf("c", "d"), vm.upNext)
        }

    @Test
    fun queue_isLoadedLater_whenItsFirstPageFailed() =
        runTest {
            val vm = queueVm(null)
            assertEquals(emptyList<String>(), vm.upNext)

            videoSources.pages = listOf(videos("a", "opened", "b", "c"))
            advanceTimeBy(FIRST_RETRY_MS)

            assertEquals(listOf("b", "c"), vm.upNext)
            assertTrue(vm.uiState.value.hasPreviousVideo)
        }

    @Test
    fun queue_goesOnFromThePageThatFailed_beforeTheVideoWasFound() =
        runTest {
            val vm = queueVm(videos("a"), null)
            videoSources.pages = listOf(videos("a"), videos("opened", "b"))
            advanceTimeBy(FIRST_RETRY_MS)

            assertEquals(listOf("b"), vm.upNext)
            assertEquals(3, videoSources.loads.size)
        }

    @Test
    fun moreVideos_areLoadedLater_whenTheyFailed() =
        runTest {
            stubVideo()
            videoSources.byAuthor = null
            videoSources.trending = null
            val vm = newVm()
            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            runCurrent()

            videoSources.byAuthor = listOf(videoPost(OTHER_URI))
            advanceTimeBy(FIRST_RETRY_MS)

            assertEquals(
                listOf(OTHER_URI),
                vm.uiState.value.moreVideos
                    .map { it.id },
            )
        }

    @Test
    fun moreVideos_areNotAskedForForever_whenTheyKeepFailing() =
        runTest {
            queueVm(null)
            advanceTimeBy(60 * 60_000L)

            assertEquals(4, videoSources.loads.size)
        }

    @Test
    fun nextVideo_whileARetryIsLoading_staysOnTheNextVideo() =
        runTest {
            val vm = queueVm(videos("opened", "b"))
            val answer = CompletableDeferred<Result<PostUi>>()
            coEvery { postRepository.getPost(AT_URI) } coAnswers { answer.await() }

            vm.handleEvent(VideoPlayerEvent.RetryClicked)
            vm.handleEvent(VideoPlayerEvent.NextVideoClicked)
            answer.complete(Result.success(videoPost(AT_URI)))
            runCurrent()

            assertEquals("b", vm.watching)
            assertEquals(VideoPlayerLoadStatus.Ready, vm.uiState.value.loadStatus)
        }

    @Test
    fun withoutAQueue_nextAndPreviousDoNothing() =
        runTest {
            stubVideo()
            val vm = newVm()
            vm.handleEvent(VideoPlayerEvent.CinemaShown(true))
            runCurrent()

            vm.handleEvent(VideoPlayerEvent.NextVideoClicked)
            vm.handleEvent(VideoPlayerEvent.PreviousVideoClicked)
            vm.handleEvent(VideoPlayerEvent.MoreVideosEndReached)
            runCurrent()

            assertEquals(false, vm.uiState.value.hasQueue)
            assertEquals(AT_URI, vm.uiState.value.postUri)
            assertEquals(1, videoSources.loads.size)
        }

    @Test
    fun goingBackToALikedVideo_showsTheLike() =
        runTest {
            val vm = queueVm(videos("opened", "b"))
            postInteractionsCache.emit(persistentMapOf(AT_URI to PostInteractionState(viewerLikeUri = "at://like", likeCount = 7)))

            vm.handleEvent(VideoPlayerEvent.NextVideoClicked)
            vm.handleEvent(VideoPlayerEvent.PreviousVideoClicked)

            assertEquals(
                true,
                vm.uiState.value.viewer
                    ?.isLikedByViewer,
            )
            assertEquals(
                7,
                vm.uiState.value.stats
                    ?.likeCount,
            )
        }

    @Test
    fun bookmarkAndShare_areForTheVideoBeingWatched() =
        runTest {
            val vm = queueVm(videos("opened", "b"))
            vm.handleEvent(VideoPlayerEvent.NextVideoClicked)

            vm.handleEvent(VideoPlayerEvent.BookmarkClicked)
            runCurrent()
            assertEquals(listOf(queueUri("b") to CID), postInteractionsCache.toggleBookmarkCalls)

            vm.effects.test {
                vm.handleEvent(VideoPlayerEvent.ShareClicked)
                assertEquals(VideoPlayerEffect.SharePost(videoPost(queueUri("b")).toShareIntent()), awaitItem())
            }
        }

    @Test
    fun aGuestsBookmark_asksForSignIn_andWritesNothing() =
        runTest {
            session.state.value = SessionState.SignedOut
            stubVideo()
            val vm = newVm()
            runCurrent()

            vm.effects.test {
                vm.handleEvent(VideoPlayerEvent.BookmarkClicked)
                assertEquals(VideoPlayerEffect.RequireSignIn(PendingAction.Bookmark(AT_URI, CID), SignInTrigger.Bookmark), awaitItem())
            }
            assertEquals(0, postInteractionsCache.toggleBookmarkCalls.size)
        }

    private companion object {
        const val AT_URI = "at://did:plc:abc/app.bsky.feed.post/3abc"
        const val OTHER_URI = "at://did:plc:abc/app.bsky.feed.post/other"
        const val PAGE_LOAD_MS = 200L

        /** Long enough for the first new try after a failed load, too short for the second. */
        const val FIRST_RETRY_MS = 4_000L
        const val TRENDING_URI = "at://did:plc:xyz/app.bsky.feed.post/trending"
        const val CID = "bafyreifakefakefakefakefakefakefakefakefakefake"

        /** Playlist URL for the quote-post (RecordWithMedia) regression cases. */
        const val QUOTED_PLAYLIST_URL = "https://video.cdn/hls/quoted.m3u8"
        val AUTHOR =
            AuthorUi(
                did = "did:plc:abc",
                handle = "sana.nubecita.app",
                displayName = "Sana Okafor",
                avatarUrl = null,
            )
    }

    /** The videos of an author and the trending ones; null fails to load. */
    private class FakeVideoSources(
        var byAuthor: List<PostUi>?,
        var trending: List<PostUi>? = emptyList(),
    ) : VideoFeedSourceFactory {
        val loads = mutableListOf<String?>()

        /** A feed in several pages, whoever's it is, instead of the two above. A null page fails to load. */
        var pages: List<List<PostUi>?>? = null

        override fun create(authorDid: String?): VideoFeedSource =
            object : VideoFeedSource {
                override suspend fun loadPage(cursor: String?): Result<VideoFeedPage> {
                    loads += authorDid
                    pages?.let { pages ->
                        // Not at once, as in the app: a load is still running when the next thing happens.
                        delay(PAGE_LOAD_MS)
                        val index = cursor?.toInt() ?: 0
                        val items = pages[index] ?: return Result.failure(IOException("offline"))
                        return Result.success(VideoFeedPage(items, cursor = (index + 1).takeIf { it < pages.size }?.toString()))
                    }
                    val items = if (authorDid == null) trending else byAuthor
                    return items?.let { Result.success(VideoFeedPage(it, cursor = null)) } ?: Result.failure(IOException("offline"))
                }
            }
    }

    private class FakeCurvedScreenPreference : CurvedScreenPreference {
        override val isCurved = MutableStateFlow(false)

        override suspend fun setCurved(curved: Boolean) {
            isCurved.value = curved
        }
    }

    private class FakePostInteractionsCache : PostInteractionsCache {
        private val _state = MutableStateFlow<PersistentMap<String, PostInteractionState>>(persistentMapOf())
        override val state: StateFlow<PersistentMap<String, PostInteractionState>> = _state.asStateFlow()

        val seededPosts = mutableListOf<List<PostUi>>()
        val toggleLikeCalls = mutableListOf<Pair<String, String>>()
        val toggleRepostCalls = mutableListOf<Pair<String, String>>()
        val toggleBookmarkCalls = mutableListOf<Pair<String, String>>()

        override fun seed(posts: List<PostUi>) {
            seededPosts += posts
        }

        override suspend fun toggleLike(
            postUri: String,
            postCid: String,
        ): Result<Unit> {
            toggleLikeCalls += (postUri to postCid)
            return Result.success(Unit)
        }

        override suspend fun toggleRepost(
            postUri: String,
            postCid: String,
        ): Result<Unit> {
            toggleRepostCalls += (postUri to postCid)
            return Result.success(Unit)
        }

        override suspend fun toggleBookmark(
            postUri: String,
            postCid: String,
        ): Result<Unit> {
            toggleBookmarkCalls += (postUri to postCid)
            return Result.success(Unit)
        }

        override fun markDeleted(postUri: String) {}

        override fun clear() {}

        fun emit(map: PersistentMap<String, PostInteractionState>) {
            _state.value = map
        }
    }
}
