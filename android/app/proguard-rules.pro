# Nortch: keep services/receivers named in the manifest (R8 does by default) and
# nothing reflective beyond that. Compose and coroutines ship their own rules.
-dontwarn org.jetbrains.annotations.**

# AnyAscii (lyrics in English letters) finds its data files by its own package name.
-keepnames class com.anyascii.AnyAscii
