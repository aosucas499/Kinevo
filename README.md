# Kinevo — Reproductor para Android TV

**Kinevo** es un reproductor de vídeo minimalista en negro OLED y acento ámbar pensado especialmente para **Android TV** y calibrado para el televisor **TCL C725**.

Su objetivo es sencillo: **abrir cualquier archivo, mostrar subtítulos avanzados (ASS, SSA, PGS, SRT) sin perder formato y reproducir por red local (SMB o NFS) o USB sin cortes ni saturar la memoria del televisor.**

---

## Descargar la APK lista para instalar

1. Entra en la pestaña **Releases** de este repositorio en GitHub.
2. Descarga el archivo `Kinevo-*-android-tv-*.apk` más reciente.
3. Si deseas comprobar su integridad, verifica su firma con `SHA256SUMS.txt`.

> La APK se compila **automáticamente** en GitHub Actions (`.github/workflows/build-apk.yml`) a partir de la carpeta `android-tv/`, descargando `dev.jdtech.mpv:libmpv:1.1.0` directamente desde **Maven Central** sin ningún paso manual.

---

## Cómo instalar Kinevo en tu TCL C725 (o cualquier Android TV)

### Paso 1. Permitir instalación de apps externas
1. Abre **Ajustes → Sistema → Acerca de** en tu televisor.
2. Pulsa **OK 7 veces** sobre **Compilación de SO de Android TV** para activar Opciones de desarrollador.
3. Entra en **Ajustes → Aplicaciones → Seguridad y restricciones → Fuentes desconocidas** y autoriza tu explorador de archivos (*Solid Explorer*, *FX* o *Send Files to TV*).

### Paso 2. Instalar la APK
- **Por USB:** copia el `.apk` a un pendrive, conéctalo al TCL C725, ábrelo con tu explorador y pulsa **Instalar**.
- **Sin cables:** envía la APK desde el móvil o PC con *Send Files to TV*.
- **Por ADB:**
  ```bash
  adb connect <IP_DE_TU_TV>:5555
  adb install -r Kinevo-latest-android-tv-debug.apk
  ```

---

## Configuración recomendada para TCL C725

| Situación | Recomendación |
| :--- | :--- |
| **Películas 4K Remux (alto bitrate)** | Usa **Wi-Fi 5 GHz (802.11ac)**. El puerto Ethernet del C725 está limitado a 100 Mbps (~92 Mbps reales). |
| **Conexión a NAS o PC** | Prioriza **NFSv3** (menor consumo de CPU). Si usas Samba, activa **SMBv3**. |
| **Caché de memoria (2 GB DDR3)** | Mantén la suma por debajo de **160 MiB** (perfil incluido: **108 MiB** adelante / **44 MiB** atrás). |
| **Aceleración por hardware** | Usa `mediacodec-copy` (predeterminado) para máxima estabilidad con ASS y 4K 10-bit. |

---

## Generación automática en Releases

El flujo `.github/workflows/build-apk.yml` se ejecuta automáticamente en cada:
- **Push a `main`** → actualiza el release continuo `latest`.
- **Etiqueta de versión** (`git tag v1.0.0 && git push origin v1.0.0`) → publica un Release oficial.
- **Ejecución manual** desde **Actions → Generar APK Android TV y publicar Release**.

*(Opcional) Para firmar una APK Release*, añade los secretos `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` y `KEY_PASSWORD` en **Settings → Secrets and variables → Actions**. Si no existen, publica automáticamente una APK debug instalable.
