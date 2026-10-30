# predice_ — Asistente personal de predicción de texto (Android)

App Android que aprende **tu** forma de escribir y predice tu siguiente palabra,
con entrenamiento 100% local en el dispositivo. Nada se envía a ningún servidor.

## Qué hace

- **Modelo de n-gramas personal** (unigramas + bigramas + trigramas con backoff)
  que se entrena incrementalmente mientras escribes en el editor de la app.
- **Multilingüe de verdad**: aprende lo que escribes tal cual — spanglish,
  anglicismos, portugués, mezclas de idiomas — sin corregirte jamás.
- **Barra de predicciones** estilo teclado: sugiere la siguiente palabra según
  el contexto y completa la palabra que estás tecleando.
- **Aviso de modelo listo**: la app entrena en silencio y te avisa cuando ya
  tiene suficiente material (250 palabras y 40 distintas) para empezar a predecir.
- **Estadísticas de tu forma de escribir**: vocabulario, longitud media de
  palabra, racha de días, actividad semanal, palabras más usadas, giros
  favoritos y porcentaje de predicciones aceptadas.
- **Tus datos son tuyos**: exportar / importar el modelo en JSON, o borrarlo todo.

## Arquitectura

```
web/                     → código fuente de la web app (React + TS + Vite);
                           ahí vive el motor de n-gramas (web/src/lib/model.ts)
app/src/main/java/...    → MainActivity: WebView a pantalla completa que carga
                           la web app compilada y persiste el modelo en su
                           almacenamiento local (localStorage del WebView)
app/src/main/assets/     → se genera en CI a partir de web/ (no se versiona)
ci/build-apk.yml         → workflow de compilación (ver "Compilar la APK")
```

## Compilar la APK

### Opción A — GitHub Actions (recomendada)

Hay un paso manual previo de un minuto: el workflow está en `ci/build-apk.yml`
porque el token con que se creó el repo no tenía permiso para escribir en
`.github/workflows/`. Para activarlo:

1. Abre `ci/build-apk.yml` en GitHub y pulsa el lápiz (Edit).
2. En el nombre del archivo, escribe `.github/workflows/build-apk.yml`
   (GitHub mueve el archivo al cambiar la ruta).
3. Commit.

A partir de ahí, cada push a `main` compila la APK automáticamente:

1. Ve a la pestaña **Actions** del repositorio.
2. Abre la ejecución más reciente de *Build APK*.
3. Descarga el artifact **predice-debug-apk**.

También puedes lanzarlo manualmente con *Run workflow*. El workflow compila
primero la web app (`web/ → app/src/main/assets/`) y después la APK.

### Opción B — Local

Requiere JDK 17, Node 20 y Android SDK (platform 34):

```bash
cd web && npm install && npm run build && cd ..
mkdir -p app/src/main/assets && cp -r web/dist/* app/src/main/assets/
gradle assembleDebug
# APK en app/build/outputs/apk/debug/app-debug.apk
```

## Instalar en tu teléfono

Transfiere la APK al móvil y ábrela. Android pedirá permitir instalar apps de
orígenes desconocidos (es una APK de depuración firmada con el certificado de
debug, normal para desarrollo).

## Nota sobre notificaciones

El aviso de "modelo listo" aparece siempre dentro de la app (banner). Las
notificaciones del sistema no están disponibles en el WebView; es la única
función de la versión web que no se traslada a la APK.
