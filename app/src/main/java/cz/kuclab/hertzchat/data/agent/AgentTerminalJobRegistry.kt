package cz.kuclab.hertzchat.data.agent

/**
 * Bounded terminal-job tombstones. A final main-channel event can arrive before
 * GET /jobs stops listing that job; without this registry the supplementary job
 * stream would be relaunched and typing/drafts would flicker back over the final.
 */
class AgentTerminalJobRegistry(private val capacity: Int = 256) {
    init {
        require(capacity > 0)
    }

    private val entries = LinkedHashMap<String, String>()

    @Synchronized
    fun mark(linkId: String, jobId: String) {
        if (linkId.isBlank() || jobId.isBlank()) return
        val key = key(linkId, jobId)
        entries.remove(key)
        entries[key] = jobId
        while (entries.size > capacity) {
            val oldest = entries.keys.iterator()
            if (!oldest.hasNext()) break
            oldest.next()
            oldest.remove()
        }
    }

    @Synchronized
    fun isTerminated(linkId: String, jobId: String): Boolean =
        entries.containsKey(key(linkId, jobId))

    @Synchronized
    fun idsForLink(linkId: String): Set<String> =
        entries.entries.mapNotNull { (key, jobId) ->
            jobId.takeIf { key.startsWith("${linkId.length}:$linkId:") }
        }.toCollection(linkedSetOf())

    @Synchronized
    fun replaceForLink(linkId: String, jobIds: Set<String>) {
        val prefix = "${linkId.length}:$linkId:"
        entries.keys.removeAll { it.startsWith(prefix) }
        jobIds.forEach { mark(linkId, it) }
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    private fun key(linkId: String, jobId: String): String =
        "${linkId.length}:$linkId:$jobId"
}

fun filterTerminatedAgentJobs(
    jobs: List<ActiveAgentJob>,
    linkId: String,
    registry: AgentTerminalJobRegistry,
): List<ActiveAgentJob> = jobs.filter {
    it.linkId == linkId && !registry.isTerminated(linkId, it.jobId)
}
