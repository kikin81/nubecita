package net.kikin.nubecita.core.drafts.internal

import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.viewerDidOrNull
import net.kikin.nubecita.core.common.coroutines.runCatchingCancellable
import net.kikin.nubecita.core.common.session.SessionClearable
import timber.log.Timber
import javax.inject.Inject

/**
 * On an explicit sign-out, removes the account's draft images from the device
 * and forgets the drafts that were listed for it. The drafts themselves stay on
 * the account; after signing back in they are listed again, with their images
 * shown as no longer on this device.
 *
 * This only runs for a deliberate sign-out. A session that is lost on its own
 * leaves the images in place, so they are still there after signing back in.
 * It runs before the session is revoked, while the DID is still readable.
 */
internal class DraftMediaSessionClearable
    @Inject
    constructor(
        private val sessionStateProvider: SessionStateProvider,
        private val imageStore: DraftImageStore,
        private val repository: DefaultDraftRepository,
    ) : SessionClearable {
        override suspend fun clearSession() {
            val did = sessionStateProvider.viewerDidOrNull
            if (did != null) {
                // Best effort: a file that can't be removed must not block sign-out.
                runCatchingCancellable { imageStore.clearAccount(did) }
                    .onFailure { Timber.tag(TAG).w(it, "Couldn't remove draft images on sign-out") }
            }
            repository.forget()
        }

        private companion object {
            const val TAG = "DraftImages"
        }
    }
