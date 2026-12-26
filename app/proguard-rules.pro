# WebRTC is driven from native code through JNI: keep every class and member as-is.
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**
# OkHttp optional platform integrations
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# Services/activities/receivers are referenced from the manifest (kept by AGP), keep our accessibility entry point explicitly.
-keep class com.nj.linktogether.svc.** { *; }
