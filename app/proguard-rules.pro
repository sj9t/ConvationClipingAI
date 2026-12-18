# Keep Room & Serialization classes
-keep class com.convation.clipingai.data.local.** { *; }
-keep class com.convation.clipingai.domain.model.** { *; }
-keep class com.convation.clipingai.data.ai.NativeWhisperSegment { *; }
-keep class com.convation.clipingai.data.ai.NativeWhisperWord { *; }
-keep class com.convation.clipingai.data.ai.VlmCandidateAssessment { *; }
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**

# Keep JNI native bridges and callbacks invoked from C++
-keep class com.convation.clipingai.data.ai.WhisperNativeBridge { *; }
-keep class com.convation.clipingai.data.ai.VlmNativeBridge { *; }
-keep interface com.convation.clipingai.data.ai.WhisperProgressListener { *; }
-keepclassmembers class * implements com.convation.clipingai.data.ai.WhisperProgressListener {
    public void onProgress(int);
}

# ONNX Runtime, Sherpa-ONNX, MediaPipe GenAI, LiteRT, Chaquopy & Media3
-keep class ai.onnxruntime.** { *; }
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keep class com.google.mediapipe.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-keep class org.tensorflow.lite.** { *; }
-keep class com.chaquo.** { *; }

-dontwarn ai.onnxruntime.**
-dontwarn com.k2fsa.sherpa.onnx.**
-dontwarn com.google.mediapipe.**
-dontwarn com.google.ai.edge.litert.**
-dontwarn org.tensorflow.lite.**
-dontwarn com.chaquo.**
-dontwarn androidx.media3.**
-dontwarn okhttp3.**
-dontwarn okio.**
