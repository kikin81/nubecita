package net.kikin.nubecita.screenshots

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Moves the wearer's head in the Android XR emulator, so that a capture can be taken from further
 * back than the panels are placed for reading. Only the emulator's gRPC endpoint can do that (its
 * console and adb have no command for it), on the host, which an emulator reaches as 10.0.2.2.
 *
 * The one call used is `EmulatorController.streamInputEvent` with an `xr_head_movement_event`, from
 * `emulator_controller.proto` in the SDK's emulator folder. It is written out here because a gRPC
 * client and generated classes would be a lot of dependency for one message.
 *
 * @param control `<port>,<token>`, from the emulator's discovery file (`adb emu avd discoverypath`).
 */
internal class XrEmulatorHead(
    control: String,
) {
    private val port = control.substringBefore(',')
    private val token = control.substringAfter(',')
    private val client = OkHttpClient.Builder().protocols(listOf(Protocol.H2_PRIOR_KNOWLEDGE)).build()

    /** Move [meters] away from what the head is facing after a launch; negative moves closer. */
    fun stepBack(meters: Float) {
        val request =
            Request
                .Builder()
                .url("http://10.0.2.2:$port/android.emulation.control.EmulatorController/streamInputEvent")
                .header("authorization", "Bearer $token")
                .header("te", "trailers")
                .post(headMovement(meters).toRequestBody("application/grpc".toMediaType()))
                .build()
        client.newCall(request).execute().use { response ->
            response.body.bytes()
            // A refused call has its status in the headers, an accepted one in the trailers.
            val status = response.header("grpc-status") ?: response.trailers()["grpc-status"]
            check(status == "0") { "The emulator refused to move the head: status $status, ${response.header("grpc-message")}" }
        }
    }

    /** `InputEvent { xr_head_movement_event = 11 { delta_z = 3 } }` in a gRPC frame. */
    private fun headMovement(meters: Float): ByteArray {
        val message = ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN)
        message
            .put(0x5a)
            .put(5)
            .put(0x1d)
            .putFloat(meters)
        return ByteBuffer
            .allocate(12)
            .put(0)
            .putInt(7)
            .put(message.array())
            .array()
    }
}
