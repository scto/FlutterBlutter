# ============================================================================
# FlutterBlutter ProGuard / R8 rules
# ============================================================================
# The release build enables minification (isMinifyEnabled) and resource
# shrinking (isShrinkResources). These rules keep the handful of things R8
# cannot see statically: the JNI bridge, native methods, and anything loaded
# by reflection.

# ----------------------------------------------------------------------------
# 1. JNI bridge — native method names must survive obfuscation because the
#    .so looks them up by exact signature (Java_<class>_<method>).
# ----------------------------------------------------------------------------
-keepclasseswithmembernames class * {
    native <methods>;
}
# Keep the JNI bridge object and its companion so the @JvmStatic external
# methods resolve by their original names.
-keep class com.flutterblutter.engine.jni.NativeBridge { *; }
-keep class com.flutterblutter.engine.jni.NativeBridge$* { *; }
-keepclassmembers class com.flutterblutter.engine.jni.NativeBridge {
    public static ** nativeAnalyze(...);
    public static ** nativeEngineVersion();
}

# ----------------------------------------------------------------------------
# 2. Domain model — the core/model classes are serialized to/from JSON by
#    JsonTaskStore and referenced across module boundaries. Even though the
#    serialization uses explicit getString/put (not reflection), we keep the
#    classes and their public members to avoid any cross-module surprises.
# ----------------------------------------------------------------------------
-keep class com.flutterblutter.core.model.** { *; }

# ----------------------------------------------------------------------------
# 3. Application class & entry points — the framework instantiates these by
#    name (AndroidManifest / ComponentActivity).
# ----------------------------------------------------------------------------
-keep class com.flutterblutter.FlutterBlutterApp { *; }
-keep class com.flutterblutter.MainActivity { *; }
-keep class com.flutterblutter.analysis.AnalysisService { *; }

# ----------------------------------------------------------------------------
# 4. Standard Android/Compose/Kotlin guards.
# ----------------------------------------------------------------------------
# Annotations.
-keep,allowobfuscation @interface androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }

# Kotlin metadata — keep the annotation so Kotlin reflection and serialization
# interop keep working.
-keepattributes Kotlin*Runtime*,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,Signature,InnerClasses,EnclosingMethod

# Compose runtime is handled by AGP, but keep lambdas referenced from the
# compiler-generated groups just in case.
-dontwarn androidx.compose.**

# kotlinx.coroutines — keep internal helpers accessed via reflection.
-dontwarn kotlinx.coroutines.**

# R8 sometimes complains about missing referenced classes from optional deps.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
