# Called from native code by name.
-keep class io.github.rostgram.core.Rost { *; }
-keep class org.torproject.jni.** { *; }
-keep class io.github.pytgcalls.** { *; }
-keep class org.webrtc.** { *; }
-keep class org.jni_zero.** { *; }
-keep class J.N { *; }
-dontwarn org.webrtc.**
-dontwarn org.jni_zero.**
