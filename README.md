# URBAN3D Scan V0.1
Prototipo Android nativo de adquisición fotográfica arquitectónica. Cámara del sistema, proyectos locales, captura secuencial guiada (confirmación manual), escala y referencia física registradas, exportación ZIP con fotos y JSON. No calcula dimensiones ni reconstruye modelos todavía.

## Compilación
JDK 17, Gradle 8.9, Android SDK 35. Ejecutar gradle :app:assembleDebug. En GitHub Actions, abrir Android APK y descargar el artefacto de una ejecución exitosa. Extraer el APK de depuración del ZIP antes de instalar.

## Prueba inicial
Crear proyecto Maqueta 1:100, referencia 100 mm; capturar 5 fotos con solape; cerrar y reabrir; verificar contador y exportar ZIP; comprobar project.json y fotos. Probar cancelar captura. Repetir con Interior. La referencia solo se registra.

## Privacidad
No subir fotografías, datos de clientes ni credenciales al repositorio público. Los datos permanecen en el almacenamiento privado de la app hasta compartirlos.

## V0.2 experimental
ARCore camera CPU images, pose quaternion XYZ in session-local meters, camera intrinsics, optional depth uint16 millimeters little endian, manual or movement-triggered capture, gallery. Separate AR session IDs; no cross-session alignment, no metric accuracy guarantee, no 3D reconstruction. Export projects before upgrading: CI debug signing keys can differ between builds. If Android rejects update, uninstall only after exporting; restoration is not yet implemented.

## V0.2.1 UX/UI
Dark graphite and mint native UI, project thumbnails, guided creation, AR-only acquisition (manual shutter and automatic movement mode within same AR session), gallery and ZIP export. Existing JPEG projects remain readable. No simulated coverage, no reconstruction or metric measurements. Debug signing and ZIP restoration are not yet resolved; back up before installing.

## V0.3 Live Digitization Preview (experimental)
Continuous ARCore depth unprojection using texture-to-image coordinate mapping, camera intrinsics and pose. Session-local voxel map (15 mm objects / 50 mm spaces, max 60000 points). Camera, mixed overlay and orbitable point-only modes. Green is display color, not validated confidence or coverage. Background points may be included. No percentage of coverage, mesh, RGB colors, measurements or alignment of separate sessions yet. Finalizing saves an ASCII PLY per session in project ZIP; XYZ in meters. Depth mapping and accuracy require physical validation. Back up all ZIPs before changing APK; persistent signing and import remain pending.

## V0.3.1
User-confirmed horizontal ARCore anchor; anchor-local XYZ and Y=0 grid; fixed rectangular ROI and below-base filter; bounded single-worker depth integration, immutable render snapshots, three sampling profiles. Session PLY and base JSON exported locally. Not a mesh, no validated accuracy, no cross-session alignment. Signing and import remain pending.

## V0.3.2 diagnostic hotfix
Normalized image coordinate conversion, depth/ROI counters, visible acquisition errors, separate grid shader branch, warning on empty geometry. No mesh yet. Runtime cause of reported empty cloud not confirmed without exported scan.

## V0.3.3 Local surface prototype
Reject repeated and timestamp-mismatched depth (experimental 500 ms threshold; warning after 2 s without fresh depth). Incremental per-frame neighboring depth-grid triangulation in anchor coordinates on existing geometry worker, voxel-key face deduplication, discontinuity and area filters, max 40000 faces. Toggle surface/points in live preview and export open OBJ alongside PLY. Not TSDF, no watertight mesh, no RGB textures, confidence filtering or accuracy validation yet. Signing/import pending. Test with fresh capture and export; old repeated maps cannot be reliably meshed.

## V0.4.0 Studio
Offline persistent viewer for app-generated ASCII PLY and triangular OBJ, touch orbit, pinch zoom, orthographic front/side/top/3D views, grid toggle and fit. Original geometry unchanged. ZIP restoration creates a fresh project ID and validates flat filenames, allowed extensions, size and duplicates. Supports app export format only. Mesh edits, RGB materials, metric calibration and permanent signing remain pending. Back up before installing.

## V0.4.1 Studio editing
Numeric XYZ crop (whole triangles only); local spatial welding (default 5 mm); duplicate and degenerate face rejection; connected components threshold relative to largest (default 50% intensity means 5% of largest face count); boundary-preserving two-pass Laplacian smoothing; radius-neighbor filter for PLY (no smoothing). One-step undo, original comparison, unique edited OBJ/PLY copies in project ZIP. CPU worker, original never overwritten. No hole closure, calibration or RGB preservation for edited copies. Runtime validation pending.

## V0.4.2 RGB reconstruction
Raw depth + matching confidence >=153, new frame timestamps, synchronized CPU YUV image samples converted to RGB. Weighted position and color fusion per voxel (5 mm Maqueta / 25 mm building), shared face voxel references, experimental depth grid triangulation. Detail profile default. RGB PLY and extended vertex-color OBJ; Studio RGB mode. Original files immutable; legacy crop/clean copies currently discard colors with explicit warning. Not TSDF or texture atlas; sparse raw depth may reduce faces. Runtime validation required.

## V0.4.3 AI Object Selection
MediaPipe Tasks Vision 0.10.14 and legacy MagicTouch TFLite bundled at CI build, offline CPU inference. Tap in camera view maps to CPU image normalized coordinates; same-frame downsampled RGB segmentation at 0.75 threshold gates raw depth before voxel integration. Target interval 500ms. Experimental foreground centroid tracking with area/seed checks, not robust object identity tracking; reselect on loss. AI enabled by default, non-AI mode available before accumulation. Original files unchanged. No mask overlay yet; device validation pending.

## V0.4.4 Stability
Photo acquisition prioritized independently of base/AI, including untracked photos explicitly flagged without pose; RGB buffer stride handling; Raw Depth age tolerance 500ms and duplicate rejection, confidence matching tolerance 50ms, no unmasked fallback in AI mode; balanced default with stride 2, AI 500ms objective; per-session diagnostic JSON even without mesh, separate UI states, reusable YUV plane buffers, atomic AI selection and output cleanup. No guaranteed recovery from native hangs or unavailable depth; restart scan if needed. Device validation pending.

## V0.4.5 Hybrid recovery
Default dense Depth API RGB fusion, AI opt-in before geometry; depth acquisition independent of selection, explicit reticle selection and short-lived last-frame mask preview (not motion compensated). No raw confidence threshold for dense depth; uniform weights. Studio offline rebuild by individual anchored session from JPEG/depth/pose, uses stored depth-to-image mapping in new captures, legacy centered crop approximation only after warning; no AI offline. New files only. Experimental geometry and device validation pending.
