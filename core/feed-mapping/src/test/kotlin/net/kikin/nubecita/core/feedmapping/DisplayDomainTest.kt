package net.kikin.nubecita.core.feedmapping

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DisplayDomainTest {
    @Test
    fun `a host shows in lower case without its www`() {
        assertEquals("example.com", displayDomainOf("https://www.example.com/a"))
        assertEquals("example.com", displayDomainOf("https://WWW.Example.com/a"))
    }

    @Test
    fun `a host with an underscore, which URI does not accept as one, still shows as a host`() {
        assertEquals("my_blog.example.com", displayDomainOf("https://my_blog.example.com/a"))
        assertEquals("my_blog.example.com", displayDomainOf("https://my_blog.example.com:8443/a"))
    }

    @Test
    fun `the real host shows when the address carries user info`() {
        assertEquals("my_blog.example", displayDomainOf("https://bank.example@my_blog.example/a"))
        assertEquals("my_blog.example", displayDomainOf("https://me:pw@my_blog.example:8443/a"))
    }

    @Test
    fun `an address without a host shows whole`() {
        assertEquals("mailto:foo@bar.com", displayDomainOf("mailto:foo@bar.com"))
        assertEquals("https://exa mple.com", displayDomainOf("https://exa mple.com"))
    }
}
