# Keep rules for NetControl
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# BouncyCastle & Post-Quantum ML-KEM-768
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-keep class org.bouncycastle.pqc.crypto.mlkem.** { *; }

# Keep model/driver data classes referenced via JSON/reflection
-keep class com.personal.netcontrol.data.model.** { *; }
-dontwarn javax.naming.**
