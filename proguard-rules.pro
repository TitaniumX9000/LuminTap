# 暂时禁用混淆
-dontobfuscate

# 保留 Android 组件
-keep class * extends android.app.Activity { *; }
-keep class * extends android.app.Service { *; }
-keep class * extends android.content.BroadcastReceiver { *; }
-keep class * extends android.content.ContentProvider { *; }

# Shizuku IPC
-keep class moe.shizuku.** { *; }
-keep class net.stellafield.lumintap.ShizukuGrant { *; }

# NFC OEM 反射接口
-keep class net.stellafield.lumintap.AccessBackend { *; }
-keep class net.stellafield.lumintap.FieldMonitorSvc$* { *; }

# Parcelable
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator CREATOR;
}

# 保留必要元数据
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Android EnumMap resolves the retained ZXing enum constants reflectively.
-keepclassmembers enum com.google.zxing.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
