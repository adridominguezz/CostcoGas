# Costco Gas Widget

Widget de pantalla de inicio para Android que muestra el precio de gasolina
de una gasolinera Costco, publicado periódicamente como texto en un
canal/grupo de Telegram que el usuario **sigue pero no administra**.

## Por qué esta arquitectura

Un bot de Telegram (Bot API) solo puede leer mensajes de chats donde ha sido
añadido con permisos. Como no controlamos el canal, la única forma de leerlo
es actuar como la cuenta de Telegram real del usuario mediante **MTProto**, a
través de **TDLib** (la librería cliente oficial de Telegram).

Todo ocurre en el dispositivo: no hay backend ni servidor intermedio. El
login, la escucha del canal, el parseo del precio y la actualización del
widget se ejecutan localmente. Para mantener la conexión viva de forma
fiable pese a las políticas agresivas de Android en segundo plano, se usa un
**foreground service** con notificación persistente de baja prioridad. El
widget **no hace polling**: se repinta por evento en cuanto el servicio
detecta un mensaje nuevo con un precio (`updatePeriodMillis="0"` en la
configuración del widget).

## Estructura del proyecto

```
app/src/main/java/com/adri/costcogaswidget/
  MainActivity.kt                       - Login de Telegram + control del servicio
  telegram/TdLibManager.kt              - Wrapper del Client de TDLib
  telegram/TelegramForegroundService.kt - Foreground service que mantiene la sesión viva
  util/PriceParser.kt                   - Regex para extraer el precio del texto del mensaje
  widget/GasPriceWidgetProvider.kt      - AppWidgetProvider, pintado por evento
app/src/main/res/layout/activity_main.xml
app/src/main/res/layout/widget_gas_price.xml
app/src/main/res/xml/gas_price_widget_info.xml
```

## 1. Obtener `api_id` / `api_hash`

1. Entra en https://my.telegram.org con tu número de teléfono.
2. Ve a **API development tools**.
3. Rellena el formulario (nombre de app y de plataforma pueden ser
   cualquier cosa, p. ej. "CostcoGasWidget" / "Android").
4. Copia el `api_id` (numérico) y el `api_hash` (cadena hexadecimal) que te
   genera. Son credenciales sensibles ligadas a tu cuenta: no las compartas
   ni las subas a git.

## 2. Compilar u obtener TDLib para Android

No existe artefacto Maven oficial de TDLib, así que hay que compilarlo tú
mismo (o usar un binario de un tercero de confianza) y colocar los ficheros
resultantes a mano:

- `app/libs/tdlib.jar` — las clases Java (`org.drinkless.tdlib.*`).
- `app/src/main/jniLibs/<abi>/libtdjni.so` — una copia por cada ABI que
  quieras soportar (como mínimo `arm64-v8a`; opcionalmente `armeabi-v7a` y
  `x86_64` para emuladores/dispositivos de 32 bits o Intel).

### Opción A: compilar desde el código oficial

Sigue la guía oficial de compilación para Android:
https://github.com/tdlib/td#building

Resumen del flujo habitual:

```bash
git clone https://github.com/tdlib/td.git
cd td
# Sigue example/android/README.md del propio repo de TDLib, que usa el NDK
# y CMake para generar libtdjni.so por cada ABI, y genera el .jar con las
# clases Java (org.drinkless.tdlib.Client, TdApi, etc.).
```

Al terminar tendrás algo como:

```
td/example/android/app/libs/tdlib.jar
td/example/android/app/src/main/jniLibs/arm64-v8a/libtdjni.so
td/example/android/app/src/main/jniLibs/armeabi-v7a/libtdjni.so
td/example/android/app/src/main/jniLibs/x86_64/libtdjni.so
```

Copia esos ficheros a las rutas equivalentes de este proyecto
(`app/libs/tdlib.jar` y `app/src/main/jniLibs/<abi>/libtdjni.so`).

### Opción B: usar un AAR/binarios prebuilt de terceros

Si usas binarios prebuilt de un tercero, verifica la fuente y la versión de
TDLib antes de confiar en ellos, y coloca el `.jar` y los `.so` en las
mismas rutas indicadas arriba.

Estos binarios están excluidos de git por `.gitignore` (son pesados y
específicos de la máquina/versión de NDK usada para compilarlos), así que
cada desarrollador debe generarlos/descargarlos localmente.

## 3. Configurar `local.properties`

Copia la plantilla y rellena tus valores reales:

```bash
cp local.properties.example local.properties
```

```properties
sdk.dir=/ruta/a/tu/Android/sdk
telegram.api_id=TU_API_ID
telegram.api_hash=TU_API_HASH
telegram.chat_id=0   # lo rellenarás en el paso 5, tras hacer login
```

`local.properties` está en `.gitignore`: nunca se sube al repositorio.
Estos valores llegan al código Kotlin vía `BuildConfig.TELEGRAM_API_ID`,
`BuildConfig.TELEGRAM_API_HASH` y `BuildConfig.TELEGRAM_CHAT_ID`.

## 4. Compilar e instalar

```bash
./gradlew installDebug
```

(o abre el proyecto en Android Studio y pulsa "Run").

## 5. Login y averiguar el `chat_id` del canal

1. Abre la app. Introduce tu número de teléfono (con prefijo internacional,
   p. ej. `+34...`) y pulsa **Enviar código**.
2. Telegram te enviará un código (por SMS o a otra sesión de Telegram ya
   abierta). Introdúcelo y pulsa **Verificar**.
3. Si tu cuenta tiene verificación en dos pasos, aparecerá un campo de
   contraseña adicional.
4. Una vez el estado indique "sesión iniciada correctamente", pulsa
   **Debug: listar chats**. Verás una lista `chat_id -> título` de todos tus
   chats, incluyendo el canal/grupo de Costco.
5. Copia el `chat_id` del canal (normalmente un número negativo grande, p.
   ej. `-1001234567890` para canales/supergrupos) y ponlo en
   `local.properties` como `telegram.chat_id`.
6. Vuelve a compilar/instalar la app (`./gradlew installDebug`) para que el
   nuevo `chat_id` quede embebido en `BuildConfig`.

## 6. Instalar el widget y arrancar el servicio

1. En la app, pulsa **Iniciar servicio de escucha**. Aparecerá una
   notificación persistente de baja prioridad ("Escuchando precio de
   gasolina…").
2. Pulsa **Desactivar optimización de batería** para excluir la app de
   Doze/App Standby (recomendado, ver limitaciones más abajo).
3. Ve a la pantalla de inicio, mantén pulsado un hueco vacío → **Widgets** →
   busca "Costco Gas Widget" → arrástralo a la pantalla.
4. **Qué esperar la primera vez**: el widget se mostrará vacío (`-- €/L`,
   "Sin datos aún") hasta que llegue el siguiente mensaje con precio en el
   canal. No hay forma de "forzar" una actualización retroactiva de
   mensajes antiguos salvo que se implemente explícitamente (no incluido
   por defecto). En cuanto llegue un mensaje nuevo cuyo texto contenga un
   precio reconocible, el widget se actualizará automáticamente.

## Ajustar el reconocimiento de precios

El formato exacto del mensaje del canal no se conoce con certeza. La lógica
vive en `util/PriceParser.kt`, con dos regex documentadas:

- Prioriza un número seguido de `€` (p. ej. `1,679€`, `1.679 €`).
- Si no encuentra eso, intenta un número seguido opcionalmente de `€`/`/L`.

Si el canal usa un formato distinto, ajusta esas expresiones regulares; es
el único sitio que hay que tocar.

## Limitaciones conocidas

- **Optimización de batería por fabricante**: en Xiaomi (MIUI), Huawei
  (EMUI), OPPO, etc., excluir la app de la optimización de batería estándar
  de Android puede no ser suficiente. Estos fabricantes tienen listas
  adicionales ("Inicio automático", "Apps protegidas", gestor de batería...)
  donde también hay que añadir la app manualmente para que el foreground
  service sobreviva a largo plazo.
- **Es tu cuenta personal la que queda conectada**: TDLib inicia sesión con
  tu cuenta real de Telegram (no un bot). Esa sesión queda activa como un
  "dispositivo" más en tu cuenta (visible en Ajustes → Dispositivos de
  Telegram) mientras la app exista y tenga la sesión guardada en
  `context.filesDir`. Si desinstalas la app o borras sus datos, tendrás que
  volver a iniciar sesión.
- **Mantenimiento de TDLib**: no hay artefacto Maven oficial, así que
  actualizar TDLib implica recompilar manualmente los binarios (`.jar` +
  `.so`) siguiendo la guía oficial cada vez que quieras una versión nueva.
- **Sin backend**: si desinstalas la app o cambias de dispositivo, hay que
  repetir el login y volver a averiguar el `chat_id` (aunque normalmente no
  cambia).

## .gitignore relevante

- `local.properties` (credenciales reales).
- `app/libs/tdlib.jar` y `app/src/main/jniLibs/**/*.so` (binarios de TDLib,
  generados/descargados localmente por cada desarrollador).
- Directorios de build de Gradle/Android Studio.
