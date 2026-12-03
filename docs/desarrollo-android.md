# Desarrollo y distribución de Franca

## Entrega firmada

Para firmar un APK de distribución, configura en la sesión local de PowerShell
`FRANCA_RELEASE_KEYSTORE`, `FRANCA_RELEASE_ALIAS`, `FRANCA_RELEASE_STORE_PASSWORD`
y `FRANCA_RELEASE_KEY_PASSWORD`. Usa un almacén externo al repositorio y guarda
una copia de recuperación de la clave. Ejecuta `.\scripts\validar-entrega.ps1 -Release`.
El script verifica la firma, el paquete, la versión y la alineación de 16 KB, y guarda
el APK y su SHA-256 en `build/entregas`. La opción `-ReleaseCheck` junto con
`-Release` genera un APK de verificación con un paquete separado de la instalación
principal. Usa un certificado de prueba para esa comprobación.

Las instalaciones piloto firmadas con otro certificado requieren trasladar el
historial con una copia cifrada de Franca. Exporta y comprueba la vista previa de
la copia antes de cambiar de instalación. Conserva el archivo fuera del almacenamiento
privado de la app. Tras instalar la versión firmada, restaura la copia, revisa los
saldos y vuelve a configurar los avisos. Si usas Gmail, registra la huella del
certificado nuevo en el cliente OAuth de Android.

Franca cifra la base local de Room con SQLCipher. La primera apertura convierte
la base anterior y valida la copia cifrada antes de retirar los archivos antiguos.
Android Keystore protege la clave local. La copia exportada con contraseña sirve
para mover el historial a otra instalación.

## Probar pagos BCP por Gmail

1. En [Google Cloud](https://console.cloud.google.com/), crea o abre un proyecto para Franca y habilita la [API de Gmail](https://console.cloud.google.com/apis/library/gmail.googleapis.com).
2. En Google Auth Platform, configura **Branding** y **Audience** para pruebas externas y agrega la cuenta que recibe los correos de BCP como usuario de prueba. En **Data Access**, añade `https://www.googleapis.com/auth/gmail.readonly`.
3. En [Clients](https://console.cloud.google.com/auth/clients), configura el cliente **Android** con el paquete `com.grafito.finanzas` y la huella SHA-1 `CB:62:AA:FE:D1:07:D1:51:DA:E2:BE:BC:ED:4E:B9:6D:95:0A:FF:D5` del certificado que firma el APK privado 0.2.8. Para comprobar otro APK, ejecuta `apksigner verify --print-certs archivo.apk` y usa el SHA-1 del certificado (`certificate SHA-1 digest`). [Guía de Android](https://developer.android.com/identity/authorization#set_up_your_google_cloud_console_project)
4. En el teléfono, abre **Franca → Ajustes → BCP → Respaldo opcional → Configurar → Conectar Gmail** y autoriza en la pantalla de Google. **Buscar ahora** permite consultar las confirmaciones compatibles de los últimos siete días. Android programa las siguientes revisiones cada 15 minutos y puede retrasarlas.
5. Toca **Revisar y registrar** en un aviso de Franca o abre **Gastos por revisar** en Ajustes. Elige la cuenta y la categoría si corresponde, y confirma.

El piloto reconoce correos autenticados de BCP en soles, incluidos pagos a celular y con QR, cuando puede identificar una operación saliente, un importe, una fecha y hora y un número de operación. Franca usa la fecha y el número de operación para reconocer un pago que ya detectó o registró. **Desactivar correo** borra la conexión local y cancela las consultas; conserva los movimientos pendientes y el servicio de lectura directa. Puedes retirar el permiso de Google desde las [conexiones de tu cuenta de Google](https://myaccount.google.com/connections).

## Iniciar en Windows (Android Studio)

1. Instala **Android Studio** con Android SDK **API 37**. Gradle usa **JetBrains Runtime 21** para su daemon, según `gradle/gradle-daemon-jvm.properties`.
2. Clona el proyecto con `git clone https://github.com/Yhon-26/Franca_app.git`.
3. Ejecuta **`preparar-windows.bat`** si necesitas verificar o recuperar el JAR del wrapper. El script comprueba el SHA-256 del JAR 9.8.2 y el wrapper verifica por separado la distribución Gradle 9.9.0.
4. Abre Android Studio → **Open** → selecciona la carpeta `Franca_app`.
5. Espera a que termine **Gradle Sync** (requiere internet la primera vez). Acepta instalar SDK si te lo solicita.
6. Conecta un Android (API 26 o superior) con depuración USB o inicia un emulador. Pulsa **Run ▶**.
7. Para crear un APK de depuración: menú **Build → Build APK(s)**, o en consola de proyecto `gradlew.bat assembleDebug`. Ruta esperada: `app\build\outputs\apk\debug\app-debug.apk`.

El proyecto usa Kotlin integrado en Android Gradle Plugin. El wrapper fija la distribución de Gradle y su SHA-256 en `gradle/wrapper/gradle-wrapper.properties`.

## Desarrollo y entregas familiares

- `mejoras-para-usar-franca-a-diario` reúne las mejoras que está probando Yhon.
- `version-para-la-familia` recibe las mejoras elegidas para la siguiente entrega.
- La etiqueta `base-franca-nueva-0.2.28` guarda la base desde la que empezaron estas ramas. Incluye el SHA-256 del APK que ya usa Yhon.

Para que una mejora pueda salir por separado, empieza su rama desde la familiar y ponle un nombre que describa el cambio.

```bash
git fetch origin
git switch -c mejorar-revision-de-pagos origin/version-para-la-familia
```

Puedes integrar esa rama en la línea de pruebas mientras siguen avanzando otras mejoras. Cuando el cambio esté listo y Yhon decida compartirlo, abre un pull request a `version-para-la-familia` desde la rama de esa mejora. Si el trabajo ya está mezclado con otros cambios en la línea de pruebas, prepara una rama desde la familiar con los commits necesarios para esa entrega y sus dependencias.

### Preparar la siguiente entrega

1. Sube `baseVersion` y `versionCode` en `app/build.gradle.kts` para la entrega. La validación de Android corre en los pull requests y al actualizar la rama familiar.
2. Compila desde el commit elegido en la rama familiar. Conserva el APK anterior con su SHA-256 para verificar la actualización. Usa `-Release` para una instalación firmada con su clave de distribución, o `-FreshInstall` para la edición de prueba **Franca Nueva** con el mismo certificado de pruebas.
3. Compara el paquete, el código de versión y el certificado con los de la APK anterior. Prueba instalar la candidata encima en el emulador y abrirla con movimientos de prueba. Si la familia usa **Franca** (`com.grafito.finanzas`) y va a pasar a **Franca Nueva** (`com.grafito.finanzas.nueva`), verifica la exportación y restauración de una copia cifrada.
4. Guarda el APK y su `.sha256` en un borrador de GitHub Releases con una etiqueta `vX.Y.Z` asociada al commit probado. Añade una nota corta con los cambios de esa entrega.
5. Cuando Yhon elija compartirla, publica el borrador y pasa el enlace de esa versión concreta. Para un envío directo, usa el mismo APK validado.

## Preparar un APK de prueba en Windows

Desde la raíz del proyecto, ejecuta `.\scripts\validar-entrega.ps1`. Requiere Python 3 y Android SDK Build-Tools 35.0.0 o posterior. El comando ejecuta las pruebas unitarias y Lint, compila el APK de depuración y verifica su firma y alineación de 16 KB. El APK validado queda en `build/entregas` junto con su SHA-256. El identificador de la compilación figura en el nombre del APK y en Ajustes.

Para ejecutar también las pruebas instrumentadas, usa `.\scripts\validar-entrega.ps1 -EmulatorSerial emulator-5554` con un emulador de pruebas iniciado. La variante `.validation` usa datos separados de la instalación habitual. Usa `-Offline` si todas las dependencias ya están en la caché local.

## Preparar una instalación nueva

Ejecuta `.\scripts\validar-entrega.ps1 -FreshInstall` para generar un APK optimizado con R8 y firmado para pruebas locales. Android lo muestra como **Franca Nueva** e inicia una base vacía en el paquete `com.grafito.finanzas.nueva`. Gmail usa un cliente OAuth de Android registrado para ese paquete y la huella SHA-1 de su certificado.

## Tecnologías del proyecto

- Kotlin integrado en Android Gradle Plugin · Compose Compiler 2.3.21
- Android Gradle Plugin 9.5.2 · Gradle 9.9.0 · compileSdk 37 · targetSdk 36
- Compose BOM 2026.09.00 · Material 3 · Activity 1.13.0
- Room 2.8.5 · KSP 2.3.10 · ViewModel/Lifecycle 2.11.0 · DataStore 1.3.0 · graphics-path 1.1.0
- WorkManager 2.12.0 · Kotlin Coroutines 1.11.0
- La migración de targetSdk a Android 17 requiere validar sus cambios de comportamiento antes de activarlos.
- Mínimo Android 8.0 (API 26)

## Seguimiento de ingeniería

1. Validar en teléfono físico y Android API 26/otras versiones; probar el selector real de archivos y la recuperación en otro dispositivo.
2. Completar revisión TalkBack, teclado numérico según IME, orientación, tamaños de pantalla y uso prolongado.
3. Probar el bloqueo con credenciales de Android en equipos físicos y en versiones anteriores a Android 11.
4. Medir el tiempo de registro con personas reales: meta inicial 3 segundos para gasto habitual.
5. Widgets, accesos rápidos, categorías configurables, sugerencias basadas en hábitos y recordatorios opcionales.
