# Trabajo Final PAMN — Borrador de la memoria

Documento en preparación: se irá completando apartado a apartado con el contenido real del
proyecto. Este archivo es el borrador fuente para el PDF final (proceso de desarrollo, pruebas,
arquitectura…).

---

## Apartado 1 — Introducción y objetivos

El trabajo final de Programación de Aplicaciones Móviles Nativas consiste en el ciclo completo de
desarrollo de una app móvil nativa (Kotlin para Android): diseño, desarrollo, pruebas y defensa
técnica, en equipos de dos o tres estudiantes.

**Tripping** es una aplicación de diario de viajes y contenido social: los usuarios registran viajes
con sus paradas (lugares, coordenadas y, cuando las hay, fotos con pies de foto), los comparten en
un feed social con las personas que los siguen, y los demás pueden dar like. Las fotos se guardan en
Firestore como blobs de documento (no se usa Cloud Storage, por lo que no hace falta un plan de pago
de Firebase).

Objetivos del equipo: demostrar el conocimiento del ciclo completo de desarrollo, justificar
decisiones técnicas y superar una defensa técnica sólida con pruebas, arquitectura y proceso
documentados.

## Apartado 2 — Análisis de requisitos

**Requisitos funcionales implementados:**

- Registro, inicio y cierre de sesión; sesión recordada (Firebase Auth).
- Feed social con los viajes propios y los de los perfiles seguidos, cargado página a página.
- Búsqueda de personas y de viajes por prefijo.
- Perfil propio y de otros usuarios, con privacidad mediante solicitudes de seguimiento.
- Crear un viaje (con su primera parada), añadir paradas a viajes existentes, editar nombre,
  paradas y fotos.
- Eliminar viajes (con opción de deshacer).
- Likes que notifican al autor.
- Notificaciones push (FCM + Cloudflare Worker) y pantalla de actividad dentro de la app.
- Mapa con MapLibre/OpenFreeMap, pines de viajes, selección de paradas, *clustering* de pines
  cercanos.
- Fotos de perfil y de viajes (comprimidas, almacenadas como blobs).
- Tour de bienvenida en el primer inicio, que se puede repetir desde Ajustes.

**Requisitos no funcionales:**

- Rendimiento en dispositivos de gama baja: listas *lazy*, sin trabajo pesado en el hilo principal.
- Accesibilidad: contraste, áreas táctiles ≥ 48 dp, descripciones de contenido.
- Privacidad de los datos de ubicación; sin Cloud Storage (decisión de diseño justificada).
- Fiabilidad: Firebase Crashlytics registra los cierres inesperados de las versiones *release*
  (las de depuración no envían nada).

## Apartado 3 — Diseño de interfaz y experiencia de usuario

- Se diseñaron prototipos iniciales y después se revisaron (barras superiores, *clustering* de
  pines, flujos de UX más claros, notificaciones).
- El detalle de viaje y el mapa se ajustaron para una navegación fluida (geocodificación inversa,
  búsqueda de lugares sesgada al área visible del mapa, etc.).
- El color de los pines refleja el color elegido para el viaje (`pinColorHex`).
- Las pantallas del enunciado (feed, mapa, perfil, actividad, ajustes, diálogos) se presentan con
  navegación coherente, consistencia de barras, tipografía y botones, y controles básicos de
  accesibilidad (pulsaciones de al menos 48 dp, etiquetas) y adaptación al dispositivo previsto.

## Apartado 4 — Arquitectura de la aplicación

Patrón: **MVVM** con un único `StateFlow` de UI por ViewModel y funciones estilo *intent*.

```
┌──────────────────────── UI (Compose) ────────────────────────┐
│  screens / components (sin estado)                           │
│        │ intents                      ▲ estado               │
│        ▼                              │                      │
│  ┌────────────┐ actualiza  ┌──────────┴──────────┐           │
│  │ ViewModels │ ─────────▶ │ StateFlow (UI state)│           │
│  └─────┬──────┘            └─────────────────────┘           │
└────────┼─────────────────────────────────────────────────────┘
         ▼
  repositorios (interfaces) → Firebase Auth + Firestore (remoto)
```

Implementación: `ui/viewmodel/` (lógica de negocio, probada en la JVM con *fakes*), `ui/screens/` y
`ui/components/` (componibles sin lógica), `data/remote/` (interfaces con *fakes* para los tests).

## Apartado 5 — Gestión y persistencia de datos

- Modelo de datos implementado en Firestore (ver [data-model.md](data-model.md)): usuarios,
  seguimientos y solicitudes de seguimiento, viajes con `places` (array) y `photo_blobs`,
  `user_private`, `users/{uid}/notifications`.
- Escrituras atómicas: los seguimientos en un *batch*; la edición de viajes mediante una
  transacción sobre la copia guardada más reciente (para no pisar likes de otros dispositivos).
- Fotos: las fotos del borrador (URIs locales) se convierten en blobs antes de guardar; nunca se
  guarda una URI local.
- Paginación: consultas con `limit` + cursor; el feed nunca descarga colecciones enteras.
- Reglas de seguridad de Firestore para todas las colecciones ([firebase/README.md](../firebase/README.md)):
  cada usuario solo edita sus propios documentos, y en los de otros solo puede añadir o quitar su
  propio uid (likes, seguimientos, solicitudes). Por eso las actualizaciones solo escriben los campos
  que cambian. El correo ya no está en el perfil público: la reserva del nombre de usuario lo guarda
  para el inicio de sesión por nombre. Las reglas se prueban con el emulador de Firestore (34 tests).

## Apartado 6 — Desarrollo e implementación

- Programación asíncrona: `suspend` + corrutinas (`viewModelScope`), `StateFlow` reactivo,
  transacciones de Firestore, push con FCM.
- MapLibre (MapLibre Android + teselas de OpenFreeMap), búsqueda de lugares (Photon),
  geocodificación inversa (Nominatim), geocodificación en segundo plano.
- Compresión de fotos (`PhotoCompressor`).
- Estructura de carpetas y ficheros principales (paquetes `data`, `ui`, `notifications`), patrones
  de componentes (componibles sin lógica, ViewModels con intents), servicios externos detrás de
  interfaces con *fakes* para tests.

## Apartado 7 — Pruebas y validación

Detalle en [pruebas.md](pruebas.md): tests automatizados (157, 0 fallos, con CI, y 34 tests de las reglas de seguridad), casos manuales con
condición / acción / resultado esperado y obtenido, errores detectados y correcciones, dispositivos
y evidencias. Esta ronda se completó la ejecución manual en el emulador (`Medium_Phone_API_37.0`,
cuenta `test`): descarte del borrador, quitar foto, validación del editor y cambio a idioma español;
los resultados están en la sección 3 de pruebas.md. Tras publicar las reglas de seguridad se
repitieron todos los flujos (inicio de sesión por nombre, cambios de perfil, seguimientos, likes,
viajes, notificaciones) con las tres cuentas de prueba (sección 3.2 de pruebas.md).
La auditoría de accesibilidad (WCAG 2.1 AA, sección 3.1 de pruebas.md) revisó todas las pantallas
en el emulador, también con la fuente al 200 %, y corrigió diez problemas: el contraste de los
bordes de los campos, los pines del mapa inaccesibles para TalkBack, áreas táctiles, etiquetas,
encabezados y mensajes de estado.
Después se comprobó con TalkBack que las pantallas anuncian su título al abrirse (antes solo se
oía "Back, Button"; ahora son paneles) y se midió el rendimiento en el emulador con 2 núcleos
(sección 3.4 de pruebas.md): memoria de Java baja y estable, restauración tras la muerte del
proceso correcta, y dos errores: la *build* de *release* se cerraba al arrancar por el modo parcial
de R8 (corregido: R8 optimiza toda la app) y cada visita al mapa dejaba ≈6 MB de memoria nativa sin
liberar dentro del renderizador de MapLibre (corregido: la pestaña Mapa reutiliza un único mapa
durante la sesión).

## Apartado 8 — Proceso de desarrollo y gestión del proyecto

- Git Flow + flujo de *pull requests* en GitHub; Conventional Commits (`feat:`, `fix:`, `test:`,
  `docs:`, `chore:`).
- No se hacen commits directamente en `main` ni en `develop`.
- CI con GitHub Actions sobre la suite JVM y Android Lint (Java 17, SDK `platforms;android-37.1`).
- Ramas: `feature/*`, `release/*`, `hotfix/*`.

## Apartado 9 — Uso de IA generativa

Durante el desarrollo se ha utilizado asistencia de IA (modelos de lenguaje) para: redacción de
tests unitarios, revisión de documentación, ayuda en la depuración y borradores de texto. La
integración y verificación del código final la ha hecho el equipo, y la memoria se ha redactado con
información real del proyecto.

## Apartado 10 — Conclusiones y trabajo futuro

- Ciclo completo realizado: diseño → implementación → pruebas → documentación → defensa.
- Entregables alineados con el enunciado del profesorado (memoria en PDF con los diez apartados,
  nombre de la aplicación, integrantes y enlace al repositorio; versión identificable mediante una
  etiqueta o release y el commit correspondiente; instrucciones y recursos para la demostración y las
  pruebas).
- Pendiente: regenerar la memoria final en PDF a partir del borrador actualizado, añadir capturas de
  pantalla como evidencia y crear la versión identificable (tag).
- Hecho: la app está traducida al español y el idioma se puede elegir en Ajustes.

## Presentación y defensa

- La sesión tendrá una duración orientativa de 12–13 minutos por equipo, incluidas las preguntas. Se
  propone dedicar unos 8 minutos a la presentación y demostración, y 4–5 minutos a la defensa técnica;
  todos los componentes del grupo deberán intervenir.
- **Presentación del proyecto**: finalidad, público objetivo y alcance; decisiones principales de
  arquitectura, interfaz y datos, sin convertir la presentación en una lectura de la memoria.
- **Demostración de la aplicación**: recorrido funcional representativo y alguna situación de error o
  caso límite relevante; se preparará previamente el dispositivo o el emulador y los datos de prueba.
- **Defensa técnica**: el profesorado podrá preguntar a cualquiera de los integrantes sobre requisitos,
  arquitectura, código, datos, pruebas, contribución personal y uso de IA; cada estudiante deberá
  explicar las decisiones del proyecto y el código de las partes en las que ha trabajado, además de
  comprender el funcionamiento general.
- **Uso de IA generativa en la defensa**: se permite como apoyo al análisis, diseño, programación,
  depuración, pruebas o documentación, siempre que se declare conforme al PDA y se documente en el
  apartado 9; el equipo es responsable de la corrección del resultado.

## Relación de fuentes consultadas

- Enunciado oficial del Trabajo Final PAMN.
- Documentación oficial: Android Developers, Firebase (Auth/Firestore), MapLibre, Photon, Nominatim.
- Documentos internos del repositorio: [plan.md](plan.md), [README.md](../README.md),
  [AGENTS.md](../AGENTS.md), [data-model.md](data-model.md),
  [notify-worker/README.md](../notify-worker/README.md), [pruebas.md](pruebas.md).
