package com.carriez.flutter_hbb

/**
 * NextPOS: who may call the support app's private service (NXTPOSV2-358).
 *
 * The list is built in from `nextpos/android-callers.txt`: each NextPOS app's package name and
 * the SHA-256 of its release signing certificate. A caller must be listed, and every certificate
 * it's signed with must be one listed for it. Anything else is refused.
 */
object NextposCallers {
    const val NEXTPOS_PACKAGE = "ca.nextpos.pos"

    private val HEX64 = Regex("^[0-9a-f]{64}$")

    /** Reads "package=sha256" lines; `#` starts a comment; anything malformed is dropped. */
    fun parse(text: String): Map<String, Set<String>> {
        val out = mutableMapOf<String, MutableSet<String>>()
        for (raw in text.split('\n', ';')) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val parts = line.split('=')
            if (parts.size != 2) continue
            val pkg = parts[0].trim()
            val cert = parts[1].trim().lowercase().replace(":", "")
            if (pkg.isEmpty() || !HEX64.matches(cert)) continue
            out.getOrPut(pkg) { mutableSetOf() }.add(cert)
        }
        return out
    }

    /** True when `pkg` is listed and it's signed only with certificates listed for it. */
    fun isAllowed(allowed: Map<String, Set<String>>, pkg: String?, certs: List<String>): Boolean {
        if (pkg == null) return false
        val listed = allowed[pkg] ?: return false
        return certs.isNotEmpty() && certs.all { it.lowercase() in listed }
    }

    /**
     * The app in charge, from the listed apps installed with the right certificate: NextPOS if
     * it's there, otherwise the one screen app. None when two screen apps are there.
     */
    fun inCharge(verifiedInstalled: Set<String>): String? {
        if (NEXTPOS_PACKAGE in verifiedInstalled) return NEXTPOS_PACKAGE
        return verifiedInstalled.singleOrNull()
    }
}
