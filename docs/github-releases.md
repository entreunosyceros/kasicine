# Actualizaciones manuales de KasiCine

En Android TV, abre **Ajustes → Sistema → Buscar actualizaciones**. Si existe una publicación estable más reciente, aparecerán la versión instalada, la disponible, el tamaño y las novedades. Selecciona **Descargar e instalar**. En Android 8 o posterior, permite a KasiCine instalar aplicaciones desde orígenes desconocidos si el sistema lo solicita, y vuelve con Atrás. Android ofrece su propia confirmación. Puedes cancelar la consulta o descarga. Durante la instalación, utiliza la confirmación y cancelación del instalador de Android.

La aplicación consulta exclusivamente `https://api.github.com/repos/entreunosyceros/kasicine/releases/latest`, sin credenciales ni consultas periódicas. Solo acepta assets de esa publicación estable y redirecciones HTTPS a `release-assets.githubusercontent.com` y `objects.githubusercontent.com`, utilizados por GitHub para los archivos de Releases. Los límites son 1 MiB para la respuesta de publicación, 16 KiB para el manifiesto y 512 MiB para la APK. Se exige el tamaño y SHA-256 del manifiesto, el paquete, la versión, la compatibilidad Android/ABI y el mismo firmante de la aplicación instalada. Android vuelve a comprobar la firma al instalar.

## Preparar una publicación

1. Incrementa `versionName` y `versionCode` en `app/build.gradle.kts`.
2. Genera `:app:assembleDebug` con la clave existente y copia la APK universal definitiva a `dist/KasiCine-<version>-debug.apk`.
3. Verifica el certificado contra la APK distribuida anterior y genera el manifiesto y la suma SHA-256 con el script local.

```bash
python3 scripts/generate-update-metadata.py dist/KasiCine-0.1.5-debug.apk \
  --build-tools "$ANDROID_HOME/build-tools/37.0.0" \
  --reference-apk dist/KasiCine-0.1.4-debug.apk
```

4. Crea la etiqueta Git `v<version>` para el commit correspondiente y una publicación estable en [GitHub Releases](https://github.com/entreunosyceros/kasicine/releases). Incluye el nombre `KasiCine <version>` y las notas de versión.
5. Adjunta los tres archivos generados, exactamente con estos nombres para 0.1.5:
   - `KasiCine-0.1.5-debug.apk`
   - `KasiCine-0.1.5-debug.apk.sha256`
   - `kasicine-update.json`
6. Comprueba los assets antes de publicar. No adjuntes claves privadas ni credenciales. Las APK y los metadatos de distribución se mantienen fuera del historial de Git.

El manifiesto JSON usa `schemaVersion: 1`, `applicationId`, `versionName`, `versionCode`, `apkFileName`, `sizeBytes` y `sha256` (64 caracteres hexadecimales). El nombre de APK y la versión deben coincidir con la etiqueta Git y todos los valores se generan a partir de la APK definitiva. Para otra versión, vuelve a generar los archivos, sin reutilizar un manifiesto anterior.

## Firma

Las instalaciones personales actuales usan el certificado debug original. Antes de distribuir públicamente, establece una estrategia de firma segura y custodia la clave privada fuera de Git. Un cambio de certificado puede impedir actualizar directamente las instalaciones existentes, porque Android exige una identidad de firma compatible. Mantén una copia segura de la clave y define cualquier transición de firma antes de publicar. El SHA-256 del archivo protege frente a descargas incompletas o alteradas; la identidad de firma se valida adicionalmente mediante Android.

Referencias oficiales: [publicaciones de GitHub](https://docs.github.com/en/rest/releases/releases), [assets](https://docs.github.com/en/rest/releases/assets) e [instalación mediante PackageInstaller](https://developer.android.com/reference/android/content/pm/PackageInstaller).
