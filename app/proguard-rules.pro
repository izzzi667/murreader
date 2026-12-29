# Правила R8 для release-сборки MurReader.
# Модели данных сериализуются kotlinx.serialization в JSON и DataStore.

-keepattributes *Annotation*,InnerClasses,EnclosingMethod,Signature

# Сгенерированные сериализаторы и Companion у @Serializable-классов.
-keepclassmembers @kotlinx.serialization.Serializable class * {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.reader.app.data.** { *; }
-keep class com.reader.app.parser.** { *; }

# DataStore Preferences и protobuf-классы подключаются рефлексией.
-keep class androidx.datastore.** { *; }
-dontwarn androidx.datastore.**
