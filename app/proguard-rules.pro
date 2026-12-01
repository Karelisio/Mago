# Règles R8 de Mago. AndroidX (Room, WorkManager, Compose…), OkHttp et Firebase
# embarquent leurs propres règles consommateur ; on ne garde ici que ce qui
# dépend de notre code.

# Numéros de ligne lisibles dans les traces de crash.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# --- kotlinx.serialization ---------------------------------------------------
# La bibliothèque fournit des règles pour les cas standards ; on garde en plus
# les serializers générés de nos classes @Serializable (accès par réflexion
# via serializer<T>() / Companion).
-keepattributes *Annotation*, InnerClasses, Signature, RuntimeVisibleAnnotations, AnnotationDefault
-if @kotlinx.serialization.Serializable class com.karelisio.mago.**
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class com.karelisio.mago.** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class com.karelisio.mago.**
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

# --- Room ----------------------------------------------------------------------
# Implémentations générées (<Database>_Impl) instanciées par réflexion.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep @androidx.room.Entity class * { *; }

# --- Firebase Messaging --------------------------------------------------------
# Le service FCM est déclaré dans le manifest (gardé par AAPT) ; rien de plus.

# OkHttp : avertissements sur des plateformes TLS optionnelles absentes.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
