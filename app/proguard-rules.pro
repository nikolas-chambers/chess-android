# Keep the JNI entry class so native method names resolve after shrinking.
-keep class com.nikc.chess.QuantumKnightEngine { native <methods>; }
