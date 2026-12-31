package net.kikin.nubecita.benchmark

import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/**
 * Launches the app once, waits for the feed's first post, and stops the app
 * again — so that what is measured or profiled afterwards is a launch that
 * *reads* the stored session.
 *
 * The bench build never signs in. Its first launch after an install creates a
 * session and saves it through the production encrypted store
 * (`BenchOAuthSessionStore` in `:core:auth`): Tink generates a keyset, the
 * Android Keystore creates its master key, and DataStore writes the file. Every
 * later launch finds the file and decrypts it, which is what a signed-in user's
 * cold start does. Calling this first keeps the one launch that writes out of
 * the numbers and out of the startup profile.
 *
 * The first post only appears once the timeline request has been answered, and
 * that request cannot be built without the session, so the post is the signal
 * that the session is on disk.
 *
 * That first launch is also the one that asks for the notification permission
 * (Android 13+). Back closes the prompt without answering it, so a signed-in
 * device keeps its setting, and the app does not ask again.
 *
 * On the `production` flavor the device is already signed in and this is one
 * extra launch. It never fails the run: a device that cannot reach the feed is
 * reported, with the reason, by the test that follows.
 */
internal fun primeSession() {
    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    device.executeShellCommand(
        "am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $TARGET_PACKAGE/.MainActivity",
    )
    val feedLoaded = device.waitForFirstPost()
    if (!feedLoaded) {
        Log.w(PRIME_TAG, "no post appeared within ${PRIME_WAIT_MS}ms of the priming launch; the session may not be stored yet")
    }
    device.executeShellCommand("am force-stop $TARGET_PACKAGE")
}

/** The prompt is a window of its own, so the feed cannot be found until it closes. */
private fun UiDevice.waitForFirstPost(): Boolean {
    val deadline = SystemClock.uptimeMillis() + PRIME_WAIT_MS
    while (SystemClock.uptimeMillis() < deadline) {
        if (hasObject(By.res(PERMISSION_PROMPT_RES))) pressBack()
        if (wait(Until.hasObject(By.res(POST_CARD_BODY_RES_ID)), PRIME_POLL_MS)) return true
    }
    return false
}

private val PERMISSION_PROMPT_RES: Pattern = Pattern.compile(".*:id/permission_message")
private const val PRIME_TAG = "NubecitaBenchPrime"
private const val PRIME_WAIT_MS: Long = 30_000
private const val PRIME_POLL_MS: Long = 1_000
