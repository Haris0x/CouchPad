package com.projectp.tvremote.discovery

/**
 * Retry bookkeeping for mDNS resolves, keyed by service name: a failed resolve (e.g.
 * `FAILURE_ALREADY_ACTIVE` when two discovery passes collide on older Android) is retried once,
 * then dropped until the service is announced again. Not thread-safe; callers synchronise.
 */
internal class ResolveRetries {
    private val retried = mutableSetOf<String>()

    /** A resolve of [serviceName] failed: true to retry it (once), false to drop it. */
    fun onFailed(serviceName: String): Boolean =
        if (retried.add(serviceName)) true else false.also { retried.remove(serviceName) }

    fun onResolved(serviceName: String) {
        retried.remove(serviceName)
    }

    fun onLost(serviceName: String) {
        retried.remove(serviceName)
    }
}
