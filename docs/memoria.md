# Trabajo Final PAMN — Borrador de la memoria

Documento en preparación: se irá completando apartado a apartado con el contenido real del
proyecto. Este archivo es el borrador fuente para el PDF final (apartado del proceso de
desarrollo, pruebas, arquitectura…).

---

## Apartado 1 — Introducción y objetivos

El trabajo final de Programación de Aplicaciones Móviles Nativas consiste en el ciclo completo de
desarrollo de una app móvil nativa (Kotlin para Android): diseño, desarrollo, pruebas y defensa
técnica, en equipos de dos o tres estudiantes.

**Tripping** es una aplicación de diario de viajes y contenido social: los usuarios registran viajes
con sus paradas (lugares, coordenadas y, cuando las hay, fotos con pies de foto), los comparten en
un feed social con los amigos del usuario, y los demás pueden dar like. Las fotos se guardan en
Firestore como blobs de documento (no se usa Cloud Storage, por lo que no requiere plan de pago de
Firebase).

Objetivos del equipo: demostrar el conocimiento del ciclo completo de desarrollo, justificar
decisiones técnicas y pasar una defensa técnica sólida con pruebas, arquitectura y proceso
documentados.

## Apartado 2 — Análisis de requisitos

**Funcionales implementados:**

- Registro/login/logout; sesión recordada (Firebase Auth).
- Feed social de viajes del propio usuario y de los perfiles seguidos, con paginación por página.
- Búsqueda de personas por prefijo y de viajes por prefijo.
- Perfil propio y de terceros, con privacidad por solicitud de follow.
- Crear viaje (con parada principal), añadir paradas a viajes existentes, editar nombre/paradas/fotos.
- Eliminar viajes.
- Likes con notificación al autor.
- Notificaciones push (FCM + Cloudflare Worker) y pantalla de actividad de in-app.
- Mapa con MapLibre/OpenFreeMap, *pins* de viajes, selección de paradas, *clustering* de pines cercanos.
- Fotos de perfil y de viajes (comprimidas, almacenadas como blobs).

**No funcionales:**

- Rendimiento en dispositivos de gama baja: listas lazy, no trabajo pesado en hilo principal.
- Accesibilidad: contraste, targets táctiles ≥ 48 dp, content descriptions.
- Privacidad de datos de ubicación; no usar Cloud Storage (decisión de diseño justificada).

## Apartado 3 — Diseño de interfaz y experiencia de usuario

- Se diseñaron prototipos iniciales y se aplicaron cambios de diseño sobre ellos (más barras
  superiores, *clustering* de pines, hilos de UX intuitiva, notificaciones).
- El detalle de viaje y el mapa se ajustaron para una navegación fluida (reverso geocode, búsqueda
  por áreas con *bounding box*, etc.).
- El color de los pines refleja el esquema del viaje (`pinColorHex`).

## Apartado 4 — Arquitectura de la aplicación

Patrón: **MVVM** con un solo `StateFlow` de UI en cada ViewModel y *intents* estilo función.

```
┌────────────────────────────── UI (Compose) ──────────────────────────────┐
│  screens / components (stateless)                                          │
│        ▲                                        ▲                        │
│        │ intents                                  │ state                │
│        │                                          ▼                        │
│  ┌─────┴──────┐  ┌──────────────────────────────────────────┐        │
│  │ ViewModels │  │ StateFlow (UI state)                     │        │
│  └─────┬──────┘  └──────────────┬───────────────────────┘        │
│        │                        │                                  │
│        ▼                        ▼                                  │
│  repositorios (interfaces) → Firebase Auth + Firestore (remoto)        │
└───────────────────────────────────────────────────────────────────────┘
```

Implementación: `ui/viewmodel/` (lógica de negocio, sin dependencias de Android), `ui/screens/` y
`ui/components/` (componibles sin lógica), `data/remote/` (interfaces con fakes para tests).

## Apartado 5 — Gestión y persistencia de datos

- Modelo real implementado en Firestore (ver `db_plan.txt`): usuarios, follow/followRequests,
  trips con `places` (array) y `photo_blobs`, `user_private`, `users/{uid}/notifications`.
- Escrituras atómicas: follows en un *batch*; edición de viajes vía transacción sobre la copia más
  reciente (para no pisar likes de otros dispositivos).
- Negocio de fotos: los *drafts* de borrador (URIs locales) se convierten en *blobs* antes de
  persistir; nunca se guarda una URI local.
- Paginación: consultas con `limit` + cursor; el feed no descarga colecciones enteras.

## Apartado 6 — Desarrollo e implementación

- Programación asíncrona: `suspend` + corrutinas (`viewModelScope`), *StateFlow* reactivo,
  transacciones Firestore, push con FCM.
- MapLibre (MapLibre Android + OpenFreeMap tiles), búsqueda de lugares (Photon), reverse geocoding
  (Nominatim), geocoding en segundo plano.
- Compresión de fotos (`PhotoCompressor`).

## Apartado 7 — Pruebas y validación

Ver detalladamente en [`docs/pruebas.md`](pruebas.md): tests automatizados (121, 0 fallos, con CI),
casos manuales con condición/acción/resultado esperado/obtenido, errores detectados y correcciones,
dispositivos y evidencias. En curso: tabla de casos manuales con resultados obtenidos en emulador.

## Apartado 8 — Proceso de desarrollo y gestión del proyecto

- Git Flow + GitHub PR workflow; Conventional Commits (`feat:`, `fix:`, `test:`, `docs:`, `chore:`).
- No se commitea sobre `main`/`develop` directamente.
- CI con GitHub Actions sobre la suite JVM (Java 17, SDK `platforms;android-37.0`).
- Ramas: `feature/*`, `release/*`, `hotfix/*`.

## Apartado 9 — Uso de IA generativa

Durante el desarrollo se ha utilizado asistencia de IA (modelos de lenguaje) para: redacción de
tests unitarios, revisión de documentación, ayuda en debugging y generación de borradores de
texto. La integración y verificación del código final ha sido humana (del equipo), y la memoria se
ha redactado con información real del proyecto.

## Apartado 10 — Conclusiones y trabajo futuro

- Construcción completa del ciclo: diseño → implementación → pruebas → documentación → defensa.
- Pendientes: memoria final en PDF, capturas de pantalla para evidencias, versión identificable
  (tag), onboarding, selector de idioma.

## Relación de fuentes consultadas

- Enunciado oficial del Trabajo Final PAMN.
- Documentación oficial: Android Developers, Firebase (Auth/Firestore), MapLibre, Photon, Nominatim.
- Documentos internos del repo: `PLAN.md`, `db_plan.txt`, `push_plan.md`, `README.md`, `AGENTS.md`,
  `docs/pruebas.md`.
