# Compose, Coil and ExifInterface ship their own keep rules.
-dontwarn okhttp3.**
-dontwarn okio.**

# Enhance: the native code looks these up by name.
-keep class com.blackout.gallery.enhance.Upscaler { native <methods>; }
-keep interface com.blackout.gallery.enhance.Upscaler$Progress { *; }
