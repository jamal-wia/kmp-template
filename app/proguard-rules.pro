# ──────────────────────────────────────────────────────────────────────────
# ProGuard / R8 rules for the :app release build.
#
# Most third-party libraries used here (Compose Multiplatform, Decompose,
# Essenty, Ktor, Koin 4.x, Room, the kmptoolkit-* modules, AndroidX Lifecycle/
# Activity) ship their own consumer ProGuard rules and need no extra keep
# directives.
#
# The rules below are belt-and-braces for kotlinx.serialization, which the
# project relies on heavily — every Decompose ScreenConfig is @Serializable
# and gets serialized into the navigation stack at runtime. Stripping their
# generated $serializer companions would break navigation restoration.
# ──────────────────────────────────────────────────────────────────────────

# Keep annotation metadata required by kotlinx.serialization and similar.
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes RuntimeInvisibleAnnotations, RuntimeInvisibleParameterAnnotations
-keepattributes AnnotationDefault, Signature, InnerClasses, EnclosingMethod

# ── kotlinx.serialization (canonical rules from the library README) ──
# https://github.com/Kotlin/kotlinx.serialization#android

# Keep `Companion` object fields of serializable classes.
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

# Keep `serializer()` on companion objects (both default and named) of serializable classes.
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep `INSTANCE.serializer()` of serializable singleton objects (used by
# data objects in sealed ScreenConfig hierarchies, e.g. SampleListScreenConfig).
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
