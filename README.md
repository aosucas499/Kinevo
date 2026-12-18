# Kinevo — Reproductor para Android TV

**Kinevo** es un reproductor de vídeo minimalista en negro OLED y acento ámbar pensado especialmente para **Android TV** y calibrado para el televisor **TCL C725**.

Su objetivo es sencillo: **abrir cualquier archivo, mostrar subtítulos avanzados sin perder formato y reproducir por red local (SMB o NFS) o USB sin cortes ni saturar la memoria del televisor.**

---

## Qué incluye este proyecto

1. **Experiencia web interactiva estilo Android TV** con reproductor real de archivos locales, carga de subtítulos **ASS/SSA, SRT y VTT**, vista previa de **PGS**, atajos de teclado/mando, selector de audio/eARC y sintonizador de caché **SMB / NFS / USB**.
2. **Estudio de exportación nativa (pestaña `APK TCL C725`)**, donde puedes descargar el proyecto Android TV completo en `.zip` (`Kotlin` + `Jetpack Compose for TV` + `libmpv` + `mpv.conf` calibrado), un **`README.md` listo para usuarios finales** y un flujo de **GitHub Actions** (`.github/workflows/build-apk.yml`) que compila y publica automáticamente la `.apk` en **GitHub Releases** junto con su suma `SHA256SUMS.txt`.

---

## Cómo instalar la APK en tu TCL C725

1. Descarga la última versión desde la pestaña **Releases** del repositorio Android TV (`Kinevo-*-android-tv-*.apk`).
2. En tu TV, ve a **Ajustes → Sistema → Acerca de**, pulsa 7 veces en **Compilación** y habilita **Fuentes desconocidas** para tu explorador de archivos.
3. Instala la APK mediante **USB**, **Send Files to TV** o por red con:
   ```bash
   adb connect <IP_DE_TU_TV>:5555
   adb install -r Kinevo-v1.0.0-android-tv-debug.apk
   ```

---

## Consejos clave para evitar cortes en TCL C725

- **Wi-Fi 5 GHz para remuxes 4K:** el puerto Ethernet integrado del C725 es de **100 Mbps** (~92 Mbps reales).
- **Prioriza NFSv3 frente a SMBv1:** menor uso de CPU en el chip Realtek RTD2851.
- **Límite de caché para 2 GB DDR3 RAM:** mantén `demuxer-max-bytes + demuxer-max-back-bytes` por debajo de **160 MiB**.
- **Aceleración por hardware:** usa `mediacodec-copy` como punto de partida para máxima estabilidad con subtítulos **ASS** y **4K 10-bit**.
