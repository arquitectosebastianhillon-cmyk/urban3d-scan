# URBAN3D Scan V0.1
Prototipo Android nativo de adquisición fotográfica arquitectónica. Cámara del sistema, proyectos locales, captura secuencial guiada (confirmación manual), escala y referencia física registradas, exportación ZIP con fotos y JSON. No calcula dimensiones ni reconstruye modelos todavía.

## Compilación
JDK 17, Gradle 8.9, Android SDK 35. Ejecutar gradle :app:assembleDebug. En GitHub Actions, abrir Android APK y descargar el artefacto de una ejecución exitosa. Extraer el APK de depuración del ZIP antes de instalar.

## Prueba inicial
Crear proyecto Maqueta 1:100, referencia 100 mm; capturar 5 fotos con solape; cerrar y reabrir; verificar contador y exportar ZIP; comprobar project.json y fotos. Probar cancelar captura. Repetir con Interior. La referencia solo se registra.

## Privacidad
No subir fotografías, datos de clientes ni credenciales al repositorio público. Los datos permanecen en el almacenamiento privado de la app hasta compartirlos.
