# Kinevo — Reproductor para Android TV

**Kinevo** es un reproductor de vídeo minimalista en negro OLED y acento ámbar pensado especialmente para **Android TV** y calibrado para el televisor **TCL C725**.

Su objetivo es sencillo: **explorar y reproducir directamente tus discos USB y servidores de red (Samba SMBv2/v3 y NFSv3) sin salir de la app, sin copiar archivos y con subtítulos avanzados (ASS, SSA, PGS, SRT).**

---

## Qué incluye esta versión (v1.6.2)

- **Aleatorio continuo y recursivo:** funciona aunque la carpeta solo tenga subcarpetas (ej. temporadas de una serie), detecta el final de cada vídeo (`eof-reached` / `idle-active`), carga subtítulos de la carpeta de cada episodio y vuelve a mezclar continuamente al terminar la cola sin repetir el vídeo recién reproducido.

- **Teclado y mando corregidos en «Corregir»:** al pulsar **Buscar** (o flecha **Abajo** en el campo de título), el teclado de Android TV se oculta automáticamente y el foco salta al primer resultado para elegirlo con **OK**.

- **Portadas e info 100 % gratuitas sin clave API:** no necesitas registrarte en ningún servicio ni pegar claves; Kinevo prioriza tus archivos locales `.nfo` y pósters (**Jellyfin / Kodi / TinyMediaManager**) en USB, SMB y NFS.
- **Búsqueda gratuita con prioridad en español:** si falta el `.nfo` o el póster local, busca automáticamente en **Cinemeta**, **IMDb Suggestion** y **Wikipedia ES** (sinopsis en español con respaldo en inglés si no existe artículo en español), con **TVmaze** como respaldo para series.
- **Actualización segura de fichas:** sustituye solo las fichas automáticas antiguas y respeta intactas las portadas que hayas fijado manualmente.
- **Corrección manual de portada y nombre:** botón **Corregir** en la barra superior o **mantener pulsado OK** sobre cualquier vídeo para buscar manualmente sin clave y fijar la carátula correcta.
- **Vista Portadas / Lista:** alterna entre cuadrícula grande de 4 columnas y lista compacta con portada pequeña (`2:3`), info y sinopsis.
- **Portadas permanentes:** almacena portadas y fichas en la memoria interna permanente (`filesDir`) con migración automática desde la caché anterior.
- **Mosaico de carpeta:** muestra en cada carpeta hasta **4 portadas guardadas** de su interior en mosaico `2×2` (o 1 si solo hay una).
- **Reproducción aleatoria en carpeta:** botón **Aleatorio** para crear una cola mezclada de la carpeta actual con avance automático y botón **Siguiente** en el reproductor.
- **Filtro «Solo vídeos»:** botón en el explorador para ocultar carpetas y archivos que no sean vídeo dentro de la carpeta actual.
- **Subtítulos visibles en HW Embed (`mediacodec_embed`):** renderiza en pantalla subtítulos integrados y externos (`.srt`, `.ass`, `.ssa`, `.vtt`) sobre el vídeo acelerado por hardware, respetando pista activa y retardo `±100 ms`.
- **Selector de subtítulos de carpeta:** desde el botón **Subtítulos** puedes elegir manualmente cualquier subtítulo de la misma carpeta aunque no coincida exactamente con el nombre del vídeo.
- **Corrección de bloqueo SMB al saltar en NAS (`0xc0000054`):** reutiliza un único manejador de solo lectura por vídeo con lecturas serializadas de 128 KB, reintentos con reconexión automática, respuesta HTTP `503` segura si el bloqueo persiste y limpieza automática del aviso al recuperarse.
- **HW Embed (`mediacodec_embed`) predeterminado:** calibrado para reproducción directa en TCL C725, manteniendo **HW Copy** y **Software (CPU)** disponibles desde el botón **Vídeo**.
- **Diálogo Reanudar con foco aislado:** al elegir un vídeo empezado, el mando selecciona directamente **Reanudar**, **Empezar de cero** o **Cancelar** sin mover la lista de atrás.
- **Versión visible en pantalla:** en la esquina superior izquierda verás **`v1.6.2 · Explorador interno`** para confirmar al instante que tienes instalada la compilación correcta.
- **Streaming real sin copia (`127.0.0.1` HTTP Range):** proxy local de 128 KB con acceso aleatorio real por *offset* en **NFSv3**, manejador compartido en **SMBv2/v3** y soporte de tamaño desconocido.
- **Audio PCM universal + toggle eARC:** suena en cualquier TV/barra por defecto y permite activar *passthrough* **HDMI eARC** desde el panel **Audio**.

---

## Descargar la APK lista para instalar

1. Entra en la pestaña **Releases** de este repositorio en GitHub.
2. Descarga el archivo `Kinevo-v1.6.2-android-tv-*.apk` más reciente.
3. Si deseas comprobar su integridad, verifica su firma con `SHA256SUMS.txt`.

> Si al pulsar en tu TV todavía aparece un selector de exploradores externos, estás ejecutando una versión antigua. Desinstálala e instala la nueva **v1.6.2** desde **Releases**.

> La APK se compila **automáticamente** en GitHub Actions (`.github/workflows/build-apk.yml`) a partir de `android-tv/`, descargando `libmpv 0.4.1`, `smbj` y `nfs-client` desde **Maven Central** sin pasos manuales.

---

## Cómo instalar Kinevo en tu TCL C725 (o cualquier Android TV)

### Paso 1. Permitir instalación de apps externas
1. Abre **Ajustes → Sistema → Acerca de** en tu televisor.
2. Pulsa **OK 7 veces** sobre **Compilación de SO de Android TV** para activar Opciones de desarrollador.
3. Entra en **Ajustes → Aplicaciones → Seguridad y restricciones → Fuentes desconocidas** y autoriza tu explorador de archivos (*Solid Explorer*, *FX* o *Send Files to TV*).

### Paso 2. Instalar la APK
- **Por USB:** copia el `.apk` a un pendrive, conéctalo al TCL C725, ábrelo y pulsa **Instalar**.
- **Sin cables:** envía la APK desde el móvil o PC con *Send Files to TV*.
- **Por ADB:**
  ```bash
  adb connect <IP_DE_TU_TV>:5555
  adb install -r Kinevo-latest-android-tv-debug.apk
  ```

### Paso 3. Activar lectura directa de USB (una sola vez)
Al abrir Kinevo en Android TV 11 verás el botón **Conceder permiso** si aún no has autorizado acceso a todos los archivos. Actívalo una vez y podrás navegar directamente por `/storage/*` sin que el sistema copie el vídeo.

---

## Configuración recomendada para TCL C725

| Situación | Recomendación |
| :--- | :--- |
| **Películas 4K Remux (alto bitrate)** | Usa **Wi-Fi 5 GHz (802.11ac)**. El puerto Ethernet del C725 está limitado a 100 Mbps (~92 Mbps reales). |
| **Conexión a NAS o PC** | Prioriza **NFSv3** (menor consumo de CPU). Si usas Samba, activa **SMBv3**. |
| **Caché de memoria (2 GB DDR3)** | Perfil incluido: **108 MiB** adelante / **44 MiB** atrás (sin superar 160 MiB). |
| **Aceleración por hardware** | **`HW Embed (mediacodec_embed)`** predeterminado para TCL C725 (**HW Copy** y **Software** en el botón **Vídeo**). |

---

## Controles del mando durante la reproducción

| Botón | Acción |
| :--- | :--- |
| **Flechas Izquierda / Derecha (menú oculto)** | Retroceder / avanzar **10 s** mostrando una mini barra temporal |
| **Flechas Arriba / Abajo / OK (menú oculto)** | Abrir el menú de reproducción enfocado en la **barra de tiempo** |
| **Izquierda / Derecha (en la barra de tiempo)** | Saltar **±5 min** y acelerar (**5 → 10 → 15 → 20 min**) al mantener pulsado; se aplica al soltar |
| **Abajo (en la barra de tiempo)** | Desplazarse a los botones de pausa, vídeo, audio y subtítulos |
| **Rebobinar / Avance rápido** | Retroceder / avanzar **10 s** al instante |
| **Atrás** | Cerrar panel, salir del vídeo (guardando el minuto) o subir de carpeta |

---

## Generación automática en Releases

`.github/workflows/build-apk.yml` se ejecuta automáticamente en cada:
- **Push a `main`** → actualiza el Release **`v1.6.2`** con el número de versión leído de `android-tv/app/build.gradle.kts`.
- **Etiqueta de versión** (`git tag v1.6.2 && git push origin v1.6.2`) → publica un Release oficial con esa etiqueta.
- **Ejecución manual** desde **Actions → Generar APK Android TV y publicar Release**.
