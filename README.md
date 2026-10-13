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
