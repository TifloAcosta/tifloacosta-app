package com.tifloacosta.nativeprototype

import java.net.URI

/** Keep recognition metadata ephemeral and retain the supplied Apple Music destination. */
internal data class NativeShazamMatch(val label: String, val appleMusicUrl: String?) {
    companion object {
        fun create(title: String?, artist: String?, appleMusicID: String?, appleMusicURL: String?): NativeShazamMatch? {
            val label = listOfNotNull(title, artist).filter(String::isNotBlank).joinToString(" — ").ifBlank { return null }
            val uri = appleMusicURL?.let { runCatching { URI(it) }.getOrNull() }
            val link = uri?.takeIf {
                it.scheme.equals("https", ignoreCase = true) &&
                    it.host.equals("music.apple.com", ignoreCase = true) &&
                    it.userInfo == null && (it.port == -1 || it.port == 443) &&
                    !it.path.isNullOrBlank() && it.path != "/"
            }?.toASCIIString()
            // Do not display Apple Music catalog matches without the corresponding supplied link.
            if ((!appleMusicID.isNullOrBlank() || !appleMusicURL.isNullOrBlank()) && link == null) return null
            return NativeShazamMatch(label, link)
        }
    }
}
