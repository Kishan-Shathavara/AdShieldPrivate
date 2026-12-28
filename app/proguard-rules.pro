# Room / WorkManager / services are referenced by the framework or reflection.
-keep class com.kishan.adshield.data.** { *; }
-keep class com.kishan.adshield.worker.** { *; }
-keep class com.kishan.adshield.receiver.** { *; }
-keep class com.kishan.adshield.vpn.AdBlockVpnService { *; }
-keep class com.kishan.adshield.accessibility.YouTubeAdSkipService { *; }
-keep class com.kishan.adshield.service.** { *; }
-keep class com.kishan.adshield.shizuku.** { *; }
-keep class rikka.shizuku.ShizukuProvider { *; }

# OkHttp optional TLS providers
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn javax.naming.**

# Strip verbose logging from release builds
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
    public static int i(...);
}
