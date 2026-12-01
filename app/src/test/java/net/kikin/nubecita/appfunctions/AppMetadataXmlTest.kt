package net.kikin.nubecita.appfunctions

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Play refuses a bundle whose AppFunctions metadata lacks a description or a
 * display description ("App metadata xml is missing or has empty description or
 * display description"), and nothing local says so: the build, lint and the
 * library are all content with `instructions` alone. Release 1.390.0 was tagged
 * and then failed to upload for exactly that. This reads the file the way the
 * upload check does.
 */
class AppMetadataXmlTest {
    private val metadata =
        DocumentBuilderFactory
            .newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(File("src/main/res/xml/app_metadata.xml"))
            .documentElement

    private fun attribute(name: String): String = metadata.getAttributeNS(APPFN, name)

    @Test
    fun theLibraryAndPlayEachFindTheirDescription() {
        // `instructions` is what androidx.appfunctions 1.0.0 reads; `description`
        // is the name it had before, and the one Play's check still asks for.
        assertTrue(attribute("instructions").isNotBlank(), "instructions")
        assertEquals(attribute("instructions"), attribute("description"), "description must say what instructions says")
    }

    @Test
    fun theDisplayDescriptionIsATranslatedString() {
        val reference = attribute("displayDescription")
        assertTrue(reference.startsWith("@string/"), "displayDescription must be a string resource, was '$reference'")
        val name = reference.removePrefix("@string/")
        listOf("values", "values-b+es+419", "values-pt-rBR").forEach { folder ->
            val strings = File("src/main/res/$folder/strings.xml").readText()
            assertTrue("<string name=\"$name\">" in strings, "$name is missing from $folder")
        }
    }

    private companion object {
        const val APPFN = "http://schemas.android.com/apk/androidx.appfunctions"
    }
}
