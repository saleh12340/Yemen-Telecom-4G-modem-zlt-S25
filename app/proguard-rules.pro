# Keep JavascriptInterface methods from being stripped or obfuscated by R8
-keepattributes *Annotation*
-keepclassmembers class com.example.RouterNativeBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
