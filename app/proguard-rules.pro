# Reglas R8 / ProGuard para GPS ANTHI

# Mantener metadatos útiles para diagnóstico y anotaciones
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# 1. Módulo Xposed / LSPosed (punto de entrada declarado en assets/xposed_init)
-keep class com.example.xposed.GpsAnthiXposedModule {
    public <init>();
    public void handleLoadPackage(...);
}
-keep class com.example.xposed.XposedHookStatus {
    public static *;
}
-keep class com.example.xposed.XposedHookStatus$* { *; }
-keep class com.example.xposed.XposedStateBridge { *; }
-keep class com.example.xposed.XposedSpoofSnapshot { *; }
-keep class de.robv.android.xposed.** { *; }
-dontwarn de.robv.android.xposed.**

# 2. osmdroid (OpenStreetMap, fuentes de teselas, overlays y caché)
-keep class org.osmdroid.** { *; }
-keepclassmembers class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**
-dontwarn org.slf4j.**

# 3. libsu (únicamente usado cuando el usuario elige Modo Root su)
-keep class com.topjohnwu.superuser.** { *; }
-dontwarn com.topjohnwu.superuser.**

# 4. Firebase / Firestore / Credential Manager (@Keep DTOs)
-keep class com.example.access.** { *; }
-keepclassmembers class com.example.access.** { *; }
-keep class androidx.credentials.** { *; }
-dontwarn com.google.errorprone.annotations.**

# 5. Retrofit / OkHttp / Moshi
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-keep,allowobfuscation,allowshrinking class * extends retrofit2.Call
-keep,allowobfuscation,allowshrinking class * extends retrofit2.Response
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-keep class *JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
}
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# 6. Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**
