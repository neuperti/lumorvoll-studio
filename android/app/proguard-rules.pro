# kotlinx.serialization: keep generated serializers and Companion.serializer() accessors
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class de.neuperti.studiostats.**$$serializer { *; }
-keepclassmembers class de.neuperti.studiostats.** { *** Companion; }
-keepclasseswithmembers class de.neuperti.studiostats.** { kotlinx.serialization.KSerializer serializer(...); }
