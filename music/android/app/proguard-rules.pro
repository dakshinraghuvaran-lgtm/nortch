-dontwarn org.jetbrains.annotations.**
# AnyAscii (lyrics in English letters) finds its data files by its own package name.
-keepnames class com.anyascii.AnyAscii
# Compose asks before every piece of the screen whether somebody is measuring it. Nobody is.
-assumenosideeffects public class androidx.compose.runtime.ComposerKt {
    boolean isTraceInProgress();
    void traceEventStart(...);
    void traceEventEnd(...);
}
