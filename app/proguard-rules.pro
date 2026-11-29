# 冲浪阅读 ProGuard 规则
# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.xiaoswz.reader.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.xiaoswz.reader.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# 后端 API DTO（同样用 kotlinx.serialization，release 混淆必须保留，否则 JSON 映射失败）
-keepclassmembers class com.xiaoswz.reader.data.api.** {
    *** Companion;
}
-keepclasseswithmembers class com.xiaoswz.reader.data.api.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# 保留整个 API 包（Retrofit 接口 + DTO）：@Path/@GET/@POST 等运行时注解与序列化器
# 绝不能剥掉，否则 release 包首个网络请求即崩。
-keep class com.xiaoswz.reader.data.api.** { *; }
-keep interface com.xiaoswz.reader.data.api.** { *; }

# Retrofit / OkHttp
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**
-keepattributes Signature, Exceptions

# Coil（图片加载）— release 混淆必须保留，否则封面/图片在真机上静默加载失败
# （文字正常、图全空，正是当前"封面不显示"的症状）
-keep class coil.** { *; }
-keep interface coil.** { *; }
-dontwarn coil.**

# Room（0.20.8 起正式发 release 包）：AppDatabase_Impl 由 Room 在运行时按类名反射查找，
# 混淆后名字对不上会直接崩在第一次打开数据库（书架全空/闪退）。
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class com.xiaoswz.reader.data.bookshelf.AppDatabase_Impl { *; }

# 崩溃日志可读性：CrashLogger 上报的堆栈需要行号与源文件名，
# 否则线上崩溃全是 a.b.c(Unknown Source)，等于没有。
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
