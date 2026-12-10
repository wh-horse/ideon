# Keep kotlinx.serialization serializers generated at compile time
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt

# Keep Ideon serializable models for ICF 1.0 / Block JSON / OTA updater
-keep class app.ideon.core.model.** { *; }
-keepclassmembers class app.ideon.core.model.** { *; }
-keep class app.ideon.update.** { *; }
-keepclassmembers class app.ideon.update.** { *; }
