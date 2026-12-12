# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class br.com.borges.financeiro.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class br.com.borges.financeiro.**$$serializer { *; }
# OkHttp
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Ponte JavaScript do motor de exportação (WebView)
-keepclassmembers class br.com.borges.financeiro.export.ReportExporter$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}
