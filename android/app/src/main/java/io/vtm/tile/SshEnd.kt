package io.vtm.tile

internal enum class SshEndKind { CANCELLED, TRANSPORT, REMOTE_EXIT, FAILURE }

internal data class SshEnd(
    val kind: SshEndKind,
    val summary: String,
    val diagnostics: String
) {
    fun describe(primary: String? = null): String = listOfNotNull(primary ?: summary,
        summary.takeIf { primary != null && primary != summary }, diagnostics.takeIf { it.isNotBlank() }).joinToString("\n")
}

/** Bounded metadata only: callers must never pass SSH payloads or authentication values. */
internal class SshEvents {
    private val entries = ArrayDeque<String>()
    @Synchronized fun add(event: String) {
        if (entries.size == 32) entries.removeFirst()
        entries.addLast(event)
    }
    @Synchronized override fun toString() = entries.joinToString("\n")
}
