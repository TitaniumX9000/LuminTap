-printmapping out/build/mapping.txt

# 保留 Android 组件
-keep,allowoptimization class * extends android.app.Activity { public <init>(); }
-keep,allowoptimization class * extends android.app.Service { public <init>(); }
-keep,allowoptimization class * extends android.content.BroadcastReceiver { public <init>(); }
-keep,allowoptimization class * extends android.content.ContentProvider { public <init>(); }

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
