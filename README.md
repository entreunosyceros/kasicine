<div align="center">
  

<img width="1024" height="1024" alt="logo" src="https://github.com/user-attachments/assets/030e70c4-12ac-426d-8bf3-404d7f2f8a5d" />

# KasiCine

**Centro multimedia de código abierto para Android TV y Google TV.**

[Versión 0.1.9](https://github.com/entreunosyceros/kasicine/releases/tag/v0.1.9) · Android 5.0+ (API 21) · [GPL-3.0](LICENSE)


</div>

KasiCine es un centro multimedia de código abierto para organizar, descubrir y reproducir películas y series en Android TV, Google TV y Android Box. Está basado en [Bambi 1.0.12](https://github.com/grodri99/bambi/tree/v1.0.12), con identidad visual propia y mejoras de estabilidad, navegación, compatibilidad multimedia y configuración desde el teléfono o el ordenador.

La aplicación no incluye contenidos audiovisuales propios ni proporciona suscripciones, cuentas o credenciales de servicios externos. Los archivos multimedia de las pruebas son fixtures técnicos.

## Características

<div align="center">

<img width="1280" height="720" alt="kasicine-inicio" src="https://github.com/user-attachments/assets/c9d7408c-63a8-4bde-9361-271624603476" />

</div>

- Interfaz horizontal para televisión con navegación mediante mando D-pad, búsqueda y temas KasiCine, Butaca, OLED y Cristal. También dispone de un modo de interfaz ligera para dispositivos con recursos limitados.
- Catálogo y fichas con metadatos de TMDB, búsqueda de películas y series, temporadas, episodios y secciones «Ver todo» con cuadrículas paginadas.
- Descubrimiento de contenido con «¿Qué ver?», selección aleatoria de películas o series y recomendaciones mediante un cuestionario de preferencias.
- Perfiles locales adultos e infantiles, Mi lista, favoritos, historial, progreso de reproducción y continuación de contenidos pendientes.
- Seguimiento de series, próximos episodios, notificaciones opcionales de estrenos y resumen dinámico del año natural con visibilidad configurable.
- Vinculación opcional de Trakt por perfil para sincronizar listas, vistos y progreso.
- Selección automática y manual de fuentes con filtros de idioma y calidad, prioridad lingüística y recuperación ante fallos de resolución o reproducción, con límites configurables.
- Reproducción con AndroidX Media3, pistas de audio y subtítulos, subtítulos externos, saltos de introducción y créditos cuando hay datos disponibles y continuación de episodios.
- Configuración remota desde navegador en la red local, mando desde el móvil y transferencia de configuración entre dispositivos compatibles.
- Diagnóstico multimedia y de resolución exportable, y consulta manual de actualizaciones desde GitHub Releases.

## Novedades de KasiCine 0.1.9

La versión 0.1.9 es una actualización de mantenimiento compatible con la versión 0.1.8.

- Animación de inicio refinada con el logotipo oficial sin texto duplicado.
- Nueva presentación de «¿Qué ver?» mediante tarjetas adaptadas a la televisión y navegación con el mando. Incluye Sorpréndeme, película aleatoria, serie aleatoria e ideas según tus preferencias. Las opciones respetan las restricciones de los perfiles infantiles.
- Retirada del botón «Reproduce algo» para simplificar el descubrimiento de contenidos.
- Menos trabajo repetido al comprobar la disponibilidad de las secciones «Ver todo».
- Mejor recuperación frente a fuentes que fallan durante la resolución, incluidas las que no están disponibles inmediatamente en AllDebrid, cuando existen alternativas elegibles y la recuperación está activada.
- Diagnóstico ampliado con resultado, duración y motivo de los intentos de resolución.

Las novedades de las versiones anteriores se detallan en el [historial de cambios](CHANGELOG.md).

## Instalación

<div align="center">
<img width="1280" height="720" alt="kasicine-pantalla-peliculas" src="https://github.com/user-attachments/assets/ecedc022-3c70-4b03-bad4-0373af7011ab" />

</div>

KasiCine está desarrollado para Android TV, Google TV y Android Box compatibles. Requiere Android 5.0 o posterior. El paquete de distribución es `com.entreunosyceros.kasicine` y contiene las ABI `arm64-v8a`, `armeabi-v7a`, `x86` y `x86_64`.

1. Abre la [publicación de KasiCine 0.1.9](https://github.com/entreunosyceros/kasicine/releases/tag/v0.1.9) y descarga `KasiCine-0.1.9-debug.apk`.
2. Verifica su SHA-256 con el archivo `.sha256` adjunto a la publicación.
3. Abre la APK en tu dispositivo y confirma la instalación mediante Android. Si se solicita, concede autorización para instalar aplicaciones desde esa fuente.
4. Abre KasiCine y sigue el asistente de configuración. Si ya tienes instalada la versión 0.1.8 con la firma oficial, puedes actualizar directamente a 0.1.9 conservando los datos y ajustes existentes.

## Configuración inicial

El asistente organiza la configuración en catálogo, servicio debrid, subtítulos opcionales y preferencias de idioma, audio y subtítulos. También puedes configurar los servicios desde Ajustes o mediante la interfaz web temporal.

| Servicio | Uso | Configuración |
| --- | --- | --- |
| TMDB | Catálogo, imágenes y metadatos | [Solicitar clave API](https://www.themoviedb.org/settings/api) |
| Trakt | Sincronización de listas y vistos | [Crear aplicación personal](https://app.trakt.tv/settings/apps) |
| Real-Debrid, TorBox, AllDebrid | Servicios debrid con integración directa | Cuenta y credenciales propias del servicio |
| Premiumize, Debrid-Link, Offcloud | Servicios debrid a través de Torrentio | Configuración personal compatible |
| Addons de Stremio | Fuentes mediante manifiestos compatibles | URL del manifiesto del usuario |
| SubDL, OpenSubtitles.com | Subtítulos externos opcionales | [SubDL](https://subdl.com/panel/api), [OpenSubtitles](https://www.opensubtitles.com/consumers) |
| MDBList | Valoraciones opcionales | [Configuración](https://mdblist.com/preferences/) |

TMDB permite consultar el catálogo. Para reproducir contenido necesitas configurar al menos una fuente o proveedor compatible con los contenidos a los que tengas acceso. Trakt, los subtítulos externos y las valoraciones de MDBList son opcionales.

Los proveedores configurables incluyen Torrentio, Peerflix, Comet y addons compatibles, como AIOStreams. Utiliza únicamente servicios y contenidos a los que tengas derecho de acceso y respeta sus condiciones.

### Trakt y TMDB

<div align="center">

<img width="1280" height="720" alt="kasicine-pantalla-buscar" src="https://github.com/user-attachments/assets/30a76e4a-994f-411e-8c8e-f60264451512" />
</div>


TMDB requiere una clave API personal para consultar el catálogo. En Ajustes → Cuentas y claves puedes guardarla o modificarla.

Para Trakt, configura tu propio Client ID desde el [portal oficial](https://app.trakt.tv/settings/apps), en los ajustes de KasiCine o mediante la configuración remota. Autoriza después cada perfil con el código de dispositivo. El Client ID se guarda localmente y puede modificarse sin recompilar la aplicación. La integración utiliza el flujo de autorización de dispositivos y no requiere incorporar un Client Secret a la APK.

### Configuración desde el ordenador y el móvil

En Ajustes → Teléfono y otras TV, abre la configuración remota. Desde un equipo conectado a la misma red local, introduce en el navegador la dirección que aparece en el televisor y el PIN temporal. El QR permite abrirla desde el teléfono. Mantén abierta la pantalla del televisor mientras realizas los cambios y utiliza una red de confianza.

Desde las opciones de transferencia entre televisores también puedes trasladar la configuración a otra instalación compatible de KasiCine.

## Compatibilidad multimedia

<div align="center">

<img width="1280" height="720" alt="kasicine-pantalla-ficha-pelicula" src="https://github.com/user-attachments/assets/5be909e5-9754-4c62-a91b-1ac623951138" />

</div>


El motor de reproducción utiliza Media3 y las extensiones multimedia existentes de Bambi, con soporte de formatos H.264, HEVC, AV1, HDR10 y Dolby Vision según las capacidades del dispositivo y del archivo. La selección de audio, subtítulos y calidad respeta las preferencias del usuario.

En Ajustes → Reproducción se puede seleccionar el modo de compatibilidad de MediaCodec (Automático, Síncrono o Asíncrono cuando Android lo permite). Automático utiliza el comportamiento original del motor. El cambio se aplica a las reproducciones siguientes.

<div align="center">
<img width="1280" height="720" alt="kasicine-pantalla-ficha-pausa-serie" src="https://github.com/user-attachments/assets/34662225-b5b2-4e1a-bdb5-84018f354e9b" />

</div>

La recuperación automática está disponible en Ajustes → Fuentes, con un límite configurable de 1, 3, 5 o 10 intentos totales. Respeta las restricciones de calidad e idioma, el orden de las fuentes y las elecciones manuales. Si una fuente no puede resolverse o se produce un error de decodificación recuperable, KasiCine puede avanzar al siguiente candidato elegible hasta alcanzar el límite configurado.

La prioridad lingüística distingue las fuentes en castellano, español genérico, versión original subtitulada en español (VOSE) y español latino según las preferencias configuradas y la información disponible de cada fuente.

La compatibilidad UHD, HEVC Main10 y HDR depende del hardware; el modo síncrono es una opción de diagnóstico y compatibilidad cuya eficacia debe verificarse en cada dispositivo.

## Diagnósticos

<div align="center">

<img width="1280" height="720" alt="kasicine-pantalla-ajustes" src="https://github.com/user-attachments/assets/4bd1f9bb-f180-4c3c-b4b4-c141889e6185" />
</div>


En Ajustes → Diagnóstico de reproducción puedes activar el registro detallado, consultar su estado y exportar el informe TXT. Cuando el televisor no dispone de un selector de documentos adecuado, la configuración remota permite descargar el informe autenticado desde un ordenador. El diagnóstico se mantiene local y acotado, con datos de formatos, decodificadores, errores y recuperación. Desde 0.1.9 también incluye el resultado, duración y categoría técnica de los intentos de resolución de fuentes, con datos saneados para evitar exponer credenciales o enlaces privados.

## Actualizaciones desde GitHub Releases

En Ajustes → Sistema → Buscar actualizaciones puedes consultar manualmente el repositorio oficial. Si hay una publicación estable más reciente, muestra su versión, tamaño y novedades. Las notas de la versión se pueden recorrer con el mando y el usuario decide si descargar e instalar. Antes de solicitar la instalación de Android, KasiCine comprueba la integridad SHA-256, la identidad de paquete y versión, la compatibilidad y el certificado de firma.

Consulta [la guía de publicación y firma](docs/github-releases.md) para preparar los archivos de una Release compatible.

## Compilación y pruebas

Necesitas JDK 17 y Android SDK con las plataformas y herramientas correspondientes a los módulos (API 35 y 37, Gradle 9 y AGP 9). Configura `ANDROID_HOME` con la ruta del SDK. Si se utiliza `local.properties`, debe mantenerse privado y limitarse a la configuración local necesaria. Puedes configurar las credenciales de servicios durante el primer uso; no son necesarias para compilar.

```bash
bash ./gradlew :app:assembleDebug testDebugUnitTest :core:model:test :core:domain:test lintDebug
```

La APK debug se genera en `app/build/outputs/apk/debug/app-debug.apk`. Para probar los fixtures multimedia, conecta un emulador o dispositivo Android autorizado y ejecuta:

```bash
bash ./gradlew :feature:player:connectedDebugAndroidTest
```

El proyecto incluye el Gradle Wrapper, las dependencias nativas originales y los fixtures sintéticos de prueba. `tools/thumbs/build.sh` permite reconstruir la biblioteca nativa de miniaturas a partir de sus fuentes y dependencias externas. Conserva la clave de firma que corresponda a tu distribución fuera del historial público.

## Estructura

| Ruta | Contenido |
| --- | --- |
| `app/` | Aplicación Android, navegación e integración |
| `core/` | Modelos, dominio, red, datos, multimedia, interfaz compartida y cadenas localizadas |
| `feature/` | Inicio, fichas, reproductor y ajustes |
| `gradle/` | Catálogo de dependencias y Gradle Wrapper |
| `branding/` | Logotipo y banner oficial |
| `docs/`, `scripts/`, `tools/` | Documentación de publicación y herramientas reutilizables |

Consulta el [historial de cambios](CHANGELOG.md) para conocer las versiones.

## Créditos

<div align="center">
<img width="1280" height="720" alt="kasicine-pantalla-about" src="https://github.com/user-attachments/assets/928d942e-358c-437f-8cea-b934fef8302b" />

</div>

- Proyecto original: **[Bambi](https://github.com/grodri99/bambi)** de grodri99 y sus colaboradores.
- Identidad y modificaciones de KasiCine: **entreunosyceros**.

- Catálogo e imágenes: **[TMDB](https://www.themoviedb.org)**. *This product uses the TMDB API but is not
  endorsed or certified by TMDB.*
- Sincronización: **[Trakt](https://trakt.tv)**.
- Fuentes: **Torrentio**, **Peerflix**, **Comet**, **AIOStreams** y los buscadores públicos citados.
- Saltar intro y créditos: **[IntroDB](https://introdb.app)** (base de datos colaborativa).
- Ideas y lógica de varias funciones (saltar intro, siguiente episodio…) inspiradas en
  **[NuvioTV](https://github.com/NuvioMedia/NuvioTV)** (GPL-3.0).
- Subtítulos: **OpenSubtitles** y **SubDL**. Notas: **MDBList**.
- Muchas funciones de la 1.0.7 vienen de **[Franklix](https://github.com/javiermolinar/franklix)** (GPL-3.0),
  el fork de Bambi de Javier Molina.
- Colaboradores: **[raulfdeztdo](https://github.com/raulfdeztdo)** (versión de escritorio para macOS, en la rama
  `macos`, y mejoras en los próximos estrenos), **[jchicano](https://github.com/jchicano)** (búsqueda por voz y tráiler de portada) y
  **[uxio90](https://github.com/uxio90)** (arreglo de AllDebrid). ¡Gracias!
- Reproducción: **[AndroidX Media3](https://github.com/androidx/media)** y **[dav1d](https://code.videolan.org/videolan/dav1d)**.
  Las miniaturas al buscar se decodifican con **[FFmpeg](https://ffmpeg.org)** (LGPL 2.1 o posterior).
  El lector de MKV tolerante es una copia modificada de `MatroskaExtractor` de Media3 (Apache 2.0).

---

## Licencia

KasiCine y Bambi son **software libre**: puedes usarlo, estudiarlo, modificarlo y compartirlo bajo los términos de la
**GNU General Public License v3.0** ([LICENSE](LICENSE)). Si distribuyes una versión modificada, tiene que seguir
siendo GPL-3.0 y con su código disponible. Las partes de terceros conservan su licencia (el lector de MKV basado en
Media3 es Apache 2.0, compatible con la GPL-3.0).

---

## Aviso legal

KasiCine **no aloja, no sube y no distribuye contenido**. Es un cliente que consulta servicios de terceros que
configura cada usuario con sus propias cuentas y claves. Eres responsable de cumplir las leyes de tu país y las
condiciones de los servicios que uses. KasiCine no tiene relación con TMDB, Trakt, Real-Debrid, TorBox ni ninguno de los
servicios mencionados, y el nombre "Bambi" no tiene relación con ninguna marca registrada.
