# Keep the input method service and settings activity (referenced from the manifest).
-keep class io.github.clementgre.inkey.ime.InkeyImeService { *; }

# sherpa-onnx is called from native code through JNI.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn org.apache.commons.compress.**

# ML Kit GenAI (Gemini Nano): talks to the AICore system service through reflection and AIDL.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_genai_proofreading.** { *; }
-keep class com.google.android.gms.internal.mlkit_genai_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_genai_prompt.** { *; }
-dontwarn com.google.mlkit.**

# LiteRT-LM is called from native code through JNI.
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
