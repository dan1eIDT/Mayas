# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Сохранить все ViewModel
-keep class * extends androidx.lifecycle.ViewModel { *; }

# Сохранить правила для Compose
-keepattributes *Annotation*
-keepclassmembers class ** {
    @androidx.compose.runtime.Composable *;
}

# ---- Mayas ----
# Свой код не трогаем (Firestore POJO, Room, kotlinx.serialization, рефлексия).
# Раньше тут стояло "-keep class !...Configtebeblat.**", что на деле сохраняло ВСЕ классы
# (включая все библиотеки) и полностью отключало сжатие R8.
-keep class !com.dan1eidtj.mayas.Configtebeblat.**, com.dan1eidtj.mayas.** { *; }
-keep class com.dan1eidtj.** { *; }

# JNI: нативные библиотеки ищут эти классы по имени
-keep class org.webrtc.** { *; }
-keep class io.github.webrtc_sdk.** { *; }
-keepclasseswithmembernames class * { native <methods>; }

# Firestore модели
-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, *Annotation*

# kotlinx.serialization
-keepclassmembers class **$$serializer { *; }
-keepclasseswithmembers class ** { kotlinx.serialization.KSerializer serializer(...); }

# Ktor / OkHttp / прочее: необязательные зависимости, которых нет на Android
-dontwarn java.lang.management.**
-dontwarn org.slf4j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn com.yandex.**
