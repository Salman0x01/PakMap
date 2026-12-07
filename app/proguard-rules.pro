# PakMap release shrink rules.

# VTM loads themes, shaders and renderers reflectively / via JNI.
-keep class org.oscim.** { *; }
-dontwarn org.oscim.**

# VTM SVG theme symbols.
-keep class com.caverock.androidsvg.** { *; }
-dontwarn com.caverock.androidsvg.**

# java.util.logging used by VTM.
-dontwarn java.lang.management.**

# BRouter (routing engine) loads profiles/expressions by name.
-keep class btools.** { *; }
-dontwarn btools.**

