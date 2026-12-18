# Kinevo — Reproductor para Android TV

**Kinevo** es un reproductor de vídeo minimalista en negro OLED y acento ámbar pensado especialmente para **Android TV** y calibrado para el televisor **TCL C725**.

Su objetivo es sencillo: **explorar y reproducir directamente tus discos USB y servidores de red (Samba SMBv2/v3 y NFSv3) sin salir de la app, sin copiar archivos y con subtítulos avanzados (ASS, SSA, PGS, SRT).**

---

## Qué incluye esta versión (v1.1.0)

- **Explorador interno USB y red (blindado en CI):** no depende del selector de archivos externo ni copia vídeos a la memoria interna de la TV. El flujo de GitHub Actions aborta la compilación si detecta cualquier selector externo.
- **Versión visible en pantalla:** en la esquina superior izquierda verás **`v1.1.0 · Explorador interno`** para confirmar al instante que tienes instalada la compilación correcta.
- **Lectura USB directa (`/storage/*`):** detecta tus pendrives y discos externos conectados al TCL C725.
- **Streaming real sin copia (`127.0.0.1` HTTP Range):** proxy local de bajo consumo que entrega únicamente el tramo de 512 KB que necesita `libmpv` para reproducir y rebobinar al instante.
- **SMBv2/SMBv3 y NFSv3 nativos:** con escáner automático de equipos en la red local (puertos `445` y `2049`) y guardado de servidores favoritos en el propio televisor.
- **Subtítulos automáticos:** detecta archivos `.ass`, `.ssa`, `.srt` y `.vtt` con el mismo nombre dentro de la misma carpeta USB, SMB o NFS y los añade al reproductor automáticamente.
- **Memoria de navegación:** recuerda la última carpeta abierta y el minuto exacto donde dejaste cada vídeo para reanudarlo con un clic.
- **Reproductor universal (`libmpv 0.4.1`):** aceleración `mediacodec-copy`, cambio de pista de audio, subtítulos y ajuste de retardo desde el mando a distancia.

---

## Descargar la APK lista para instalar

1. Entra en la pestaña **Releases** de este repositorio en GitHub.
2. Descarga el archivo `Kinevo-v1.1.0-android-tv-*.apk` más reciente.
3. Si deseas comprobar su integridad, verifica su firma con `SHA256SUMS.txt`.

> Si al pulsar en tu TV todavía aparece un selector de exploradores externos, estás ejecutando la versión antigua (`1.0.0`). Desinstálala e instala la nueva **v1.1.0** desde **Releases**.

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
| **Aceleración por hardware** | `mediacodec-copy` (predeterminado) para máxima estabilidad con ASS y 4K 10-bit. |

---

## Controles del mando durante la reproducción

| Botón | Acción |
| :--- | :--- |
| **Flechas Izquierda / Derecha** | Retroceder / avanzar 10 s (con OSD oculto) o mover foco entre botones (con OSD visible) |
| **Rebobinar / Avance rápido** | Retroceder / avanzar 10 s al instante |
| **OK / Play-Pausa** | Mostrar controles o pausar/reanudar |
| **Atrás** | Cerrar panel, salir del vídeo (guardando el minuto) o subir de carpeta |

---

## Generación automática en Releases

`.github/workflows/build-apk.yml` se ejecuta automáticamente en cada:
- **Push a `main`** → actualiza el Release **`v1.1.0`** con el número de versión leído de `android-tv/app/build.gradle.kts`.
- **Etiqueta de versión** (`git tag v1.1.0 && git push origin v1.1.0`) → publica un Release oficial con esa etiqueta.
- **Ejecución manual** desde **Actions → Generar APK Android TV y publicar Release**.
