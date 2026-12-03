package net.kikin.nubecita.core.video.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VerticalVideoPlaylistPlayerTest {
    private val created = mutableListOf<ExoPlayer>()

    private fun newPlayer(): ExoPlayer {
        val p = mockk<ExoPlayer>(relaxed = true)
        every { p.isPlaying } returns false
        created += p
        return p
    }

    private fun pool() =
        VerticalVideoPlaylistPlayer(
            playerProvider = { newPlayer() },
            mainDispatcher = UnconfinedTestDispatcher(),
            buildMediaItem = { mockk<MediaItem>(relaxed = true) },
        )

    private fun sources(n: Int) = (0 until n).map { VideoSource(playlistUrl = "https://cdn.example/$it.m3u8") }

    private fun decoderError() = PlaybackException("boom", null, PlaybackException.ERROR_CODE_DECODING_FAILED)

    @Test
    fun bind_createsTwoPlayers_activePlays_nextPrewarms() =
        runTest {
            val pool = pool()
            pool.bind(sources(3), startIndex = 0)

            assertEquals(2, created.size) // active + prewarm, never more
            verify { created[0].prepare() }
            verify { created[0].play() } // active
            verify { created[1].prepare() } // prewarm prepared...
            verify(exactly = 0) { created[1].play() } // ...but never played
            verify { created[1].pause() }
            assertSame(created[0], pool.activePlayer.value)
        }

    @Test
    fun swipeForward_promotesPrewarmedPlayer_withoutRebinding_andCreatesNoNewPlayer() =
        runTest {
            val pool = pool()
            pool.bind(sources(3), startIndex = 0)
            // created[1] is prewarmed for index 1; it was setMediaItem'd exactly once (at bind).
            pool.onActiveIndexChanged(1)

            assertEquals(2, created.size) // pool cap holds — no 3rd player
            verify { created[1].play() } // the prewarmed player is promoted...
            verify(exactly = 1) { created[1].setMediaItem(any()) } // ...without a re-prepare (fast path)
            verify(atLeast = 2) { created[0].setMediaItem(any()) } // old active recycled to prewarm index 2
            assertSame(created[1], pool.activePlayer.value)
        }

    @Test
    fun lastItem_skipsPrewarm_usesSinglePlayer() =
        runTest {
            val pool = pool()
            pool.bind(sources(1), startIndex = 0)

            assertEquals(1, created.size)
            verify { created[0].play() }
        }

    @Test
    fun onlyOnePlaybackIsActive() =
        runTest {
            val pool = pool()
            pool.bind(sources(3), startIndex = 0)

            verify { created[0].play() }
            verify(exactly = 0) { created[1].play() }
            verify { created[1].pause() }
        }

    @Test
    fun setMuted_setsActivePlayerVolume() =
        runTest {
            val pool = pool()
            pool.bind(sources(3), startIndex = 0)

            pool.setMuted(true)
            verify { created[0].volume = 0f }
        }

    @Test
    fun onStop_releasesAllPlayers_thenOnStart_recreatesAndReprepares() =
        runTest {
            val pool = pool()
            pool.bind(sources(3), startIndex = 1)
            pool.onStop()

            verify { created[0].release() }
            verify { created[1].release() }
            assertNull(pool.activePlayer.value)

            pool.onStart()
            assertEquals(4, created.size) // two fresh players
            verify { created[2].prepare() }
            verify { created[2].play() }
        }

    @Test
    fun releaseDuringPlayerCreation_abortsAndReleasesTheBuiltPlayer() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val pool =
                VerticalVideoPlaylistPlayer(
                    playerProvider = {
                        gate.await() // suspend inside settle() until we release()
                        newPlayer()
                    },
                    mainDispatcher = UnconfinedTestDispatcher(testScheduler),
                    buildMediaItem = { mockk<MediaItem>(relaxed = true) },
                )

            val binding = launch { pool.bind(sources(3), startIndex = 0) }
            runCurrent() // let bind() reach the suspended playerProvider()

            pool.release() // runs on the "main thread" while settle() is parked
            gate.complete(Unit) // now let the provider return
            binding.join()

            // The just-built player is released (not leaked), and the pool stays torn down.
            assertEquals(1, created.size)
            verify { created[0].release() }
            assertNull(pool.activePlayer.value)
        }

    @Test
    fun decoderError_onActive_freesPrewarm_retriesActive_thenRunsPoolOfOne() =
        runTest {
            val pool = pool()
            pool.bind(sources(3), startIndex = 0)
            assertEquals(2, created.size) // pool-of-2 to start

            // The active playback hits a decoder error — the concurrent-decoder
            // shortfall tell. (The real listener forwards player.playerError here.)
            pool.onActivePlayerError(decoderError())
            runCurrent()

            // Prewarm decoder freed; active re-prepared + resumed as the sole player.
            verify { created[1].release() }
            verify(atLeast = 2) { created[0].prepare() }
            verify(atLeast = 2) { created[0].play() }
            assertSame(created[0], pool.activePlayer.value)

            // Degraded: a forward swipe re-binds the single player, spawns no 3rd.
            pool.onActiveIndexChanged(1)
            assertEquals(2, created.size)
            assertSame(created[0], pool.activePlayer.value)
        }

    @Test
    fun prewarmDisabled_bindsSinglePlayer_noNextPrewarm() =
        runTest {
            val pool = pool()
            pool.setPrewarmEnabled(false) // Data Saver: skip the next-clip prefetch
            pool.bind(sources(3), startIndex = 0)

            assertEquals(1, created.size) // active only — no prewarm player built
            verify { created[0].play() }
        }

    @Test
    fun bindAfterRelease_isNoOp() =
        runTest {
            val pool = pool()
            pool.release()
            pool.bind(sources(3), startIndex = 0)

            assertEquals(0, created.size)
            assertNull(pool.activePlayer.value)
        }

    @Test
    fun bindEmpty_isIdle_noPlayers() =
        runTest {
            val pool = pool()
            pool.bind(emptyList(), startIndex = 0)

            assertEquals(0, created.size)
            assertNull(pool.activePlayer.value)
        }

    @Test
    fun bind_setsRepeatModeOne_soClipsLoop() =
        runTest {
            // A reels-style feed loops. Without this the pool inherits ExoPlayer's
            // REPEAT_MODE_OFF and a clip plays once then freezes on its last frame,
            // which reads as a broken page.
            val pool = pool()
            pool.bind(sources(2), startIndex = 0)

            created.forEach { verify { it.repeatMode = Player.REPEAT_MODE_ONE } }
        }

    @Test
    fun setPaused_pausesActivePlayer_andResumePlaysIt() =
        runTest {
            val pool = pool()
            pool.bind(sources(2), startIndex = 0)
            val active = created.first()

            pool.setPaused(true)
            verify { active.pause() }

            pool.setPaused(false)
            verify(atLeast = 2) { active.play() } // once on settle, once on resume
        }

    @Test
    fun seekBy_movesTheActivePlayer_clampedInsideTheClip() =
        runTest {
            val pool = pool()
            pool.bind(sources(2), startIndex = 0)
            val active = created.first()
            every { active.duration } returns 15_000L

            every { active.currentPosition } returns 4_000L
            pool.seekBy(10_000L)
            verify { active.seekTo(14_000L) }

            every { active.currentPosition } returns 8_000L
            pool.seekBy(10_000L)
            verify { active.seekTo(14_000L) } // stops short of the end (it would loop)

            every { active.currentPosition } returns 6_000L
            pool.seekBy(-10_000L)
            verify { active.seekTo(0L) }
            verify(exactly = 0) { created[1].seekTo(any<Long>()) } // the prewarm is untouched
        }

    @Test
    fun seekTarget_forwardNearTheEnd_stopsShortOfTheEnd() {
        // The feed loops (REPEAT_MODE_ONE): landing on the end would restart the clip.
        assertEquals(14_000L, seekTarget(positionMs = 8_000L, deltaMs = 10_000L, durationMs = 15_000L))
        assertEquals(14_000L, seekTarget(positionMs = 13_999L, deltaMs = 10_000L, durationMs = 15_000L))
    }

    @Test
    fun seekTarget_forwardInsideTheLastStretch_neverMovesBack() {
        assertEquals(14_500L, seekTarget(positionMs = 14_500L, deltaMs = 10_000L, durationMs = 15_000L))
    }

    @Test
    fun seekTarget_forwardFarFromTheEnd_movesTheFullStep() {
        assertEquals(12_000L, seekTarget(positionMs = 2_000L, deltaMs = 10_000L, durationMs = 60_000L))
    }

    @Test
    fun seekTarget_back_clampsAtZero() {
        assertEquals(0L, seekTarget(positionMs = 6_000L, deltaMs = -10_000L, durationMs = 15_000L))
        assertEquals(4_000L, seekTarget(positionMs = 14_000L, deltaMs = -10_000L, durationMs = 15_000L))
    }

    @Test
    fun seekTarget_unknownDuration_onlyClampsAtZero() {
        assertEquals(12_000L, seekTarget(positionMs = 2_000L, deltaMs = 10_000L, durationMs = C.TIME_UNSET))
    }

    @Test
    fun seekBy_beforeTheDurationIsKnown_onlyClampsAtZero() =
        runTest {
            val pool = pool()
            pool.bind(sources(1), startIndex = 0)
            val active = created.first()
            every { active.duration } returns C.TIME_UNSET
            every { active.currentPosition } returns 2_000L

            pool.seekBy(10_000L)

            verify { active.seekTo(12_000L) }
        }

    @Test
    fun swipe_clearsPause_soANewPageAutoPlays() =
        runTest {
            // Pause is per-page intent: swiping to the next clip starts it playing
            // rather than inheriting the previous page's paused state.
            val pool = pool()
            pool.bind(sources(3), startIndex = 0)
            pool.setPaused(true)

            pool.onActiveIndexChanged(1)

            verify { created[1].play() }
        }

    @Test
    fun onStart_afterBackgroundingWhilePaused_staysPaused() =
        runTest {
            // Pause, background (onStop tears the players down), foreground (onStart
            // re-settles the SAME page). The restored player must NOT auto-resume a
            // pause the user set — settle preserves it because the page did not change.
            val pool = pool()
            pool.setPrewarmEnabled(false) // single player, so created.last() is unambiguous
            pool.bind(sources(2), startIndex = 0)
            pool.setPaused(true)

            pool.onStop()
            pool.onStart()

            val restored = created.last()
            verify { restored.pause() }
            verify(exactly = 0) { restored.play() }
        }
}
