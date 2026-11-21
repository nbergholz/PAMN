# Pruebas y validación

Este documento recoge las pruebas de **Tripping**: los tests automatizados que se ejecutan en cada
build y en CI, los casos de prueba manuales con su resultado, el entorno probado y los errores
detectados con su corrección. Es la base del apartado *Pruebas y validación* de la memoria
([memoria.md](memoria.md)).

---

## 1. Entorno de pruebas

| Elemento | Versión / detalle |
|---|---|
| Emulador usado para las pruebas manuales | `Medium_Phone_API_37.0` (Android API 37) |
| Versión mínima soportada por la app | `minSdk 24` (Android 7.0); las pruebas manuales se repiten en una API baja cuando aplica |
| Entorno local de ejecución de tests | Windows + Android Studio JBR (Java 17), Gradle 9.6 (wrapper) |
| CI (GitHub Actions) | `ubuntu-latest`, Java 17 (Temurin), workflow [`.github/workflows/android-tests.yml`](../.github/workflows/android-tests.yml) |
| Cuentas de prueba | `test` / `passwort` y `test2` / `passwort`; `Pedro` guarda los viajes de demostración. No se crean otras cuentas de prueba |

**Cómo ejecutar los tests automatizados** (desde la raíz del repositorio):

```bash
# Windows
gradlew.bat testDebugUnitTest     # solo tests JVM
gradlew.bat assembleDebug         # compila la app

# Linux/macOS
./gradlew testDebugUnitTest
```

En GitHub Actions el workflow se ejecuta en cada *push* a `feature/**`, `release/**`, `hotfix/**`,
`develop` y `main`, y en cada PR contra `develop` o `main`, de modo que cada PR muestra si la suite
entera pasa antes de integrarlo.

---

## 2. Tests automatizados

**Total: 140 tests, 0 fallos** (JUnit 4 puro, sin dispositivo; se ejecutan en la JVM).

| Clase de test | Tests | Qué verifica |
|---|---:|---|
| `AppViewModelTest` | 93 | Lógica del ViewModel compartido: feed, viajes, paradas, mapa y selección, perfil, búsquedas, seguimientos, likes, fotos, actividad y notificaciones, paginación, deshacer eliminaciones y **todos los caminos de error con su rollback** |
| `AuthViewModelTest` | 21 | Registro, inicio y cierre de sesión, sesión restaurada, cambio y recuperación de contraseña, validaciones y errores de Firebase Auth (incluida la fuga de errores entre formularios) |
| `OnboardingTest` | 5 | Tour de bienvenida: pantalla inicial en el primer inicio / tras el tour / con sesión iniciada, seis páginas, permiso de notificaciones pedido solo en la última página |
| `MapClusterTest` | 4 | Agrupación de pines cercanos: el viaje seleccionado nunca se agrupa, la vista previa de pulsación larga lo agrupa todo |
| `ActivityTest` | 4 | Pantalla de actividad: agrupación de entradas, resumen de actores, antigüedad en minutos/horas/días |
| `PhotonParserTest` | 4 | Parser del buscador de lugares: respuestas vacías o rotas, países con *bounds*, duplicados descartados |
| `RecoverableUsernameTest` | 3 | Recuperación del nombre de usuario (alternativa: el correo) |
| `TripDatesTest` | 3 | Etiquetas de fecha: día local frente a UTC, hora estable en cualquier dispositivo |
| `TripDraftSerializationTest` | 3 | Serialización del borrador del editor de viajes (sobrevive a la rotación de pantalla) |

### 2.1 Situaciones de error cubiertas

Cada una comprueba el **rollback** (el estado vuelve al original) y el **aviso al usuario**
(`writeError` / mensaje), no solo que la app no se cierre:

| Código probado | Comportamiento verificado |
|---|---|
| `createTrip` con la escritura rechazada | El viaje optimista desaparece del feed, del perfil y del contador de publicaciones; se avisa |
| `updateTrip` con la subida de una foto del borrador rechazada | La foto se descarta del borrador (ninguna URI local llega a Firestore) y se avisa; el resto de la edición sí se guarda |
| `addPlaceToTrip` con la escritura rechazada | La parada optimista se revierte; la selección del mapa vuelve al viaje |
| `removeProfilePhoto` rechazado (tras el *snackbar* de deshacer) | Vuelve la foto anterior (el estado optimista no engaña) |
| `deleteTrip` rechazado | El viaje reaparece y se avisa |
| Paginación (`loadMoreFeed`) con fallo de red | `feedPageError` activo, sin páginas a medias; el reintento carga la página desde el mismo cursor |
| Like / seguimiento / ajustes con escritura fallida | Cambio optimista revertido, lote atómico sin cambios, aviso |
| Cambio de correo | Si Firestore lo rechaza, el correo se **revierte también en Firebase Auth** (los dos sistemas quedan coherentes) |
| Carga de datos con la red caída | `loadError` en lugar de un cierre de la app; un segundo intento lo limpia |
| Doble toque en Save | Solo se crea **un** viaje y los seguidores reciben una sola notificación; un viaje distinto guardado mientras tanto sí se crea |
| Doble toque en "Aceptar" (solicitud de seguimiento) | El seguidor se añade una sola vez (idempotencia) |

### 2.2 Concurrencia y cambios desde otros dispositivos

- Un like llegado desde otro dispositivo sobrevive a una edición local (transacción sobre la copia
  guardada más reciente).
- Cerrar sesión detiene los oyentes de *snapshots*: un evento tardío no se cuela en la sesión
  siguiente.
- Seguir un perfil público escribe los dos documentos en **un solo lote** (atomicidad).
- Los cambios optimistas se revierten si la escritura falla.

### 2.3 Invariantes de rendimiento y privacidad

- El feed y el perfil cargan **página a página** (nunca colecciones enteras) con un cursor tipo
  `startAfter`.
- Las búsquedas son consultas de prefijo en el servidor (no descargan la colección).
- Los perfiles privados o bloqueados no filtran viajes ni datos del perfil en los resultados.
- Las fotos nunca envían URIs locales a Firestore: primero se guardan como *blob*.

---

## 3. Casos de prueba manuales

Entorno: emulador `Medium_Phone_API_37.0` (API 37), cuentas `test` y `test2`. La columna de
resultado obtenido se rellena en cada ejecución:

| Condición | Acción | Resultado esperado | Resultado obtenido |
|---|---|---|---|
| Sin sesión guardada | Abrir la app e iniciar sesión con `test` / `passwort` | Entra y muestra el feed | — |
| Formulario de registro | Registrarse con un usuario que ya existe | Error en el formulario de registro, no en el de inicio de sesión | — |
| Sesión activa | Cerrar y volver a abrir la app | Entra sin pedir la contraseña | — |
| Feed con más de 20 viajes | Desplazarse hasta el final del feed | Carga la página siguiente sin parpadeos; al final, "no hay más" | — |
| Mapa, sin viaje seleccionado | Pulsación larga en un punto → **Save** | Se crea el viaje y su pin queda seleccionado | — |
| Ídem, con Save pulsado dos veces muy rápido | Doble toque en **Save** | Se crea **un solo** viaje (regresión del error 6) | — |
| Viaje existente | Añadir una parada desde *Add Entry* | Aparecen la parada y su pin; el viaje mantiene su posición en el feed | — |
| Editor de viaje | Cambiar nombre, paradas y un pie de foto; guardar; reabrir | Los cambios persisten | — |
| Viaje propio | Borrarlo | Desaparece del feed, del perfil y del mapa | — |
| Modo avión activo | Intentar guardar un cambio en un viaje | Aviso de error y el cambio se revierte en pantalla (el viaje no queda a medias) | — |
| Modo avión + desplazarse al final del feed | Esperar el fallo de la página, reactivar la red y tocar reintentar | Aviso de error de página; el reintento carga la página siguiente completa | — |
| Perfil público de `test2` | Seguirlo desde el perfil | El perfil pasa a "siguiendo" y sus viajes entran en el feed | — |
| Perfil privado de `test2` | Enviar una solicitud de seguimiento | La solicitud queda pendiente; el contenido sigue bloqueado hasta que se acepte | — |
| Perfil | Elegir una foto de la galería | La foto aparece en el perfil y en la barra inferior | — |
| Perfil con foto | Reiniciar la app | La foto sigue ahí (blob en Firestore) | — |
| Perfil con foto | Quitar la foto | Vuelve la inicial; "Deshacer" en el *snackbar* recupera la foto | — |
| Viaje con una foto nueva | Añadir una foto a una parada y guardar | Se guarda **sin aviso de error**; la foto se ve al abrir el viaje | — |
| Viaje con foto | Reiniciar la app | La foto sigue ahí (blob en el documento del viaje) | — |
| `test2` da like a un viaje de `test` | Abrir la app como `test` | La campana indica actividad nueva; la entrada aparece en la pantalla de actividad | — |
| Pantalla de actividad | Abrir una entrada | Solo esa entrada se marca como leída | — |
| Mapa con varios pines juntos | Alejar el zoom | Los pines cercanos se agrupan en un *cluster*; el viaje seleccionado nunca se agrupa | — |
| Búsqueda | Escribir un prefijo de persona o viaje | Solo coinciden los valores que **empiezan** por él | — |

---

## 4. Errores detectados y correcciones

| # | Error detectado | Cómo se detectó | Corrección |
|---|---|---|---|
| 1 | Todas las fotos subidas se rechazaban en el paso de decodificación de límites | Prueba manual con fotos reales | `93b9d8c`: las fotos ya no se rechazan en ese paso |
| 2 | Las fotos de viaje **no se guardaban nunca** (404 de Cloud Storage); los tests seguían en verde porque corrían contra un *fake* | Prueba manual + prueba de integración con Firebase real | `a4eb63e`: migración a blobs en Firestore (sin Cloud Storage, que requeriría un plan de pago) |
| 3 | `saveTripPhoto` no devolvía `Unit` y dejó de compilar tras el cambio de firma | Build local | `899b905` |
| 4 | El CI fallaba con `Permission denied` en `gradlew` | Primera ejecución de GitHub Actions | Permiso de ejecución `100755` en el wrapper |
| 5 | El CI fallaba con `Failed to find package 'platforms;android-37'` | Segunda ejecución de GitHub Actions | `52ee095`: el paquete real es `platforms;android-37.0` |
| 6 | Un doble toque en **Save** podía crear dos viajes duplicados | Test nuevo (`a double tap on Save stores a single trip`) | Guarda en `createTrip` (misma entrada → mismo viaje) + bandera en `AddEntryScreen.save()` |
| 7 | Tras rechazarse la escritura de una parada, la selección del mapa apuntaba a un pin que ya no existía | Test nuevo (`a stop that could not be saved rolls the trip back and warns`) | El *rollback* de `mutateTrip` vuelve a `TripSelected` del viaje |
| 8 | La guarda del error 6 descartaba un viaje *distinto* guardado mientras la primera escritura seguía en curso | Revisión de código | La guarda solo coincide con una llamada repetida con la misma entrada; los ids de viaje siguen siendo únicos dentro del mismo milisegundo |

---

## 5. Evidencias

- **CI:** cada ejecución queda registrada en la pestaña *Actions* del repositorio (ejecuciones de
  las ramas `feature/*` y de los PRs contra `develop`). Última suite en verde: 140 tests, 0 fallos.
- **Informes locales:** `app/build/reports/tests/testDebugUnitTest/index.html`, o bajo
  `%TEMP%/pamn-build/app/` cuando la ruta del proyecto supera los 140 caracteres.
- **Capturas de pantalla:** `docs/screenshots/` *(pendiente de añadir con las pruebas manuales)*.
