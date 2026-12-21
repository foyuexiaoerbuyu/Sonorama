# 保留 kotlinx.serialization 生成的序列化器
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keep,includedescriptorclasses class com.sonorama.app.**$$serializer { *; }
-keepclassmembers class com.sonorama.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.sonorama.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}