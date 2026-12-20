# WDTECH TV - Regras R8 / ProGuard (Seguras para Gson, Media3, OkHttp, Coil e Views customizadas)

-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod

# Preserva todos os modelos serializáveis e Gson (WatchProgress, Channel, VodItem, etc.)
-keep class com.mytv.app.model.** { *; }
-keep class com.mytv.app.data.WatchProgress { *; }
-keep class com.mytv.app.data.XtreamAccountStatus { *; }
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

# Preserva Views customizadas instanciadas via XML (SplashEffectsView)
-keep class com.mytv.app.ui.** { *; }

# Gson
-keep class com.google.gson.** { *; }
-keep class * extends com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# Media3 / ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# OkHttp / Okio / Conscrypt
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Coil
-keep class coil.** { *; }
-dontwarn coil.**

# Leanback
-keep class androidx.leanback.** { *; }
-dontwarn androidx.leanback.**
