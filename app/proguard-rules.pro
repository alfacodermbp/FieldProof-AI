# FieldProof AI ProGuard / R8 Release Keep Rules
-keep class com.fieldproof.ai.domain.model.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase { *; }
-dontwarn com.google.ai.edge.litertlm.**
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.mlkit.** { *; }
