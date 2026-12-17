# DhLe

App Android personal para **congelar y descongelar apps** usando los
privilegios de [Shizuku](https://shizuku.rikka.app/) (shell/root) o de
[Dhizuku](https://github.com/iamr0s/Dhizuku) (Device Owner). Funciona como un
debloater liviano: elegís qué apps guardar en el Freezer y las suspendés,
ocultás o deshabilitás desde un solo botón — de a una o todas juntas, con
tandas y pausa para no saturar al Device Owner.

> **No es un producto público.** No se publica en Play Store ni hay releases:
> el APK se obtiene únicamente del artefacto `DhLe-release` que genera CI en
> cada push (firmado con la clave de debug a propósito, para instalarlo con
> `adb install`). Si querés otro build, descargá el código y compilalo.

## Requisitos

- Android 8.0 (API 26) o superior.
- Uno de los dos backends instalados y activo:
  - **Shizuku** — permiso concedido a DhLe dentro de Shizuku.
  - **Dhizuku** — activado como Device Owner y permiso concedido a DhLe.

DhLe no incluye ninguna de las dos apps: son apps separadas que el usuario
instala, y DhLe solo se comunica con ellas por sus APIs oficiales.

## Qué puede hacer cada backend

| | Shizuku | Dhizuku |
|---|---|---|
| Suspend | ✅ | ✅ |
| Disable | ✅ | — |
| Hide | — (solo root) | ✅ |

Se pueden congelar apps de usuario **y de sistema** (es un debloater), pero la
UI pide confirmación extra antes de tocar apps de sistema. Por seguridad, DhLe
**nunca ofrece** congelar a Shizuku, a Dhizuku ni a sí misma: hacerlo dejaría
el equipo sin la herramienta de recuperación.

Cada app congelada guarda el método con el que se congeló, así que al
descongelar se revierte exactamente eso, aunque hayas cambiado de backend
mientras tanto.

## Compilación

Requiere JDK 17 y Android SDK 36:

```bash
./gradlew assembleRelease
```

El APK sale en `app/build/outputs/apk/release/` (con R8). Ver [AGENTS.md](AGENTS.md)
para la arquitectura y las notas de protocolo Binder.

## Permisos

- `QUERY_ALL_PACKAGES` — necesario para enumerar todas las apps instaladas
  (incluidas las ocultas por Hide), que es la función central de la app.
  El inventario no sale del equipo: DhLe no tiene permiso de red ni respaldo
  automático (`allowBackup=false`).
- Permiso de la API de Shizuku, solo si se usa ese modo de trabajo.

## Licencia

Apache License 2.0 — ver [LICENSE](LICENSE) y [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES).
