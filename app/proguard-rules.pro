# Reglas de ofuscación/optimización agresivas de R8.
#
# El build de release ya usa proguard-android-optimize.txt, así que R8
# (en full mode, modo por defecto en AGP 9) optimiza y elimina código.
-allowaccessmodification
-repackageclasses
-overloadaggressively

# La API de Dhizuku se comunica con su servidor por Binder/AIDL. Se mantienen
# las interfaces AIDL para que R8 no rompa el marshalling.
-keep class com.rosan.dhizuku.aidl.** { *; }

# Shizuku instancia esta clase por reflexión dentro de su proceso (UserService).
-keep class com.dhle.github.ShizukuShellService {
    public <init>();
}

# Dhizuku instancia esta clase por reflexión dentro de su proceso (UserService).
-keep class com.dhle.github.DhizukuPolicyService {
    public <init>(android.content.Context);
}
