# PAMN - Diario y Red Social de Viajes

Aplicación móvil nativa Android desarrollada en **Kotlin** con **Jetpack Compose** para la asignatura *Programación de Aplicaciones Móviles Nativas (PAMN)* del Grado en Ingeniería Informática (EII - ULPGC).

## 🌍 Descripción del Proyecto
La aplicación permite a los usuarios registrar y gestionar sus viajes y experiencias, almacenar fotos y recuerdos (con soporte de funcionamiento local y sin conexión), y compartirlos en un muro o comunidad con otros viajeros.

La app se llama **tripping** (icono y nombre en el launcher) y está pensada para compartir viajes con amigos: un diario de viajes con red social, mapa y galería de fotos por parada.

## 🎯 Objetivos

* Entregar una app que cumpla los requisitos del enunciado: viajes y paradas, fotos, mapa, red social y backend en la nube.
* Gestionar un **diario de viajes con red social**: registrar viajes y paradas, guardar fotos y recuerdos y compartirlos con la comunidad.
* Aplicar una arquitectura **MVVM** con **flujo de datos unidireccional** (UDF): un único `StateFlow` de estado por ViewModel, pantallas Compose sin estado (estado entra, eventos salen) y navegación con `navigation-compose`.
* Integrar servicios reales en la nube (**Firebase**: autenticación y base de datos) detrás de una **capa de repositorio** intercambiable, que los tests unitarios puedan sustituir por fakes.
* Trabajar con **Git Flow** y revisión mediante **Pull Requests**, dejando la evidencia del proceso en GitHub (issues, PRs, releases).
* Cumplir los requisitos de **accesibilidad (WCAG 2.1 AA)** y de rendimiento en dispositivos de gama baja.

## ✨ Funcionalidades

* **Acceso**: registro e inicio de sesión con validación de campos (usuario, correo, contraseña).
* **Feed (pestaña Friends / Explore)**: los viajes se dibujan como **bocadillos** con el avatar del autor, **"me gusta"** con contador y buscador con búsqueda por prefijo.
* **Detalle de viaje**: autor, paradas ordenadas, cada una con **su fecha y su galería de fotos con descripción**.
* **Perfil**: nombre real y nombre de usuario, estadísticas (publicaciones, seguidores, siguiendo), listas de seguidores/seguidos en diálogo y tus viajes con acceso directo al editor.
* **Editor de viajes**: cambiar el nombre, editar fechas, añadir/quitar paradas y fotos; **toda acción destructiva pide confirmación**.
* **Configuración**: editar perfil, cambiar contraseña y conmutador de **perfil privado/público** con **solicitudes de seguimiento** (aceptar/rechazar).
* **Mapa**: mapa interactivo (**MapLibre**) con los pines de tus viajes, buscador de lugares y selección de ubicación para nuevas entradas.

## 🏗️ Arquitectura

**MVVM + UDF** en una sola actividad (`MainActivity.kt`) con `navigation-compose`:

| Capa | Paquete | Responsabilidad |
|------|---------|-----------------|
| UI | `ui/screens/`, `ui/components/` | Composables sin estado (estado en, eventos out) con `@Preview` |
| Presentación | `ui/viewmodel/` | Un único `StateFlow` por pantalla + funciones de intención; asíncrono en `viewModelScope` |
| Datos | `data/remote/AppDataRepository.kt` | Interfaz de repositorio, con implementación Firebase y fakes para tests |
| Servicios externos | `data/remote/` | Geocodificación (Nominatim) y búsqueda de lugares (Photon) tras interfaces pequeñas |
| Navegación | `PamnApp.kt` | Rutas y grafos de navegación |

Los ViewModels reciben sus dependencias **por constructor** (con implementaciones por defecto), de modo que los tests pueden inyectar fakes sin tocar la UI. La arquitectura objetivo y el modelo de datos de Firestore se describen en [PLAN.md](PLAN.md) y `db_plan.txt`; las convenciones del código están en [AGENTS.md](AGENTS.md).

## 👥 Autores
* **Daniela Melián** ([@daniela280704](https://github.com/daniela280704))
* **Niklas Bergholz** ([@nbergholz](https://github.com/nbergholz))

## 🚀 Tecnologías y Herramientas
* **Lenguaje:** Kotlin
* **UI:** Jetpack Compose (Material 3)
* **Arquitectura:** MVVM (Model-View-ViewModel) + StateFlow & Coroutines
* **Persistencia:** Backend en la nube con **Firebase** (Auth + Firestore), tras la capa de repositorio `AppDataRepository` (implementación local con fakes para los tests)
* **Mapa:** **MapLibre** con teselas de OpenFreeMap (sin API key)
* **Manejo de Imágenes:** Android PhotoPicker nativo + Coil
* **Mínimo SDK:** Android 7.0 (API 24) | **Target SDK:** API 37

## 📌 Versiones de herramientas

Fuente de verdad: [`gradle/libs.versions.toml`](gradle/libs.versions.toml) y [`gradle/wrapper/gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties).

| Herramienta | Versión |
|-------------|---------|
| Gradle | 9.6.0 |
| Android Gradle Plugin (AGP) | 9.4.1 |
| Kotlin | 2.2.10 |
| Jetpack Compose BOM | 2026.02.01 |
| Navigation Compose | 2.10.2 |
| Coil | 2.7.0 |
| MapLibre | 13.7.1 |
| Firebase BOM | 34.4.0 |
| Plugin `google-services` | 4.4.4 |
| `minSdk` / `targetSdk` | 24 (Android 7.0) / 37 |
| `applicationId` | `com.ulpgc.tripping` |
| Versión de la app (`versionName`) | 1.0 |

## 🛠️ Requisitos e Instrucciones de Compilación
1. Disponer de **Android Studio** (versión Ladybug o superior recomendada).
2. Clonar el repositorio:
   ```bash
   git clone https://github.com/nbergholz/PAMN.git
   ```
3. Abrir el proyecto en Android Studio.
4. Sincronizar las dependencias con Gradle (*Sync Project with Gradle Files*).
5. Ejecutar la aplicación en un emulador Android (API 24+) o en un dispositivo físico con depuración USB activada.

## 🌿 Flujo de Trabajo: Git Flow

El equipo trabaja con **Git Flow** (inicializado con `git flow init`) y revisión mediante **Pull Requests** en GitHub.

### Ramas

| Rama | Origen | Destino | Uso |
|------|--------|---------|-----|
| `main` | — | — | Producción. **Protegida**: solo se actualiza con PR aprobado por el otro miembro. |
| `develop` | `main` | — | Integración y siguiente release. |
| `feature/<nombre>` | `develop` | `develop` | Nueva funcionalidad o tarea concreta. |
| `release/<x.y.z>` | `develop` | `main` + `develop` | Preparación de una entrega (versionado, pulido). |
| `hotfix/<x.y.z>` | `main` | `main` + `develop` | Corrección urgente en producción. |

### Día a día (funcionalidad)

```bash
git checkout develop
git pull origin develop
git flow feature start nombre-corto        # crea feature/nombre-corto

# ... trabajar y commitear con Conventional Commits ...
git add -A
git commit -m "feat(pantallas): listado de viajes con Compose"

git push -u origin feature/nombre-corto
# Abrir PR (feature/… → develop) y esperar la aprobación del otro miembro
git flow feature finish nombre-corto       # tras el merge, limpiar la rama local
```

### Entregas (release)

```bash
git flow release start 1.0.0               # desde develop
# ... corregir detalles, actualizar versión y changelog ...
git push -u origin release/1.0.0
# PR release/1.0.0 → main (requiere aprobación). Tras el merge:
git checkout develop && git merge main && git push origin develop
git flow release finish 1.0.0              # crea la etiqueta en main
git push origin main --tags
```

### Correcciones urgentes (hotfix)

```bash
git flow hotfix start 1.0.1                # desde main
git push -u origin hotfix/1.0.1
# PR hotfix/1.0.1 → main; después merge también en develop (o PR a develop)
git flow hotfix finish 1.0.1
```

### Reglas del equipo

1. **Nunca** se hace `push` directo a `main`: siempre Pull Request con **1 aprobación**.
2. Todo trabajo nuevo nace en `feature/*` desde `develop`.
3. Commits con **[Conventional Commits](https://www.conventionalcommits.org/)**: `feat:`, `fix:`, `refactor:`, `docs:`, `test:`, `chore:` (como el commit inicial `chore: initial Android project setup...`).
4. Antes de abrir un PR: compilar sin errores y probar en emulador/dispositivo (API 24+).
5. Cada PR rellena la plantilla `.github/PULL_REQUEST_TEMPLATE.md`.
6. `main` y `develop` se mantienen siempre en el remoto (`git pull` antes de empezar a trabajar).
