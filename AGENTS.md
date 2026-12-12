# AGENTS.md

## Proyecto
- **DhLe**: app Android (Kotlin, un solo módulo `app`) para congelar/descongelar apps usando **Dhizuku** (Device Owner) o **Shizuku**.
- Package `com.dhle.github`, `minSdk 26`, compile/target 36, Java 17.

## Build y verificación
- Comando de CI: `./gradlew assembleRelease` (requiere JDK 17 + Android SDK 36).
- `.github/workflows/build.yml` corre en cada push a `main`, aplica R8 (minify + shrink) y sube el APK como artifact `DhLe-release`.
- El release se firma a propósito con la clave de **debug** (`app/build.gradle.kts`) para poder instalarlo con `adb install`.
- Las dependencias se declaran en `gradle/libs.versions.toml` (version catalog), no directo en `app/build.gradle.kts`.
- Los únicos tests son los scaffolds (`ExampleUnitTest`, `ExampleInstrumentedTest`): no asumir que cubren comportamiento; verificar compilando en CI.

## Arquitectura
- `MainActivity` es la única activity: dock `ViewPager2` con 3 pestañas (`DockPagerAdapter`): **Freezer (0), Apps (1), Settings (2)**.
- Estado compartido en ViewModels con scope de Activity (`FreezerViewModel`, `SettingsViewModel`). Los fragments los obtienen con `ViewModelProvider(requireActivity())[...]`. La selección del Freezer y los congelados se persisten en `SharedPreferences` (`freezer`), así que sobreviven al cierre de la app.
- `MainActivity` bloquea toda la UI según un chequeo de privilegio que depende de `SettingsViewModel.workMode`; la pantalla de error permite cambiar de modo para no quedar trabado.
- **Apps** también incluye los paquetes ocultos: consulta con `MATCH_UNINSTALLED_PACKAGES` y descarta los que no tienen `ApplicationInfo.FLAG_INSTALLED`; como respaldo, completa con las apps guardadas en el Freezer. Sin esto, una app oculta por Dhizuku desaparece de la lista.
- Settings condiciona las opciones: Dhizuku → Hide/Suspend; Shizuku → Suspend/Disable. Tandas: 1/2/3/Personalizado y "Todas" solo con Shizuku.
- Edge-to-edge: los insets se aplican en `MainActivity.applyInsets`. "Atrás" nunca cierra la app: recorre un historial de pestañas.

## Ejecución privilegiada (la parte delicada)
- Ambos backends usan un **UserService** que corre dentro del proceso de la app privilegiada:
  - Shizuku: `ShizukuShell` (cliente) + `ShizukuShellService` (corre en el proceso de Shizuku).
  - Dhizuku: `DhizukuShell` (cliente) + `DhizukuPolicyService` (corre en el proceso de Dhizuku, que es Device Owner, y usa el `DevicePolicyManager` real).
- La comunicación es un protocolo Binder/Parcel propio (sin AIDL): mantener sincronizados descriptor y códigos de transacción entre cliente y servicio.
- **Shizuku API 13.1.5**: `Shizuku.newProcess` es **privado**; no usarlo. Los comandos se ejecutan dentro del UserService.
- **Dhizuku API 2.8.0**: `bindUserService(...)` devuelve boolean y se desbindea con `unbindUserService(connection)`. El servidor de Dhizuku manda transacciones reservadas `FIRST_CALL_TRANSACTION + 1` (init) y `+ 2` (quit), y exige `getInterfaceDescriptor()` no nulo: no borrar esos handlers.
- **R8**: el UserService se instancia por reflexión desde otro proceso. `app/proguard-rules.pro` debe mantener esas clases; sin esas reglas solo rompe el build release.
- Capacidades reales: Device Owner (Dhizuku) puede **Hide + Suspend** (no Force Stop/Disable/Uninstall). Shizuku (shell) puede **Suspend/Disable**; Hide solo con root.

## Convenciones
- Strings de UI en **español** con voseo ("Seleccioná", "Concedé"); los comentarios de código también en español. Las etiquetas del dock quedan en inglés: Freezer / Apps / Settings.
