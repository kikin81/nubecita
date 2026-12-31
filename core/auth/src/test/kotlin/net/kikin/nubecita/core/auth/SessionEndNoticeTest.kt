package net.kikin.nubecita.core.auth

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class SessionEndNoticeTest {
    @Test
    fun aSessionClearedUnderTheReaderRaisesTheNotice() {
        val notice = SessionEndNotice()

        notice.onSessionEnded()

        assertTrue(notice.pending.value)
    }

    @Test
    fun aRequestedSignOutDoesNot() {
        val notice = SessionEndNotice()

        notice.onSignOutRequested()
        notice.onSessionEnded()

        assertFalse(notice.pending.value)
    }

    @Test
    fun theRequestCoversOnlyTheNextEnding() {
        val notice = SessionEndNotice()
        notice.onSignOutRequested()
        notice.onSessionEnded()
        notice.onSignedIn()

        notice.onSessionEnded()

        assertTrue(notice.pending.value, "a later expiry is not the earlier sign-out")
    }

    @Test
    fun dismissingOrSigningInClearsIt() {
        val notice = SessionEndNotice()
        notice.onSessionEnded()
        notice.dismiss()
        assertFalse(notice.pending.value)

        notice.onSessionEnded()
        notice.onSignedIn()
        assertFalse(notice.pending.value)
    }

    @Test
    fun anAbandonedSignOutLeavesTheNextEndingUnexplained() {
        val notice = SessionEndNotice()
        notice.onSignOutRequested()
        notice.onSignOutAbandoned()

        notice.onSessionEnded()

        assertTrue(notice.pending.value)
    }

    @Test
    fun aSecondWindowReportingTheSameSignOutDoesNotRaiseTheNotice() {
        val notice = SessionEndNotice()
        notice.onSignedIn()
        notice.onSignOutRequested()

        notice.onSessionEnded()
        notice.onSessionEnded()

        assertFalse(notice.pending.value, "each window reports the ending; only the first counts")
    }
}
