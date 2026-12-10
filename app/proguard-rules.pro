# Telegram TV+ ProGuard / R8 Rules
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault

-keep class com.telegramplus.** { *; }
-keep class com.squareup.moshi.** { *; }
-keep class org.drinkless.tdlib.** { *; }
-keep class androidx.media3.** { *; }
-keep class androidx.room.** { *; }
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-keep class retrofit2.** { *; }
-keep class okhttp3.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class io.coil.** { *; }
-keep class kotlin.Metadata { *; }

-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

-keepclasseswithmembers class * {
    @com.squareup.moshi.JsonClass <methods>;
}

-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn retrofit2.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn kotlin.jvm.internal.**
