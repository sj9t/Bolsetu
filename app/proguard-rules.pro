# Keep ONNX Runtime JNI classes
-keep class ai.onnxruntime.** { *; }

# Keep JNI native bridge
-keep class com.bolsetu.translator.ai.llama.LlamaNativeBridge { *; }
-keep class com.bolsetu.translator.ai.llama.LlamaTokenCallback { *; }

# Keep Kotlin Serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
