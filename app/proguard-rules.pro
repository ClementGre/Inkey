# Keep the input method service and settings activity (referenced from the manifest).
-keep class io.github.clementgre.inkey.ime.InkeyImeService { *; }

# sherpa-onnx is called from native code through JNI.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn org.apache.commons.compress.**
