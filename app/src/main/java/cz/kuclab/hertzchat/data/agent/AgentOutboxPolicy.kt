package cz.kuclab.hertzchat.data.agent

/** Local retry boundary shared by the Room query mirror and UI state mapping. */
fun isRetryableAgentOutbox(state: String, lastErrorCode: String?): Boolean = when (state) {
    "PENDING", "SENDING" -> true
    "FAILED" -> lastErrorCode != "LINK_REPLACED" && lastErrorCode != "ACCOUNT_ISOLATED"
    else -> false
}
