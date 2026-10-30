# predice_ — Teclado Android que aprende tu forma de escribir

Teclado (IME) para Android que se entrena **mientras escribes en WhatsApp,
Telegram, notas o cualquier app**. Predice tu siguiente palabra en la barra de
candidatos, y la app es solo el panel donde miras tus métricas.

**100% local por diseño: la app ni siquiera declara el permiso de internet.**
Nada de lo que escribes sale del teléfono. Los campos de contraseña nunca se
registran.

## Cómo funciona

- **Teclado (`PrediceIME`)**: QWERTY español con ñ. Cada palabra que completas
  (al pulsar espacio, punto, enter…) entrena un modelo de n-gramas
  (unigramas + bigramas + trigramas con backoff).
- **Multilingüe real**: aprende lo que escribes tal cual — spanglish,
  anglicismos, mezclas de idiomas — y **nunca te corrige**. Si escribes
  "voy al gym después del meeting", aprenderá a predecir `gym` tras "voy al".
- **Modelo listo**: hasta reunir 250 palabras y 40 distintas, el teclado muestra
  una barra de progreso de entrenamiento. Al llegar, te avisa en el momento y
  aparecen las predicciones (siguiente palabra según contexto + autocompletado
  de la palabra que estás tecleando). Tocar una sugerencia la inserta y
  **refuerza** el modelo.
- **Panel (`MainActivity`)**: estado del modelo, palabras entrenadas,
  vocabulario, longitud media, racha de días, predicciones aceptadas y tasa de
  acierto, tus palabras más usadas y tus giros favoritos. Exportar / importar
  el modelo en JSON y borrado completo.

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
    PrediceIME.kt          → servicio de teclado: UI, entrenamiento en vivo,
                             barra de candidatos, detección de campos de
                             contraseña, aviso de "modelo listo"
    PredictorEngine.kt     → motor de n-gramas + persistencia
                             (SharedPreferences, formato JSON exportable)
app/src/main/java/com/predice/app/
    MainActivity.kt        → panel de métricas + gestión del modelo
app/src/main/res/
    layout/keyboard_view.xml → teclado QWERTY + barra de candidatos/entrenamiento
    xml/method.xml           → declaración del IME
web/                       → prototipo web original (archivo histórico; la v2
                             es nativa y no depende de él)
```

## Notas y límites honestos

- El modelo no "des-aprende": borrar texto no resta entrenamiento (es
  incremental por diseño). Si quieres reiniciar, usa «Borrar todo».
- Es una APK de depuración (firmada con certificado debug): Android pedirá
  permitir orígenes desconocidos al instalar.
- La tecla `?!` inserta `?` directamente; la puntuación principal (`,`, `.`,
  espacio, enter) tiene tecla propia.
- El viejo `MainActivity.java` (versión WebView) quedó obsoleto: la v2 es
  `MainActivity.kt`. Si sigue en el árbol, puede borrarse sin problema.
