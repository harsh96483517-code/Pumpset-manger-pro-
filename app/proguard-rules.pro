# R8 rules for PumpSet Manager Pro.
# Glasmio ships its own consumer rules (the native liquid-menu class is kept automatically).
# The app itself uses no reflection, so no app classes need -keep rules: the database, JSON,
# PDF and backup code are plain Kotlin, and screens are reached through direct calls.

# Readable crash reports from release builds (stack traces can be de-obfuscated with mapping.txt).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Optional annotation / tooling classes that libraries reference but never need at runtime.
-dontwarn org.jetbrains.annotations.**
-dontwarn javax.annotation.**
