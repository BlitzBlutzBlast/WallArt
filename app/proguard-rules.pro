# Keep Moshi models (reflection adapter)
-keepclassmembers class com.example.wallart.data.model.** { *; }
-keep class com.squareup.moshi.** { *; }
-keepclassmembers class kotlin.Metadata { *; }

# Keep Retrofit interfaces
-keep interface com.example.wallart.data.api.** { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
