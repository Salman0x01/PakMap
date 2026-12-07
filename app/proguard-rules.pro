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


# Online map: Mapbox vector tile decoding (vtm-mvt). protobuf-java reads generated message
# classes reflectively; slf4j is an optional logging binding that isn't shipped.
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.protobuf.**
-keep class edu.colorado.cires.cmg.mvt.** { *; }
-keep class org.locationtech.jts.** { *; }
-dontwarn org.locationtech.jts.**
-dontwarn org.slf4j.impl.StaticLoggerBinder
-dontwarn org.slf4j.**
