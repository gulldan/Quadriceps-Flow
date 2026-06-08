# sherpa-onnx: the JNI layer creates/reads the Kotlin config and result classes via reflection.
# The AAR ships a consumer proguard.txt; duplicated here for safety.
-keep class com.k2fsa.sherpa.onnx.** { *; }

# kotlinx.serialization: serializable history models.
-keepclassmembers class com.quadricepsflow.voice.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.quadricepsflow.voice.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
