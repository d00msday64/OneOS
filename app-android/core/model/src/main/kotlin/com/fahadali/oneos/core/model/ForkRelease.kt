package com.fahadali.oneos.core.model

/**
 * Unofficial (Tab S8 fork, 2026-12-09): the fork's own update notice. The upstream updater (AppUpdate) would
 * install upstream's APK and drop the fork's tablet patches, so it is off; instead the app reads the fork's
 * release list and, when a newer Tab S8 release is out, Home links to its page (nothing is downloaded or installed).
 *
 * A fork release is tagged `v<version>-tab-s8.<n>` and built with `-Poneos.forkRelease=<n>` (BuildConfig.FORK_RELEASE);
 * a build without it (0, test builds) does not check.
 */
data class ForkRelease(val number: Int, val tag: String, val url: String) {
    /** The version as shown on Home, e.g. "0.5.64-tab-s8.3". */
    val versionName: String get() = tag.removePrefix("v")

    companion object {
        const val REPOSITORY = "d00msday64/OneOS"
        const val API_URL = "https://api.github.com/repos/$REPOSITORY/releases?per_page=30"
        const val PAGE_PREFIX = "https://github.com/$REPOSITORY/releases/tag/"
        private val TAG = Regex("^v[0-9]{1,3}(\\.[0-9]{1,3}){1,3}-tab-s8\\.([0-9]{1,4})$")

        /** The release a tag names, or null when it is no Tab S8 fork release. */
        fun of(tag: String): ForkRelease? {
            val m = TAG.matchEntire(tag.trim()) ?: return null
            val n = m.groupValues[2].toIntOrNull() ?: return null
            return ForkRelease(n, tag.trim(), PAGE_PREFIX + tag.trim())
        }

        /** The newest fork release among [tags] (drafts left out by the caller), or null. */
        fun newest(tags: List<String>): ForkRelease? = tags.mapNotNull { of(it) }.maxByOrNull { it.number }

        /** The release to offer a build numbered [current]: newer than it, and only for a fork release build. */
        fun offer(tags: List<String>, current: Int): ForkRelease? =
            if (current <= 0) null else newest(tags)?.takeIf { it.number > current }
    }
}
