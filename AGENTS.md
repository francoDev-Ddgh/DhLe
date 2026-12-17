
# AGENTS.md

## Proyecto
- **DhLe**: app Android (Kotlin, un solo módulo `app`) para congelar/descongelar apps usando **Dhizuku** (Device Owner) o **Shizuku**. Es un debloater personal: no se publica ni tiene releases; el APK se obtiene solo del artefacto de CI.
- Package `com.dhle.github`, `minSdk 26`, compile/target 36, Java 17.

## Build y verificación
- Comando de CI: `./gradlew lintRelease testDebugUnitTest assembleRelease` (requiere JDK 17 + Android SDK 36). Local también sirve `assembleDebug` para iterar rápido.
- `.github/workflows/build.yml` corre en push a `main` y en PRs, aplica R8 (minify + shrink) y sube el APK como artefacto `DhLe-release`. Es la única vía de distribución del proyecto.
- El release se firma a propósito con la clave de **debug** (`app/build.gradle.kts`) para poder instalarlo con `adb install`. No es un release público.
- Las dependencias se declaran en `gradle/libs.versions.toml` (version catalog), no directo en `app/build.gradle.kts`.
- Tests unitarios en `app/src/test/java/com/dhle/github/AuditFixesTest.kt` (puros: paquetes, serialización de FrozenRecord, tandas). El instrumentado sigue siendo scaffold.

## Arquitectura
- `MainActivity` es la única activity: dock `ViewPager2` con 3 pestañas (`DockPagerAdapter`): **Freezer (0), Apps (1), Settings (2)**.
- Estado compartido en ViewModels con scope de Activity (`FreezerViewModel`, `SettingsViewModel`), obtenidos con `ViewModelProvider(requireActivity())[...]`. **Ambos persisten** en SharedPreferences: la selección y los registros de congelado del Freezer (`freezer`, clave `frozen_v2`, con migración del formato viejo), y el modo/operación/tanda de Settings (`settings`). La operación en curso (ocupado, progreso, cancelación) también vive en `FreezerViewModel` para sobrevivir rotaciones.
- Cada paquete congelado guarda un `FrozenRecord` (backend + operación con el que se congeló). Descongelar revierte con ese método por paquete, agrupando por backend; si el backend necesario no está listo, el paquete queda como fallo y sigue marcado congelado. Al abrir el Freezer se reconcilia lo guardado contra el estado real (`status` de cada servicio).
- `MainActivity` bloquea toda la UI según un chequeo de privilegio que depende de `SettingsViewModel.workMode`; la pantalla de error permite cambiar de modo para no quedar trabado. La página actual y las flags de "permiso ya pedido" se guardan en `savedInstanceState`.
- **Apps** incluye también los paquetes ocultos (`MATCH_UNINSTALLED_PACKAGES` + `FLAG_INSTALLED`) y los completa con los del Freezer. Se recarga en cada `onResume`. **Shizuku, Dhizuku y la propia DhLe no se listan** (ver `PackageNames.BLOCKED_PACKAGES`): congelarlas dejaría al usuario sin recuperación. Las apps de sistema sí se ofrecen (es un debloater), con confirmación extra en la UI.
- Settings condiciona las opciones: Dhizuku → Hide/Suspend; Shizuku → Suspend/Disable. Tandas: 1/2/3/Personalizado y "Todas seguidas" solo con Shizuku (siguen siendo de a una por paquete, solo que sin pausa entre tandas).
- Edge-to-edge: los insets se aplican en `MainActivity.applyInsets`. "Atrás" nunca cierra la app: recorre un historial de pestañas. El estado de búsqueda/filtro/selección de Apps se guarda con `onSaveInstanceState` (una rotación no descarta la selección; salir de la pestaña sí).

## Ejecución privilegiada (la parte delicada)
- Ambos backends usan un **UserService** que corre dentro del proceso de la app privilegiada:
  - Shizuku: `ShizukuShell` (cliente) + `ShizukuShellService` (corre en el proceso de Shizuku).
  - Dhizuku: `DhizukuShell` (cliente) + `DhizukuPolicyService` (corre en el proceso de Dhizuku, que es Device Owner, y usa el `DevicePolicyManager` real).
- La comunicación es un protocolo Binder/Parcel propio (sin AIDL) **estructurado**: viajan una acción y un paquete por separado, nunca texto de shell libre. La clase base `StructuredUserService` valida, antes de ejecutar: (1) que el llamante sea DhLe (`Binder.getCallingUid()`; en Dhizuku contra el paquete literal `com.dhle.github`, porque el Context del servicio es el del servidor; en Shizuku se exige UID de app (FIRST_APPLICATION_UID) distinto del propio proceso, porque el paquete exacto no se puede resolver sin APIs ocultas) y (2) que el paquete sea válido y no esté bloqueado (`PackageNames.isTargetable`). Recién ahí manda a `execute(action, pkg)`.
- Acciones: `hide`, `unhide`, `suspend`, `unsuspend`, `disable`, `enable`, `restore` (revierte todo lo reversible del backend) y `status` (devuelve `hidden=…;suspended=…` o `disabled=…;suspended=…` para reconciliar). Clientes compartidos en `UserServiceClient` (reconexión incluida); mantener sincronizados descriptor y códigos de transacción.
- **Shizuku API 13.1.5**: `Shizuku.newProcess` es **privado**; no usarlo. `ShizukuShellService` ejecuta `pm` con `ProcessBuilder` (array de argumentos, sin `sh -c`), con timeout de 15 s, lector en hilo separado y salida truncada a 8 KiB antes de responder por Binder.
- **Dhizuku API 2.8.0**: `bindUserService(...)` devuelve boolean y se desbindea con `unbindUserService(connection)`. El servidor de Dhizuku manda transacciones reservadas `FIRST_CALL_TRANSACTION + 1` (init) y `+ 2` (quit), y exige `getInterfaceDescriptor()` no nulo: no borrar esos handlers. El Device Owner usado es siempre el de `com.rosan.dhizuku`, buscado en cada llamada. `suspend` vía `DevicePolicyManager` requiere API 28: en API 26–27 responde `SUSPEND_UNSUPPORTED_API` en vez de crashear.
- **R8**: el UserService se instancia por reflexión desde otro proceso. `app/proguard-rules.pro` conserva clase, constructor y todos los miembros de ambos servicios y de la clase base; sin esas reglas solo rompe el build release.
- Capacidades reales: Device Owner (Dhizuku) puede **Hide + Suspend** (no Force Stop/Disable/Uninstall). Shizuku (shell) puede **Suspend/Disable**; Hide solo con root.

## Convenciones
- Strings de UI en **español** con voseo ("Seleccioná", "Concedé"); los comentarios de código también en español. Las etiquetas del dock quedan en inglés: Freezer / Apps / Settings.
- `QUERY_ALL_PACKAGES` se queda a propósito: enumerar todas las apps instaladas es la función central. El inventario no se respalda ni sale del equipo (`allowBackup=false`, sin permiso de red).
