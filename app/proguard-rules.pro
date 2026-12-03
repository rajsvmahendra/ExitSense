# ExitSense Release ProGuard / R8 Rules

# Keep generic signatures, annotations, and source debug attributes cleanly
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# Gson / Reflection-serialized data models (DataStore history, Tourist ID, Safety zones, AI configs)
-keep class com.rajsv.exitsense.data.model.** { *; }
-keep class com.rajsv.exitsense.data.repository.SerializableHistoryEntry { *; }
-keep class com.rajsv.exitsense.data.assistant.ai.** { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Gson TypeToken and reflection safety
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keepclassmembers class * extends com.google.gson.TypeAdapterFactory { *; }

# Firebase Auth / Firestore / Storage
-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**

# OkHttp & Kotlin Coroutines
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
