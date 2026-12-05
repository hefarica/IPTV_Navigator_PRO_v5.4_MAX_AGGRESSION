package dev.venice.ottshim

/** In-process observation only. Never sends channel identity or credentials to the network. */
object OttMediaEvidence {
    @Volatile var listener: ((String?, String?) -> Unit)? = null

    fun publish(mediaId: String?, title: String?) {
        runCatching { listener?.invoke(mediaId, title) }
    }
}
