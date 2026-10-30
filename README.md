# predice_ — Teclado Android que aprende tu forma de escribir

Teclado (IME) para Android que se entrena **mientras escribes en WhatsApp,
Telegram, notas o cualquier app**. Predice tu siguiente palabra en la barra de
candidatos, y la app es solo el panel donde miras tus métricas.

**100% local por diseño: la app ni siquiera declara el permiso de internet.**
Nada de lo que escribes sale del teléfono. Los campos de contraseña nunca se
registran.

## Cómo funciona

- **Teclado (`PrediceIME`)**: layouts configurables estilo Gboard — **ES (con
  ñ)**, **EN** y **中文 (pinyin)** — que rotan con la tecla **🌐**. Los activas
  o desactivas en el panel de la app. La tecla **?123** abre la página de
  **números y símbolos** (`1-0`, `@ # $ % & * ( ) _ + = / : ; " ' ! ?`) y
  **ABC** vuelve a las letras.
- **Modo pinyin real**: con el layout 中文 activo escribes la sílaba (`ni`,
  `hao`, `zhong`…) y la barra de candidatos muestra los **hanzi más
  frecuentes** (你, 好, 中…). Espacio acepta el primer candidato; `nv`/`lv`
  cubren nü/lü. Cada carácter confirmado **también entrena el modelo**: con el
  tiempo aprenderá qué caracteres chinos usas y en qué contexto.
- **Aprendizaje continuo**: cada palabra que completas (al pulsar espacio,
  punto, enter…) entrena un modelo de n-gramas (unigramas + bigramas +
  trigramas con backoff).
- **Multilingüe real**: aprende lo que escribes tal cual — spanglish,
  anglicismos, mezclas de idiomas — y **nunca te corrige**. Si escribes
  "voy al gym después del meeting", aprenderá a predecir `gym` tras "voy al".
- **Modelo listo**: hasta reunir 250 palabras y 40 distintas, el teclado muestra
  una barra de progreso de entrenamiento. Al llegar, te avisa en el momento y
  aparecen las predicciones (siguiente palabra según contexto + autocompletado
  de la palabra que estás tecleando). Tocar una sugerencia la inserta y
  **refuerza** el modelo.
- **Panel (`MainActivity`) — qué dicen de ti tus mensajes**: **retrato
  narrativo** (franja horaria dominante, día fuerte de la semana, día récord,
  preguntas vs exclamaciones, longitud de tus frases, tu muletilla, teclas
  ahorradas, racha), actividad de **tu semana**, **evolución** acumulada de
  30 días, **reloj de escritura** (madrugada/mañana/tarde/noche), **puntuación
  y tono** (puntos, comas, !, ?, media por frase), **vocabulario** (diversidad
  léxica, palabras de un solo uso, % con ñ y con tilde), tus palabras más
  usadas, giros favoritos, **frases hechas** (trigramas) y **muletillas**
  (palabras cortas muy repetidas, filtrando las funcionales). Además: estado
  del modelo, activación de **idiomas del teclado** (ES / EN / 中文) y
  exportar / importar el modelo en JSON y borrado completo.

## Instalación y activación

1. Instala la APK (ver "Compilar" abajo).
2. Abre **predice_** y pulsa **«1 · Activar teclado en Ajustes»** → activa
   *predice_* en la lista de teclados.
3. Pulsa **«2 · Elegir predice_ como teclado»** y selecciónalo.
4. Abre WhatsApp/Telegram/lo que sea y escribe con normalidad. El teclado
   aprende solo; tú solo vuelves a la app para ver las métricas.

## Compilar la APK

### GitHub Actions (recomendado)

El token con que se creó este repo no permitía escribir en `.github/workflows/`,
así que el workflow está en `ci/build-apk.yml`. Actívalo una vez (1 minuto):

1. Abre `ci/build-apk.yml` en GitHub → lápiz (Edit).
2. En el nombre del archivo escribe `.github/workflows/build-apk.yml`.
3. Commit. Desde entonces cada push compila la APK: pestaña **Actions** →
   ejecución *Build APK* → artifact **predice-debug-apk**.

### Local

Requiere JDK 17 y Android SDK (platform 34):

```bash
gradle assembleDebug
# APK en app/build/outputs/apk/debug/app-debug.apk
```

## Estructura

```
app/src/main/java/com/predice/ime/
    PrediceIME.kt          → servicio de teclado: construcción dinámica de
                             teclas, páginas letras/símbolos, rotación de
                             idiomas (🌐), modo pinyin, entrenamiento en vivo,
                             detección de campos de contraseña
    PredictorEngine.kt     → motor de n-gramas + estadísticas (horarios,
                             puntuación, diversidad, muletillas…) +
                             persistencia (SharedPreferences, JSON exportable)
    KeyboardLayouts.kt     → layouts ES / EN / 中文, página de símbolos y
                             preferencias de idiomas activos
    PinyinData.kt          → tabla pinyin → hanzi (406 sílabas, ordenadas
                             por frecuencia)
app/src/main/java/com/predice/app/
    MainActivity.kt        → panel de métricas + gestión del modelo
app/src/main/res/
    layout/keyboard_view.xml → filas vacías (las rellena el IME) + barra de
                               candidatos/entrenamiento
    xml/method.xml           → declaración del IME
web/                       → prototipo web original (archivo histórico; la v2
                             es nativa y no depende de él)
```

## Notas y límites honestos

- El modelo no "des-aprende": borrar texto no resta entrenamiento (es
  incremental por diseño). Si quieres reiniciar, usa «Borrar todo».
- Es una APK de depuración (firmada con certificado debug): Android pedirá
  permitir orígenes desconocidos al instalar.
- En modo pinyin, cada hanzi confirmado entrena como un token; descartar una
  composición sin confirmar (cambiar de idioma o de página) no entrena nada.
- Las estadísticas v2.2 (horarios, puntuación, frases, teclas ahorradas)
  empiezan a contar cuando instalas esta versión; el modelo de palabras que ya
  habías entrenado se conserva intacto.
- La puntuación principal (`,`, `.`, espacio, enter) tiene tecla propia; el
  resto de símbolos vive en la página `?123`.
- El viejo `MainActivity.java` (versión WebView) quedó obsoleto: la v2 es
  `MainActivity.kt`. Si sigue en el árbol, puede borrarse sin problema.
