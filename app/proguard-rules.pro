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

# Los UserService se instancian por reflexión dentro de otro proceso y se los
# invoca por Binder: se conservan clase, constructor y todos sus miembros
# (onTransact, getInterfaceDescriptor y las acciones concretas). Sin esto el
# APK release compila pero el servicio no aparece en tiempo de ejecución.
-keep class com.dhle.github.ShizukuShellService {
    public <init>();
    *;
}

-keep class com.dhle.github.DhizukuPolicyService {
    public <init>(android.content.Context);
    *;
}

# La clase base compartida también se conserva entera: las subclases la usan
# desde el proceso servidor y R8 no debe renombrar sus métodos de protocolo.
-keep class com.dhle.github.StructuredUserService { *; }
