package net.kikin.nubecita.core.profile

import net.kikin.nubecita.core.auth.mock.BenchFixtureSet
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class BenchAccountGraphTest {
    @AfterEach
    fun reset() = BenchAccountGraph.setScenario(BenchAccountScenario.Default)

    @Test
    fun `the default account follows people`() {
        BenchAccountGraph.setScenario(BenchAccountScenario.Default)

        assertEquals(42L, BenchAccountGraph.account.value.followsCount)
    }

    @Test
    fun `a new account follows nobody until it follows someone`() {
        BenchAccountGraph.setScenario(BenchAccountScenario.NewAccount)
        assertEquals(0L, BenchAccountGraph.account.value.followsCount)

        val uri = BenchAccountGraph.follow("did:plc:someone")
        BenchAccountGraph.follow(NubecitaAccount.DID)
        assertEquals(2L, BenchAccountGraph.account.value.followsCount)

        BenchAccountGraph.unfollow(uri)
        assertEquals(1L, BenchAccountGraph.account.value.followsCount)
    }

    @Test
    fun `the viewer follow of Nubecita tracks follow and unfollow`() {
        BenchAccountGraph.setScenario(BenchAccountScenario.NewAccount)
        assertNull(BenchAccountGraph.followUriOrNull(NubecitaAccount.DID))

        val uri = BenchAccountGraph.follow(NubecitaAccount.DID)
        assertEquals(uri, BenchAccountGraph.followUriOrNull(NubecitaAccount.DID))

        BenchAccountGraph.unfollow(uri)
        assertNull(BenchAccountGraph.followUriOrNull(NubecitaAccount.DID))
    }

    @Test
    fun `switching scenario starts from no follows`() {
        BenchAccountGraph.setScenario(BenchAccountScenario.NewAccount)
        BenchAccountGraph.follow("did:plc:someone")

        BenchAccountGraph.setScenario(BenchAccountScenario.NewAccount)

        assertEquals(0L, BenchAccountGraph.account.value.followsCount)
    }

    @Test
    fun `the marketing scenario signs in as its own person and switches every fixture with it`() {
        BenchAccountGraph.setScenario(BenchAccountScenario.Marketing)
        assertEquals(BenchFixtureSet.Marketing, BenchFixtureSet.current)
        assertEquals("maya.nubecita.app", BenchAccountGraph.account.value.handle)

        BenchAccountGraph.setScenario(BenchAccountScenario.Default)
        assertEquals(BenchFixtureSet.Default, BenchFixtureSet.current)
        assertEquals("bench.nubecita.app", BenchAccountGraph.account.value.handle)
    }

    @Test
    fun `scenario names resolve and unknown ones are ignored`() {
        assertNotNull(BenchAccountScenario.of("marketing"))
        assertNotNull(BenchAccountScenario.of("new_account"))
        assertNull(BenchAccountScenario.of("signed_out"))
    }
}
