# The torrent engine talks to its native library by class, field and method name (JNI),
# so these names must stay as they are.
-keep class org.libtorrent4j.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
-dontwarn org.libtorrent4j.**
