// Top-level build file. Plugins declared here, applied per-module.
// DI is manual (no Hilt/kapt); persistence is file-backed JSON (no Room compiler).
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.compose.compiler) apply false
}
