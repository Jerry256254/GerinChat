package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentJobSnapshot
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.isValidAgentJobId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/** One server job. Rows are retained independently until that exact job terminates. */
data class ActiveAgentJob(
    val linkId: String,
    val jobId: String,
    val messageId: String,
    val messageSeq: Long,
    val state: String,
    val code: String? = null,
    val stopUnconfirmed: Boolean = false,
) {
    val stopVisible: Boolean
        get() = stopUnconfirmed || state in GerinAgentContract.ACTIVE_JOB_STATES
}

/** The same newest visible job is rendered by UI and verified again by repository. */
fun List<ActiveAgentJob>.currentStopJob(): ActiveAgentJob? = lastOrNull { it.stopVisible }

fun List<ActiveAgentJob>.stopJobForClick(jobId: String): ActiveAgentJob? =
    firstOrNull { it.jobId == jobId && it.stopUnconfirmed }
        ?: currentStopJob()?.takeIf { it.jobId == jobId }

/** Idempotent message receipts must never erase an existing unconfirmed-stop retry. */
fun List<ActiveAgentJob>.applyReceiptJob(receiptJob: ActiveAgentJob): List<ActiveAgentJob> {
    if (firstOrNull { it.jobId == receiptJob.jobId }?.stopUnconfirmed == true) return this
    val remaining = filterNot { it.jobId == receiptJob.jobId }
    return if (receiptJob.state in GerinAgentContract.ACTIVE_JOB_STATES) {
        (remaining + receiptJob).sortedWith(compareBy<ActiveAgentJob> { it.messageSeq }.thenBy { it.jobId })
    } else {
        remaining
    }
}

/**
 * Reconciles the shared queue onto the link that is observing it locally.
 * A successful GET /jobs is authoritative for ordinary jobs; an explicit
 * unconfirmed Stop is retained until its own retry succeeds.
 */
fun reconcileSharedAgentJobs(
    localLinkId: String,
    conversationId: String,
    retained: List<ActiveAgentJob>,
    snapshots: List<AgentJobSnapshot>,
    messageSeqFor: (String) -> Long,
): List<ActiveAgentJob> {
    if (snapshots.map { it.jobId }.distinct().size != snapshots.size) {
        throw AgentContractException("Duplicate shared job id")
    }
    snapshots.forEach { snapshot ->
        if (snapshot.conversationId != conversationId || snapshot.messageId.isBlank() ||
            !isValidAgentJobId(snapshot.jobId)
        ) {
            throw AgentContractException("Shared job belongs to a different conversation")
        }
    }
    val previousById = retained.associateBy { it.jobId }
    val snapshotIds = snapshots.mapTo(HashSet()) { it.jobId }
    val reconciled = snapshots.mapNotNull { snapshot ->
        val previous = previousById[snapshot.jobId]
        val seq = maxOf(previous?.messageSeq ?: 0L, messageSeqFor(snapshot.messageId))
        when {
            previous?.stopUnconfirmed == true -> previous.copy(
                linkId = localLinkId,
                messageSeq = seq,
                state = if (snapshot.state == "chyba" && snapshot.code == "E_ZRUSENO") {
                    snapshot.state
                } else {
                    previous.state
                },
                code = if (snapshot.state == "chyba" && snapshot.code == "E_ZRUSENO") {
                    snapshot.code
                } else {
                    previous.code
                },
            )
            snapshot.active -> ActiveAgentJob(
                linkId = localLinkId,
                jobId = snapshot.jobId,
                messageId = snapshot.messageId,
                messageSeq = seq,
                state = snapshot.state,
                code = snapshot.code,
            )
            else -> null
        }
    }
    val unconfirmedMissing = retained.filter { it.stopUnconfirmed && it.jobId !in snapshotIds }
    return (reconciled + unconfirmedMissing).sortedWith(
        compareBy<ActiveAgentJob> { it.messageSeq }.thenBy { it.jobId },
    )
}

/** At most two GETs: current job first, then a rotating peer so failures cannot starve the queue. */
fun List<ActiveAgentJob>.reconciliationTargets(cursor: Int): Pair<List<ActiveAgentJob>, Int> {
    val ordered = sortedWith(compareBy<ActiveAgentJob> { it.messageSeq }.thenBy { it.jobId })
    if (ordered.isEmpty()) return emptyList<ActiveAgentJob>() to 0
    val current = ordered.currentStopJob()
    val others = ordered.filter { it.jobId != current?.jobId }
    val safeCursor = cursor.coerceAtLeast(0)
    val targets = buildList {
        if (current != null) add(current)
        if (others.isNotEmpty()) add(others[safeCursor % others.size])
    }
    val nextCursor = if (others.isEmpty()) 0 else (safeCursor % others.size + 1) % others.size
    return targets to nextCursor
}

/** Pure codec kept separate from Android prefs so queue restoration is JVM-testable. */
object ActiveAgentJobCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(jobs: List<ActiveAgentJob>): String {
        validate(jobs)
        return JsonArray(
            jobs.sortedWith(compareBy<ActiveAgentJob> { it.messageSeq }.thenBy { it.jobId }).map { job ->
                JsonObject(
                    buildMap {
                        put("linkId", JsonPrimitive(job.linkId))
                        put("jobId", JsonPrimitive(job.jobId))
                        put("messageId", JsonPrimitive(job.messageId))
                        put("messageSeq", JsonPrimitive(job.messageSeq))
                        put("state", JsonPrimitive(job.state))
                        if (job.code != null) put("code", JsonPrimitive(job.code))
                        put("stopUnconfirmed", JsonPrimitive(job.stopUnconfirmed))
                    },
                )
            },
        ).toString()
    }

    fun decode(linkId: String, value: String): List<ActiveAgentJob> = runCatching {
        val array = json.parseToJsonElement(value) as? JsonArray
            ?: throw AgentContractException("Expected an active job array")
        val jobs = array.map { element ->
            val obj = element as? JsonObject ?: throw AgentContractException("Invalid active job")
            ActiveAgentJob(
                linkId = obj.string("linkId") ?: throw AgentContractException("Active job link is missing"),
                jobId = obj.string("jobId") ?: throw AgentContractException("Active job id is missing"),
                messageId = obj.string("messageId") ?: throw AgentContractException("Active message id is missing"),
                messageSeq = obj.long("messageSeq") ?: throw AgentContractException("Active message seq is missing"),
                state = obj.string("state") ?: throw AgentContractException("Active job state is missing"),
                code = obj.string("code"),
                stopUnconfirmed = obj.bool("stopUnconfirmed")
                    ?: throw AgentContractException("Active job stop flag is missing"),
            )
        }
        validate(jobs)
        if (jobs.any { it.linkId != linkId }) throw AgentContractException("Active job link mismatch")
        jobs.sortedWith(compareBy<ActiveAgentJob> { it.messageSeq }.thenBy { it.jobId })
    }.getOrElse { throw AgentContractException("Invalid active job metadata") }

    private fun validate(jobs: List<ActiveAgentJob>) {
        if (jobs.map { it.jobId }.distinct().size != jobs.size) {
            throw AgentContractException("Duplicate active job id")
        }
        jobs.forEach { job ->
            if (job.linkId.isBlank() || !isValidAgentJobId(job.jobId) || job.messageId.isBlank() ||
                job.messageSeq < 0L || job.state !in GerinAgentContract.JOB_STATES ||
                (job.stopUnconfirmed && (job.state != "chyba" || job.code != "E_ZRUSENO"))
            ) {
                throw AgentContractException("Invalid active job")
            }
        }
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
            ?.takeIf { it.isNotBlank() }

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.let { runCatching { it.jsonPrimitive.content.toLong() }.getOrNull() }

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.let { runCatching { it.jsonPrimitive.content.toBooleanStrict() }.getOrNull() }
}
