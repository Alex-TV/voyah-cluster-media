package ru.voboost.clustermedia.media

/**
 * Picks which media session to mirror when several apps have one.
 */
object SessionSelector {
    /** Minimal view of a media session for selection. */
    data class Candidate(
        val packageName: String,
        val playing: Boolean,
    )

    /**
     * Returns the package to mirror: a playing session wins (the current one if it plays),
     * otherwise the current package stays while its session exists, otherwise the first candidate.
     * Candidates are expected in MediaSessionManager order (most recent first) and already filtered by config.
     */
    fun select(
        candidates: List<Candidate>,
        currentPackage: String?,
    ): String? {
        if (candidates.isEmpty()) return null
        val playing = candidates.filter { it.playing }
        if (playing.isNotEmpty()) {
            return playing.firstOrNull { it.packageName == currentPackage }?.packageName ?: playing.first().packageName
        }
        return candidates.firstOrNull { it.packageName == currentPackage }?.packageName ?: candidates.first().packageName
    }
}
