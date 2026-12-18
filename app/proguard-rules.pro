# Keep Room entities and DAOs intact under R8 obfuscation
-keep class com.example.data.models.** { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }

# Keep @Keep annotated classes (Firestore & Credential Manager models)
-keep,includedescriptorclasses class * { @androidx.annotation.Keep *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations

# Strip verbose and debug logs in release builds to avoid leaking runtime diagnostics
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
