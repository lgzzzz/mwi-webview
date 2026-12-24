# R8 is disabled for now (minifyEnabled false). These rules are kept so that
# enabling minification later cannot strip the WebView JavaScript bridge or the
# userscript engine's reflection-visible classes.

-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

-keep class com.lgz.mwishell.engine.** { *; }
-keep class com.lgz.mwishell.** { *; }

-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
