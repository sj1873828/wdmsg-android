# Add project specific ProGuard rules here.

# Keep Moshi models & codegen
-keepclassmembers class * {
    @com.squareup.moshi.Json *;
}
-keep class com.example.model.** { *; }

# Keep OkHttp & Paho MQTT
-dontwarn okhttp3.**
-dontwarn org.eclipse.paho.client.mqttv3.**
-keep class org.eclipse.paho.client.mqttv3.** { *; }

# Keep Room entities
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
