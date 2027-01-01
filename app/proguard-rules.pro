# Правила R8 для release-сборки MurReader.
# Модели данных сериализуются kotlinx.serialization в JSON и DataStore.

-keepattributes *Annotation*,InnerClasses,EnclosingMethod,Signature

# Только сериализуемые модели и их сгенерированные сериализаторы:
# остальные классы data/parser минифицируются как обычно.
-keepclassmembers @kotlinx.serialization.Serializable class * {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.reader.app.**$$serializer {
    *;
}
-keepclasseswithmembers class com.reader.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers enum com.reader.app.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# DataStore Preferences и protobuf-классы подключаются рефлексией.
-keep class androidx.datastore.** { *; }
-dontwarn androidx.datastore.**

# Google Cast создаёт поставщик настроек по имени из манифеста.
-keep class com.reader.app.ui.ReaderCastOptions { public <init>(); }
