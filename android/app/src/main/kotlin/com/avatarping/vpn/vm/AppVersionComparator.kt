package com.avatarping.vpn.vm

internal object AppVersionComparator {
    fun isNewer(latest: String, current: String): Boolean {
        fun parts(version: String): List<Int>? {
            val normalized = version.removePrefix("v").removePrefix("V")
                .substringBefore('-').substringBefore('+')
            val numbers = normalized.split('.').map { it.toIntOrNull() ?: return null }
            return numbers.takeIf { it.isNotEmpty() }
        }

        val latestParts = parts(latest) ?: return false
        val currentParts = parts(current) ?: return false
        for (index in 0 until maxOf(latestParts.size, currentParts.size)) {
            val comparison = (latestParts.getOrElse(index) { 0 }).compareTo(currentParts.getOrElse(index) { 0 })
            if (comparison != 0) return comparison > 0
        }
        return false
    }
}
