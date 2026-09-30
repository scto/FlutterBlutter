package com.flutterblutter.ui

import com.flutterblutter.core.model.AnalysisInput

/**
 * Holds the most recently resolved input between the picker and the confirmation
 * screen. APK content:// URIs are not safely serializable into nav args, so they
 * pass through this short-lived holder keyed by a token.
 */
object InputHolder {
    private val map = mutableMapOf<String, AnalysisInput>()

    fun put(input: AnalysisInput): String {
        val key = java.util.UUID.randomUUID().toString()
        map[key] = input
        return key
    }

    fun take(key: String): AnalysisInput? = map.remove(key)

    fun clear() = map.clear()
}
