# PAMN - Diario y Red Social de Viajes

Aplicación móvil nativa Android desarrollada en **Kotlin** con **Jetpack Compose** para la asignatura *Programación de Aplicaciones Móviles Nativas (PAMN)* del Grado en Ingeniería Informática (EII - ULPGC).

## 🌍 Descripción del Proyecto
La aplicación permite a los usuarios registrar y gestionar sus viajes y experiencias, almacenar fotos y recuerdos (con soporte de funcionamiento local y sin conexión), y compartirlos en un muro o comunidad con otros viajeros.

## 👥 Autores
* **Daniela Melián** ([@daniela280704](https://github.com/daniela280704))
* **Nicolás Bergholz** ([@nbergholz](https://github.com/nbergholz))

## 🚀 Tecnologías y Herramientas
* **Lenguaje:** Kotlin
* **UI:** Jetpack Compose (Material 3)
* **Arquitectura:** MVVM (Model-View-ViewModel) + StateFlow & Coroutines
* **Persistencia:** Room (local / offline-first) & Backend en la nube (Firebase)
* **Manejo de Imágenes:** Android PhotoPicker nativo + Coil
* **Mínimo SDK:** Android 7.0 (API 24) | **Target SDK:** API 37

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
