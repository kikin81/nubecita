package net.kikin.nubecita.testing

import androidx.navigation3.runtime.NavKey
import java.io.File
import java.lang.reflect.Modifier
import java.util.jar.JarFile

/**
 * Every concrete `NavKey` under `net.kikin.nubecita` in the app's runtime
 * (non-test) classpath. `NavKey` is not sealed across modules, so tests that
 * must decide something for every route (its screen_view, whether a guest may
 * open it) use this to fail when a new route appears undecided.
 */
internal fun navKeyClassNamesOnClasspath(): Set<String> {
    val loader = NavKeyScan::class.java.classLoader
    return System
        .getProperty("java.class.path")
        .split(File.pathSeparator)
        .filterNot { NavKeyScan.TEST_OUTPUT.containsMatchIn(it) }
        .flatMap { classNames(File(it)) }
        .mapNotNull { name -> runCatching { Class.forName(name, false, loader) }.getOrNull() }
        .filter { NavKey::class.java.isAssignableFrom(it) && !it.isInterface && !Modifier.isAbstract(it.modifiers) }
        .map { it.name }
        .toSet()
}

private fun classNames(entry: File): List<String> =
    when {
        entry.isDirectory ->
            File(entry, NavKeyScan.PACKAGE_PATH)
                .takeIf { it.isDirectory }
                ?.walkTopDown()
                ?.filter { it.isFile && it.name.endsWith(".class") }
                ?.map { it.relativeTo(entry).invariantSeparatorsPath }
                ?.toList()
                .orEmpty()
        entry.isFile && entry.name.endsWith(".jar") ->
            JarFile(entry).use { jar ->
                jar
                    .entries()
                    .asSequence()
                    .map { it.name }
                    .filter { it.startsWith(NavKeyScan.PACKAGE_PATH) && it.endsWith(".class") }
                    .toList()
            }
        else -> emptyList()
    }.map { it.removeSuffix(".class").replace('/', '.') }
        // Keep nested routes (Outer$Route) so they can't escape the check; drop only
        // anonymous / lambda / synthetic classes, whose last segment starts with a digit.
        .filterNot { name -> name.substringAfterLast('$').let { it.isEmpty() || it.first().isDigit() } }

private object NavKeyScan {
    const val PACKAGE_PATH = "net/kikin/nubecita/"

    // Test output dirs/jars hold test-only fake routes; production routes only.
    val TEST_OUTPUT = Regex("(?i)unittest|/test/|test-classes")
}
