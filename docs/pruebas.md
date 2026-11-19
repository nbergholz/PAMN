# Pruebas y validación

Este documento recoge las pruebas de **Tripping**: los tests automatizados que se ejecutan en
cada build y en CI, los casos de prueba manuales con su resultado, el entorno probado y los
errores detectados con su corrección. Es la base del apartado *Pruebas y validación* de la
memoria.

---

## 1. Entorno de pruebas

| Elemento | Versión / detalle |
|---|---|
| Emulador usado para las pruebas manuales | `Medium_Phone_API_37.0` (Android API 37) |
| Versión mínima soportada por la app | `minSdk 24` (Android 7.0) — las pruebas manuales se repiten también en API baja cuando aplica |
| Sistema local de ejecución de tests | Windows + Android Studio JBR (Java 17), Gradle 9.6 (wrapper) |
| CI (GitHub Actions) | `ubuntu-latest`, Java 17 (Temurin), workflow `.github/workflows/android-tests.yml` |
| Cuentas de prueba | `test` / `passwort` y `test2` / `passwort` (nunca crear otras cuentas de prueba) |

**Cómo ejecutar los tests automatizados** (desde la raíz del repo):

```bash
# Windows
gradlew.bat testDebugUnitTest     # solo tests JVM
gradlew.bat assembleDebug         # compila la app

# Linux/macOS
./gradlew testDebugUnitTest
```

En GitHub Actions el workflow corre automáticamente en cada *push* a `feature/**` y en cada PR
contra `develop`/`main`: ninguna rama se integra sin que la suite entera pase.

---

## 2. Tests automatizados

**Total: 121 tests, 0 fallos** (JUnit 4 puro, sin dispositivo; corren en la JVM).

| Clase de test | Tests | Qué verifica |
|---|---:|---|
| `AppViewModelTest` | 80 | Lógica del ViewModel compartido: feed, viajes, paradas, mapa y selección, perfil, búsquedas, follows, likes, fotos, actividad/notificaciones, paginación y **todos los caminos de error con rollback** |
| `AuthViewModelTest` | 20 | Registro, login, logout, sesión restaurada, cambio y recuperación de contraseña, validaciones y errores de Firebase Auth (incluida la fuga de errores entre formularios) |
| `MapClusterTest` | 4 | Agrupación de pines cercanos: el viaje seleccionado nunca se agrupa, la vista previa de pulsación larga agrupa todo |
| `ActivityTest` | 4 | Pantalla de actividad: agrupación de entradas, resumen de actores, antigüedad en min/horas/días |
| `PhotonParserTest` | 4 | Parser del buscador de lugares: respuestas vacías o rotas, países con *bounds*, duplicados descartados |
| `RecoverableUsernameTest` | 3 | Recuperación del nombre de usuario (fallback al correo) |
| `TripDatesTest` | 3 | Etiquetas de fecha: día local vs. UTC, hora estable en cualquier dispositivo |
| `TripDraftSerializationTest` | 3 | Serialización del borrador del editor de viajes (sobrevive rotación de pantalla) |

### 2.1 Situaciones de error cubiertas (lo que pide el enunciado)

Cada una comprueba el **rollback** (el estado vuelve al original) y el **aviso al usuario**
(`writeError` / mensaje), no solo que "no truena":

| Código probado | Comportamiento verificado |
|---|---|
| `createTrip` con la escritura rechazada | El viaje optimista desaparece del feed, del perfil y del contador; se avisa |
| `updateTrip` con la subida de foto de borrador rechazada | La foto se descarga del borrador (ninguna URI local llega a Firestore) y se avisa; el resto del guardado sí se hace |
| `addPlaceToTrip` con la escritura rechazada | La parada optimista se revierte; la selección del mapa vuelve al viaje |
| `removeProfilePhoto` rechazado | Vuelve la foto anterior (el estado optimista no engaña) |
| `deleteTrip` rechazado | El viaje reaparece y se avisa |
| Paginación (`loadMoreFeed`) con fallo de red | `feedPageError` activo, sin página a medias, el reintento carga la página desde el mismo cursor |
| Like / follow / ajustes con escritura fallida | Cambio optimista revertido, lote atómico sin cambios, aviso |
| Cambio de correo | Si Firestore rechaza, el correo se **revierte también en Firebase Auth** (coherencia entre los dos sistemas) |
| Carga de datos con la red caída | `loadError` en lugar de cierre de la app; un segundo intento lo limpia |
| Doble toque en Save | Solo se crea **un** viaje y se notifica una sola vez |
| Doble toque en "Aceptar" (follow) | El seguidor se añade una sola vez (idempotencia) |

### 2.2 Concurrencia y vistas de otro dispositivo

- Un like llegado de otra dispositivo sobrevive una edición local (transacción sobre la copia más reciente).
- Cerrar sesión detiene los oyentes de *snapshots*: un evento tardío no rellena la sesión siguiente.
- Seguir un perfil público escribe los dos documentos en **un solo lote** (atomicidad).
- Los cambios optimistas se revierten si la escritura falla.

### 2.3 Invariantes de rendimiento y privacidad

- El feed y el perfil cargan **página a página** (nunca colecciones enteras) con cursor tipo `startAfter`.
- Las búsquedas son consultas de prefijo en servidor (no descargan la colección).
- Los perfiles privados/bloqueados no filtran resultados de viajes ni perfiles.
- Las fotos nunca envían URIs locales a Firestore: se guardan primero como *blob*.

---

## 3. Casos de prueba manuales

Entorno: emulador `Medium_Phone_API_37.0` (API 37), cuentas `test` y `test2`. Las dos
columnas de resultado se rellenan con cada ejecución:

| Condición | Acción | Resultado esperado | Resultado obtenido |
|---|---|---|---|
| Sin sesión guardada | Abrir la app e iniciar sesión con `test` / `passwort` | Entra y muestra el feed | — |
| Cualquier formulario | Rechazar el registro con un usuario ya existente | Error en el formulario de registro, sin llegar al de login | — |
| Sesión activa | Cerrar y volver a abrir la app | Entra sin pedir la contraseña | — |
| Feed con más de 20 viajes | Desplazarse hasta el final del feed | Carga la siguiente página sin parpadear; al final, "no hay más" | — |
| Mapa, sin viaje seleccionado | Pulsar un punto largo → **Save** | Se crea el viaje y su pin queda seleccionado | — |
| Idem, con Save pulsado dos veces muy rápido | Doble toque en **Save** | Se crea **un solo** viaje (regresión del error 6) | — |
| Viaje existente | Añadir una parada desde *Add Entry* | La parada y su pin aparecen; el viaje no cambia de orden en el feed | — |
| Editor de viaje | Cambiar nombre, paradas y pie de foto; guardar; reabrir | Los cambios persisten | — |
| Viaje propio | Borrarlo | Desaparece del feed, del perfil y del mapa | — |
| Modo avión activo | Intentar guardar un cambio en un viaje | Aviso de error y el cambio se revierte en pantalla (el viaje no queda "a medias") | — |
| Modo avión + scroll al final del feed | Esperar el fallo de página y reactivar la red; tocar reintentar | Aviso de error de página; al reintentar carga la página siguiente completa | — |
| Perfil público de `test2` | Seguirlo desde el perfil | El perfil pasa a "siguiendo" y sus viajes entran en el feed | — |
| Perfil privado de `test2` | Enviar solicitud | La solicitud queda pendiente; el contenido sigue bloqueado hasta aceptarla | — |
| Perfil con foto | Elegir foto de la galería | La foto aparece en el perfil y en la barra inferior | — |
| Perfil con foto | Reiniciar la app | La foto sigue ahí (blob en Firestore) | — |
| Perfil con foto | Quitar la foto | Vuelve la inicial | — |
| Viaje con foto añadida | Añadir una foto a una parada y guardar | Se guarda **sin aviso de error**; la foto se ve al abrir el viaje | — |
| Viaje con foto | Reiniciar la app | La foto sigue ahí (blob en el documento del viaje) | — |
| `test2` da "me gusta" a un viaje de `test` | Abrir la app de `test` | La campana indica actividad nueva; la entrada aparece en la pantalla de actividad | — |
| Pantalla de actividad | Marcar una entrada como leída | Solo esa entrada se marca | — |
| Mapa con varios pines juntos | Acercar el zoom | Los pines cercanos se agrupan en cluster; el viaje seleccionado nunca se agrupa | — |
| Búsqueda | Escribir un prefijo de persona/viaje | Solo coinciden los valores que **empiezan** por eso | — |

---

## 4. Errores detectados y correcciones

| # | Error detectado | Cómo se detectó | Corrección |
|---|---|---|---|
| 1 | Todas las fotos subidas se rechazaban en el paso de decodificación por límites | Prueba manual con fotos reales | `93b9d8c` — se aceptan fotos sin límites en el segundo paso |
| 2 | Las fotos de viaje **no se guardaban nunca** (404 de Cloud Storage); los tests seguían en verde porque corrían contra un doble | Prueba manual + prueba de integración con Firebase real | `a4eb63e` — migración a *blobs* en Firestore (sin Cloud Storage, que requeriría pago) |
| 3 | `saveTripPhoto` no devolvía unidad y no compilaba tras el cambio de firma | Build local | `899b905` |
| 4 | El CI fallaba con `Permission denied` en `gradlew` | Primer run de GitHub Actions | Permiso de ejecución `100755` en el wrapper |
| 5 | El CI fallaba con `Failed to find package 'platforms;android-37'` | Segundo run de GitHub Actions | `52ee095` — el paquete real es `platforms;android-37.0` |
| 6 | Doble toque en **Save** podía crear dos viajes duplicados | Test nuevo (`a double tap on Save stores a single trip`) | Guarda en `createTrip` + bandera en `AddEntryScreen.save()` |
| 7 | Tras rechazar la escritura de una parada, la selección del mapa apuntaba a un pin inexistente | Test nuevo (`a stop that could not be saved rolls the trip back and warns`) | El *rollback* de `mutateTrip` vuelve a `TripSelected` del viaje |

---

## 5. Evidencias

- **CI:** cada ejecución queda registrada en la pestaña *Actions* del repositorio (runs de la
  rama `feature/github-actions-tests` y de los PRs contra `develop`). Última suite en verde:
  121 tests, 0 fallos.
- **Reportes locales:** `%TEMP%/pamn-build/app/reports/tests/testDebugUnitTest/index.html`.
- **Capturas de pantalla:** `docs/screenshots/` *(pendiente de añadir con las pruebas manuales)*.
