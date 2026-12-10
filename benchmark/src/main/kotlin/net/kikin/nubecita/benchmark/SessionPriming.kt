package net.kikin.nubecita.benchmark

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until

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
 * On the `production` flavor the device is already signed in and this is one
 * extra launch. It never fails the run: a device that cannot reach the feed is
 * reported, with the reason, by the test that follows.
 */
internal fun primeSession() {
    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    device.executeShellCommand(
        "am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $TARGET_PACKAGE/.MainActivity",
    )
    val feedLoaded = device.wait(Until.hasObject(By.res(POST_CARD_BODY_RES_ID)), PRIME_WAIT_MS)
    if (!feedLoaded) {
        Log.w(PRIME_TAG, "no post appeared within ${PRIME_WAIT_MS}ms of the priming launch; the session may not be stored yet")
    }
    device.executeShellCommand("am force-stop $TARGET_PACKAGE")
}

private const val PRIME_TAG = "NubecitaBenchPrime"
private const val PRIME_WAIT_MS: Long = 30_000
