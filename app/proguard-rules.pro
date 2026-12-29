# Keep AndroidX / Compose / Coroutines
-keepclassmembers class * extends android.app.Service {
    public *;
}
-keepattributes *Annotation*, Signature
