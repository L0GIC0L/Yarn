# yt-dlp's wrapper reads its answers with Jackson and finds commons-compress by name.
-keep class com.yausername.** { *; }
-keep class org.apache.commons.compress.archivers.zip.** { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn java.beans.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn org.w3c.dom.bootstrap.**
# Its native half looks these up by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
