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
| Entorno local de ejecución de tests | Windows + Android Studio JBR (Java 17), Gradle 9.9 (wrapper) |
| CI (GitHub Actions) | `ubuntu-latest`, Java 17 (Temurin), workflow [`.github/workflows/android-tests.yml`](../.github/workflows/android-tests.yml) |
| Cuentas de prueba | `test` / `passwort` y `test2` / `passwort`; `Pedro` guarda los viajes de demostración. No se crean otras cuentas de prueba |

**Cómo ejecutar los tests automatizados** (desde la raíz del repositorio):

```bash
# Windows
gradlew.bat testDebugUnitTest     # solo tests JVM
gradlew.bat assembleDebug         # compila la app
gradlew.bat lintDebug             # Android Lint, como en CI

# Linux/macOS
./gradlew testDebugUnitTest
```

En GitHub Actions el workflow se ejecuta en cada *push* a `feature/**`, `release/**`, `hotfix/**`,
`develop` y `main`, y en cada PR contra `develop` o `main`, de modo que cada PR muestra si la suite
entera pasa antes de integrarlo. En paralelo, un segundo job ejecuta **Android Lint** (`lintDebug`), que
hace fallar el CI si encuentra errores; los avisos aparecen en el log del job y el informe HTML completo
se adjunta a cada ejecución como artefacto `lint-report` (en local: `app/build/reports/lint-results-debug.html`).
La primera ejecución local (24/11/2026) dio 0 errores y 38 avisos; tras limpiar recursos sin usar y
pequeños avisos de código quedaron 22. Después, las alturas de ventana se leen con `LocalWindowInfo`
(en lugar de `screenHeightDp`) y los recursos de los pines con `LocalResources` (18 avisos). Tras
actualizar las dependencias y las herramientas (Gradle 9.9, Kotlin 2.4, Compose BOM 2026.11,
Firebase BoM 35) quedan 4 avisos: tres del icono del lanzador y la versión nueva de AGP, que se
mantiene en 9.4.1 porque Android Studio todavía no admite la 9.5 y no podía sincronizar el proyecto.

---

## 2. Tests automatizados

**Total: 157 tests, 0 fallos** (JUnit 4 puro, sin dispositivo; se ejecutan en la JVM). Las reglas de
seguridad de Firestore tienen además su propia suite (sección 2.4).

| Clase de test | Tests | Qué verifica |
|---|---:|---|
| `AppViewModelTest` | 94 | Lógica del ViewModel compartido: feed, viajes, paradas, mapa y selección, perfil, búsquedas, seguimientos, likes, fotos, actividad y notificaciones, paginación, deshacer eliminaciones y **todos los caminos de error con su rollback** |
| `AuthViewModelTest` | 21 | Registro, inicio y cierre de sesión, sesión restaurada, cambio y recuperación de contraseña, validaciones y errores de Firebase Auth (incluida la fuga de errores entre formularios) |
| `OnboardingTest` | 5 | Tour de bienvenida: pantalla inicial en el primer inicio / tras el tour / con sesión iniciada, seis páginas, permiso de notificaciones pedido solo en la última página |
| `MapClusterTest` | 4 | Agrupación de pines cercanos: el viaje seleccionado nunca se agrupa, la vista previa de pulsación larga lo agrupa todo |
| `ActivityTest` | 4 | Pantalla de actividad: agrupación de entradas, resumen de actores, antigüedad en minutos/horas/días |
| `PhotonParserTest` | 4 | Parser del buscador de lugares: respuestas vacías o rotas, países con *bounds*, duplicados descartados |
| `RecoverableUsernameTest` | 3 | Recuperación del nombre de usuario (alternativa: el correo) |
| `TripDatesTest` | 3 | Etiquetas de fecha: día local frente a UTC, hora estable en cualquier dispositivo |
| `TripDraftSerializationTest` | 3 | Serialización del borrador del editor de viajes (sobrevive a la rotación de pantalla) |
| `ChangedFieldsTest` | 4 | Las actualizaciones solo escriben los campos que cambian (lo que exigen las reglas de seguridad): sin cambios no se escribe nada, un campo nulo que sigue nulo no se añade |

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
| Nombre de usuario ocupado durante el guardado | Otra cuenta reclama el nombre entre la comprobación y la transacción: se muestra "nombre ocupado", el correo vuelve en Firebase Auth y el perfil no cambia |
| Correo ya usado por otra cuenta | Lo rechaza Firebase Auth; Firestore no se toca |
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

### 2.4 Reglas de seguridad de Firestore

**34 tests, 0 fallos** en [`firebase/test/firestore.rules.test.ts`](../firebase/test/firestore.rules.test.ts)
(Vitest contra el emulador local de Firestore, proyecto `demo-tripping`; se ejecutan con `npm test` en
`firebase/`). Cada regla tiene al menos un caso permitido y uno rechazado:

- Lectura de perfiles y viajes solo con sesión; los nombres de usuario se leen de uno en uno sin sesión
  (inicio de sesión por nombre), pero la colección no se puede listar.
- Registro: el perfil solo se crea junto con su reserva de nombre, sin seguidores y sin correo.
- Perfil propio y cambio de nombre (con reserva del nuevo nombre y liberación del antiguo); nadie más
  puede editarlo.
- Seguir y dejar de seguir un perfil público (los dos documentos en el mismo lote), solicitudes a
  perfiles privados (enviar, retirar, aceptar, rechazar); nadie puede añadir a otra persona.
- Viajes: crear (también cuando la foto se guarda antes que el viaje), editar y borrar solo por su
  autor; cualquiera puede dar y quitar su propio like, nunca el de otro.
- Limpieza de "Eliminar cuenta": quitar el propio uid de los documentos de otros y borrar los propios.
- `user_private` y la lista de actividad, como antes.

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
| Cuenta de prueba nueva (no `test`/`test2`/`Pedro`) | Ajustes → Eliminar cuenta con una contraseña incorrecta | Mensaje de error; no se borra nada | — |
| Ídem, con viajes, likes y seguidores | Ajustes → Eliminar cuenta con la contraseña correcta | Vuelve al inicio de sesión; la cuenta ya no puede entrar; sus viajes, likes y relaciones desaparecen de las demás cuentas | — |
| Add stop con el borrador lleno | Tocar la X del deshacer | Pregunta "¿Descartar esta parada?"; con *Cancel* el borrador se conserva | ✅ Ejecutado esta ronda (ver más abajo) |
| Add stop con una foto elegida | Tocar la X de la foto | Pregunta "¿Quitar la foto?"; con *Cancel* la foto se conserva | ✅ Ejecutado esta ronda (ver más abajo) |
| Editor de viaje | Borrar la parada seleccionada (única del viaje) | *Save changes* se deshabilita y se avisa "Un viaje necesita al menos una parada con nombre." | ✅ Ejecutado esta ronda (ver más abajo) |
| Ajustes → Idioma | Cambiar el idioma a español | Toda la interfaz (incluidos los textos nuevos) se muestra en español | ✅ Ejecutado esta ronda (ver más abajo) |

### 3.0 Ejecución manual de esta ronda (22/11/2026)

**Método.** Emulador `Medium_Phone_API_37.0` (API 37, 420 dpi, cuenta `test`); las pulsaciones se
hicieron con `adb shell input` y el estado de los diálogos con `uiautomator dump`.

- **Descarte del borrador** (*Add Entry*): con el formulario con nombre de viaje, la X abre el
  diálogo de confirmación (*Cancel* conserva el borrador).
- **Quitar foto** (*Add Entry*): con una foto añadida, la X de la foto abre "¿Quitar la foto?"; con
  *Cancel* la foto se conserva.
- **Editor de viaje**: al borrar la parada, *Save changes* se deshabilita y se muestra el aviso de
  "una parada con nombre".
- **Idioma**: ajuste en Ajustes → español; la interfaz se muestra en ese idioma, incluidos los textos
  nuevos.

**Correcciones aplicadas tras los fallos encontrados**: los textos nuevos se completaron en
`values/strings.xml` y `values-es/strings.xml` (i18n) y el aviso se expone con una cadena nueva
(`edit_trip_needs_stop`).

### 3.1 Auditoría de accesibilidad (WCAG 2.1 AA, 21/11/2026)

**Método.** En el emulador `Medium_Phone_API_37.0` (420 dpi, cuenta `test`) se recorrieron todas las
pantallas: tour, login, registro, mapa, creación de entrada, feed, detalle y edición de viaje,
perfil, actividad, ajustes y diálogos. En cada una se volcó el árbol de accesibilidad con
`uiautomator dump`, que es lo que lee TalkBack, y un script comprobó dos cosas: elementos
interactivos de menos de 48 × 48 dp y elementos interactivos sin etiqueta. Después se repitió el
recorrido con el tamaño de fuente del sistema al **200 %** (`font_scale 2.0`, WCAG 1.4.4). Los
contrastes se calcularon con la fórmula de WCAG para todos los pares de colores del tema claro y
del oscuro. No se usó la app Accessibility Scanner porque necesita la Play Store con una cuenta
de Google.

**Resultado general.** Todos los textos cumplen 4.5:1 en ambos temas. Todos los elementos
interactivos miden al menos 48 dp y tienen etiqueta. Con la fuente al 200 % ninguna pantalla
pierde contenido ni funciones: los textos largos se acortan con "…" y el texto completo sigue
en el detalle. Los errores de los formularios se anuncian. Se encontraron y corrigieron estos
problemas:

| # | Problema | Criterio WCAG | Corrección |
|---|---|---|---|
| A1 | El borde de los campos de texto, interruptores y puntos del tour (`outline`) tenía 1.3:1 sobre el fondo crema (1.8:1 en el tema oscuro) | 1.4.11 (3:1 para componentes) | `outline` nuevo: `#867D6C` (3.5:1) y `#7A8DA1` en oscuro (4.5:1); los separadores decorativos usan `outlineVariant` |
| A2 | Los pines del mapa se dibujan en la superficie de MapLibre: TalkBack no los veía y el mapa se anunciaba con el texto genérico de MapLibre | 1.1.1, 2.1.1 | El mapa se describe ("Map with 6 pins of 2 trips") y ofrece cada viaje como acción de accesibilidad ("Show trip …"), que equivale a tocar su primer pin |
| A3 | El avatar junto a cada burbuja del feed medía 34 dp y TalkBack solo leía la inicial | Regla del proyecto de 48 dp (2.5.5 es AAA), 4.1.2 | Área táctil de 48 dp con el mismo círculo de 34 dp; se anuncia "Profile of anna, button" |
| A4 | El interruptor "Private profile" no tenía nombre ("On, switch") | 4.1.2 | Toda la fila es el interruptor (`toggleable`), como los de notificaciones |
| A5 | Los avatares leían la inicial ("T") aunque hubiera foto, también la foto ampliable del perfil | 1.1.1 | La inicial es decorativa; la foto ampliable se anuncia "Profile photo of …" y la de la actividad "Profile of …" |
| A6 | Los títulos de pantalla y de sección no eran encabezados, así que no se podía saltar entre ellos | 1.3.1, 2.4.6 | `heading()` en todos los títulos de pantalla, en las secciones de ajustes, creación, búsqueda y edición, y en cada parada del detalle |
| A7 | Los mensajes de éxito y error de Ajustes (p. ej. "Password changed") no se anunciaban | 4.1.3 | `liveRegion` educada, como en login y registro |
| A8 | El contador de likes se leía suelto ("1") después del botón | 1.3.1 | El número es el estado del botón: "Like trip, 1 like" |
| A9 | Los contadores de seguidores/seguidos no tenían rol de botón | 4.1.2 | `Role.Button` con la acción "Show list" y altura mínima de 48 dp |
| A10 | Al 200 % el número del distintivo de la campana quedaba cortado y además se leía dos veces | 1.4.4 | El número mantiene su tamaño (el recuento ya está en la descripción de la campana) y no se lee aparte |

El estado de los 50 criterios WCAG 2.1 de nivel A y AA, con evidencias y puntos abiertos, está en
[wcag-checklist.md](wcag-checklist.md) (en inglés).

**Pendiente de comprobar a mano.** Hace falta un recorrido completo con TalkBack activado, sobre
todo el menú de acciones del mapa (A2), porque `adb` no puede hacer los gestos de TalkBack. Los
anuncios al cambiar de pantalla ya se comprobaron con TalkBack (sección 3.4).

### 3.2 Reglas de seguridad de Firestore (24/11/2026)

**Método.** Tras limpiar los datos existentes a mano y publicar las reglas en la consola de Firebase,
se repitieron los flujos en el emulador con las cuentas `test`, `test2` y `Pedro`. Todos funcionan
salvo el cambio de correo, que falló hasta corregir la configuración de Firebase Auth (error 10).

- **Inicio de sesión** con correo y con nombre de usuario; restablecer la contraseña por nombre.
- **Ajustes**: cambio de nombre (y nuevo inicio de sesión con el nombre nuevo) y cambio de correo.
- **Perfiles**: el propio muestra el correo; los de otros usuarios no muestran ninguno.
- **Perfil público**: seguir y dejar de seguir.
- **Perfil privado**: enviar, retirar, aceptar y rechazar una solicitud de seguimiento.
- **Likes**: dar y quitar un like en un viaje de otra persona.
- **Viajes**: crear con fotos, editar, quitar una foto y borrar.
- **Notificaciones push**: siguen llegando para likes, solicitudes y viajes nuevos.

### 3.3 Actualización de dependencias y APIs obsoletas (26/11/2026)

**Método.** Tras actualizar las dependencias (Compose BOM 2026.11, Firebase BoM 35, Kotlin 2.4,
Gradle 9.9) y sustituir las APIs que Compose marca como obsoletas (campos de contraseña con
`OutlinedSecureTextField` y `TextFieldState`; `rememberBottomSheetState` en el mapa), se recorrió la
app en el emulador (`Medium_Phone_API_37.0`, cuenta `test`). No hubo ningún cierre inesperado.

- **Mapa**: la hoja inferior se abre al tocar un pin (280 dp; en horizontal, el 40 % de la altura),
  se expande, se oculta deslizando, con el botón atrás o tocando el mapa, y se vuelve a abrir.
- **Contraseñas** (inicio de sesión, registro, Ajustes y borrar cuenta): el texto se oculta, el
  icono del ojo lo muestra; los errores de validación (campo vacío, menos de 8 caracteres,
  contraseñas distintas, contraseña incorrecta) aparecen y se borran al escribir en ese campo; la
  tecla Hecho envía el formulario; tras guardar, los campos se vacían. El botón **Delete** sigue
  desactivado con el campo vacío y una contraseña incorrecta no borra la cuenta.
- **Resto**: feed con fotos, detalle de viaje, like y quitar like, búsqueda de personas, perfil
  privado de otro usuario, lista de seguidores, actividad, nueva entrada (colores de pin, búsqueda de
  lugares con Photon y selector de ubicación en vertical y horizontal), cerrar sesión e iniciarla.
- **No probado en esta ronda**: subir fotos nuevas y la llegada de notificaciones push.

### 3.4 TalkBack y rendimiento (26/11/2026)

**TalkBack: método.** TalkBack 17 activado en el emulador `Medium_Phone_API_37.0` (cuenta `test`)
con el registro detallado de sus opciones de desarrollador, que escribe en `logcat` cada texto que
va a leer. Las pantallas se abrieron con toques de `adb` y se anotó lo que anunciaba TalkBack. No se
pudo recorrer cada pantalla elemento a elemento: los gestos y las teclas que inyecta `adb` llegan
directamente a la app y TalkBack no los procesa, y el volcado de su árbol de nodos también necesita
un gesto. Ese recorrido sigue pendiente de hacerse a mano.

| Comprobación | Resultado |
|---|---|
| Cambiar de pestaña | Correcto: "selected, Profile, Tab, 3 of 3" |
| Abrir Ajustes, Actividad, detalle de viaje, perfil ajeno o nueva entrada | **Fallo (2.4.2):** solo se oía "Back, Button"; el título de la pantalla no se anunciaba. Corregido: estas pantallas son ahora paneles (`semantics { paneTitle = … }` en la raíz) y TalkBack dice "Settings", "Activity", "Trip", "Profile of niko", "New entry" |
| Abrir la lista de seguidores | Correcto: "Dialog, Followers" |
| Volver atrás | El foco va al primer elemento de la pantalla anterior (flecha, buscador o campana), no al elemento que abrió la pantalla (2.4.3, pendiente) |
| Mapa | Se anuncia "Map with 8 pins of 2 trips. Use actions to show a trip." y TalkBack indica que hay acciones; ejecutarlas necesita el gesto de TalkBack |

**Rendimiento: método.** *Build* de depuración en el mismo emulador, primero con su configuración
normal (6 núcleos, 4 GB) y después con 2 núcleos para simular un móvil de gama baja. No se pudo bajar
la RAM a 2 GB: el emulador la sube a 4 GB con esta imagen (API 37). Se midieron el arranque en frío
(`am start -W`), los fotogramas al desplazar el feed y mover el mapa (`dumpsys gfxinfo`) y la memoria
(`dumpsys meminfo`). Como referencia se midió también la app de Ajustes del sistema.

| Medida | 6 núcleos | 2 núcleos |
|---|---|---|
| Arranque en frío (mediana de 3) | 3,6 s | 3,6 s |
| Feed: fotogramas lentos / mediana | 72 % / 48 ms | 94 % / 77 ms |
| Mapa: fotogramas lentos / mediana | 91 % / 53 ms | 93 % / 44 ms |
| Ajustes del sistema (referencia) | 58 % / 48 ms | 96 % / 61 ms |
| Memoria total (PSS): feed / mapa | 216 / 286 MB | 216 / 296 MB |
| *Heap* de Java | 17–21 MB | 17–21 MB |

**Conclusiones.**

- Los tiempos de fotograma no sirven para juzgar la app: el emulador va al límite en este ordenador
  (≈1 GB de RAM libre) y hasta los Ajustes del sistema pierden más de la mitad de los fotogramas.
  Habría que medir en un móvil real con la *build* de *release*.
- La memoria es estable y baja en el lado de Java (≈20 MB). Con `send-trim-memory` (hasta
  `COMPLETE`) la app no se cierra.
- **Muerte del proceso:** con la app en segundo plano en el detalle de un viaje se mató el proceso;
  al volver, la app restauró la misma pantalla y el botón atrás llevó al perfil.
- **Fuga de memoria nativa en el mapa (error 13):** en 40 ciclos de navegación el *heap* nativo pasó
  de 76 a 294 MB. Abrir 15 veces un viaje no lo hace crecer; volver 15 veces a la pestaña Mapa sí
  (≈6 MB por visita). Esa memoria no se libera ni con `send-trim-memory` ni forzando el recolector
  de basura. Un volcado del *heap* mostró que los objetos Java de los mapas anteriores sí se liberan:
  la memoria se pierde en la parte nativa del renderizador Vulkan de MapLibre 13.8 (con la variante
  OpenGL crecía diez veces menos, pero en el emulador no dibujaba ningún texto). **Corregido:** la
  pestaña Mapa usa un único mapa mientras dura la sesión (`RetainedTripMap`) en vez de crear uno por
  visita. Tras el cambio, 30 visitas al mapa no hacen crecer el *heap* nativo (88 → 81 MB); los
  pines, la pulsación larga, el zoom y el giro de pantalla siguen funcionando, y el mapa conserva la
  vista al volver. El selector de ubicación de "Nueva entrada" sigue creando su propio mapa cada vez
  que se abre.
- **La *build* de *release* se cerraba al arrancar (error 12).** Corregido: R8 optimiza ahora toda
  la app. Con la APK de *release* firmada con la clave de depuración se repitió una prueba de humo
  sin ningún cierre: mapa con los pines, feed con fotos, dar y quitar un like, detalle de viaje,
  perfil, seguidores, actividad, ajustes, búsqueda de lugares con Photon y un borrador de entrada
  que se restauró tras matar el proceso. Con 2 núcleos, la *release* arranca en 2,8 s, pierde el
  66 % de los fotogramas en el feed (94 % en depuración) y usa 145 MB (216 MB en depuración). La APK
  pasa de 58,6 a 54,4 MB.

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
| 9 | Los *blobs* de fotos eliminadas de un viaje se quedaban en el documento: la limpieza escribía el mapa con `merge`, que fusiona los mapas anidados clave a clave y no borra nada | Revisión de código al escribir las reglas de seguridad | La limpieza sustituye el mapa entero con `update` |
| 10 | Cambiar el correo en Ajustes siempre fallaba con un error genérico: la protección contra la enumeración de correos de Firebase Auth (activada por defecto en proyectos nuevos) bloquea `updateEmail` | Prueba manual tras publicar las reglas de seguridad | Protección desactivada en la consola (Authentication → Settings → User actions); documentado en [firebase/README.md](../firebase/README.md) |
| 11 | Android Studio no podía sincronizar el proyecto tras actualizar AGP a 9.5.3 (versión más nueva que la que admite el IDE); en la línea de comandos el build funcionaba | Sincronización de Gradle en Android Studio | AGP se mantiene en 9.4.1 (comentario en `libs.versions.toml`) |
| 12 | La *build* de *release* (con R8) se cierra al arrancar: `IllegalAccessError` al leer DataStore (usado por Firebase), porque R8 mueve `kotlin.text.StringsKt__StringBuilderKt` fuera de su paquete y su superclase, privada del paquete, deja de ser accesible. Las *builds* de depuración no usan R8 | Prueba de rendimiento con la APK de *release* firmada con la clave de depuración (26/11/2026) | El origen era `packageScope` en el bloque `optimization` de `app/build.gradle.kts` (de la plantilla inicial), que activa el modo parcial de R8. Se quitó: R8 optimiza toda la app, que no usa reflexión para sus datos. Prueba de humo de la *release* sin cierres (sección 3.4) |
| 13 | Cada visita a la pestaña Mapa deja ≈6 MB de memoria nativa sin liberar (76 → 294 MB en 40 ciclos), aunque `TripMapView` llama a `onDestroy()` | Prueba de rendimiento con `dumpsys meminfo` (26/11/2026) | La memoria se pierde dentro del renderizador Vulkan de MapLibre, no en la app. La pestaña Mapa reutiliza un único mapa durante la sesión (`RetainedTripMap`, creado por encima del `NavHost`); 30 visitas sin crecimiento (sección 3.4) |
| 14 | Al abrir una pantalla, TalkBack solo leía "Back, Button" y no el título (WCAG 2.4.2) | Comprobación con TalkBack (26/11/2026) | Las pantallas abiertas encima de otra son paneles (`semantics { paneTitle = … }` en la raíz); TalkBack anuncia su título |

---

## 5. Evidencias

- **CI:** cada ejecución queda registrada en la pestaña *Actions* del repositorio (ejecuciones de
  las ramas `feature/*` y de los PRs contra `develop`). Última suite en verde: 157 tests, 0 fallos.
- **Informes locales:** `app/build/reports/tests/testDebugUnitTest/index.html`, o bajo
  `%TEMP%/pamn-build/app/` cuando la ruta del proyecto supera los 140 caracteres.
- **Capturas de pantalla:** las capturas reales de la app están en
  `app/src/main/res/drawable-nodpi/onboarding_*.webp` (tour de bienvenida y README); las de las
  pruebas manuales se añadirán a la memoria final.
