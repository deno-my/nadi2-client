package com.nadi2.client.data.thread

import com.nadi2.client.core.Nadi2Error

/** Something done in a chat that did not work, and why. */
data class FailedAction(val kind: Kind, val error: Nadi2Error) {
    /** [PINS_FULL]: as many messages are pinned as a chat takes. */
    enum class Kind { REACT, STOP, STOP_HELPER, RETRY, PIN, UNPIN, PINS_FULL, SKIP_IMAGE }
}
