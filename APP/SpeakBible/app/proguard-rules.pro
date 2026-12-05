# sherpa-onnx 透過 JNI 存取這些類別的欄位與方法
-keep class com.k2fsa.sherpa.onnx.** { *; }
# 朗讀邊合成邊播放的回呼：原生程式以 JNI 呼叫 Integer invoke(float[])
-keep class tw.speakbible.app.tts.ChunkCallback { *; }
