# Franca 0.3.10 · Guía de publicación

**Estado de salida — revisión local.** No hay autorización de producción. El archivo de revisión contiene un AAB sin firma. No se debe cargar el ZIP ni el archivo de la carpeta NO-SUBIR en Play Console.

Consultar la [hoja de consola](CONSOLA.md) y la [guía para participantes](PARTICIPANTES.md). La política y el soporte se sirven juntos, con los nombres privacidad.html y soporte.html. Probar ambos enlaces en una ventana privada, en un teléfono y en una red externa. Comprobar que el servidor no inyecta analítica ni exige iniciar sesión.

Antes de firmar, ejecutar `python scripts/privacidad_play.py` para revisar registros directos y añadir `--osv` para volver a consultar las coordenadas Maven públicas en OSV. La verificación del AAB firmado compara también los archivos internos con los del AAB sin firmar. Un archivo parcial que falle la comprobación no constituye una entrega.

## 1. Decisiones del titular

| Decisión abierta | Qué cambia al resolverla |
| --- | --- |
| Titular y tipo de cuenta | Aplicar la política financiera. Confirmar con Play el tratamiento de la gestión local de presupuesto. Si corresponde organización, verificar entidad y D‑U‑N‑S. |
| Nombre comercial e identificador | Franca y `com.grafito.finanzas.play` siguen como propuesta. Comprobar titularidad y disponibilidad antes de la primera carga. No usar el identificador personal ni el familiar. |
| Responsable, correo y alojamiento | Completar los tres campos de la política. Publicar y comprobar privacidad y ayuda desde fuera de la red local. |
| Audiencia, territorios y precio | Declarar el público real, revisar las condiciones de cada territorio y decidir monetización antes de distribuir. |
| Firma | Elegir custodio, aprobar la huella de carga, preparar recuperación y definir la clave gestionada por Play. |

Cada decisión debe quedar documentada por el titular. Si cambia el paquete, actualizar el sufijo de release, `scripts/auditar-manifiesto.ps1`, `scripts/verificar_play.py`, pruebas, autoridades y documentación antes de repetir el control de identidad. El paquete público no reemplaza los datos de las demás ediciones.

## 2. Política y soporte

En `app/src/main/res/raw/privacidad.txt` conservar el título y sustituir únicamente el texto de borrador del primer bloque por tres líneas, antes de la primera línea vacía. Usar los prefijos literales `Responsable: `, `Contacto: ` y `Web: ` seguidos del nombre aprobado, correo de soporte y URL HTTPS de la política, respectivamente. No añadir valores de ejemplo. Revisar también `ayuda.txt`.

El mismo contenido alimenta las páginas web y Ajustes → Privacidad. El borrador oculta los botones externos y marca ambas páginas con noindex. Los controles de formato no prueban la titularidad ni la disponibilidad de la URL. Comprobar en otro equipo el certificado, acceso anónimo, lectura móvil, contenido, contacto y ausencia de descargas obligatorias. Abrir los enlaces en Android con y sin navegador y cliente de correo. No adjuntar datos financieros al solicitar soporte.

Completar [las declaraciones](DECLARACIONES.md) y [la guía del revisor](REVISION.md). Registrar los resultados de la revisión de SDK y tráfico para cada flujo de la versión distribuida. Probar arranque, lectura de un PDF ficticio, dictado local, servicio de Android con consentimiento, copia externa y revocación. Distinguir el UID de Franca de los proveedores. No asumir que la ausencia de INTERNET descarta diagnósticos del sistema. No incluir capturas personales, credenciales o identificadores de los testers en Git.

## 3. Construir y verificar

Desde la raíz, en Windows con PowerShell 7, Python 3, Git, JDK 21, SDK Android y las herramientas de Java en PATH. No activar `franca.freshInstall` ni `franca.releaseCheck`. Detenerse ante cualquier fallo.

```powershell
.\gradlew.bat --warning-mode=fail :app:assembleValidation :app:assembleValidationAndroidTest :app:testValidationUnitTest :app:inventoryPlayRuntime :app:assembleRelease :app:bundleRelease :app:lintRelease :app:lintValidation
.\scripts\auditar-manifiesto.ps1
.\scripts\preparar-play.ps1
python -m unittest discover -s scripts -p 'test_play*.py'
python scripts/verify_apk_16kb.py app/build/outputs/apk/release/app-release-unsigned.apk
python scripts/paquete_play.py
```

El paquete de revisión se genera en `build/play`. Revisar su manifiesto SHA-256, las dos páginas sin dependencias externas, el inventario, el AAB, la ficha, las imágenes y las instrucciones de prueba. No se copian archivos de credenciales. El análisis de Git revisa nombres y patrones conocidos de archivos versionados, no certifica la ausencia de cualquier secreto en el historial.

### Firma una vez aprobada

1. Crear una clave exclusiva de carga fuera del árbol de trabajo, sin reutilizar claves personales ni de depuración. Guardar dos copias cifradas en ubicaciones diferentes. Probar la apertura de la copia con `keytool -list -v` y comparar el alias y la huella con el registro del titular.
2. Con un gestor de secretos inyectar en el proceso local `FRANCA_PLAY_KEYSTORE`, `FRANCA_PLAY_ALIAS`, `FRANCA_PLAY_STORE_PASSWORD` y `FRANCA_PLAY_KEY_PASSWORD`. No escribir secretos en el terminal ni en archivos del proyecto. Indicar el paquete confirmado en `FRANCA_PLAY_PACKAGE`, la aprobación de esta entrega en `FRANCA_PLAY_APPROVED_VERSION` con el valor `0.3.10/82` y la huella SHA-256 de carga en `FRANCA_PLAY_UPLOAD_SHA256`.
3. Ejecutar `.\scripts\preparar-play.ps1 -Firmar`. El script revisa identidad y política antes de usar la clave y comprueba la huella, compilación, manifiesto, dependencias y paquete antes de firmar. Solo usar el archivo de nombre único que haya pasado la verificación estricta. Nunca distribuir un archivo parcial. Conservar el hash, commit, versión, certificado y archivo de desofuscación de R8 en almacenamiento privado.
4. En [Play App Signing](https://developer.android.com/studio/publish/app-signing?hl=es-419), registrar por separado la huella de la clave de firma y la de carga. En caso de pérdida o exposición, restringir el acceso, solicitar el restablecimiento de la clave de carga en Play Console, actualizar el registro y ensayar en el canal interno. No cambiar de paquete para resolver la pérdida de la clave.

## 4. Aceptación en Play

Usar [PRUEBAS.csv](PRUEBAS.csv) como plantilla por compilación y dispositivo. Los campos vacíos no cuentan como aprobaciones. Adjuntar incidencias anonimizadas y registrar el resultado de cada repetición. Usar solo datos ficticios.

- **Prueba interna.** Crear el registro de Play con identidad aprobada. Subir únicamente el AAB firmado. Revisar avisos del explorador de paquetes, permisos, símbolos, SDK y firma. Instalar desde el enlace de Play en teléfono y tableta. Comparar con el resultado de bundletool y repetir la actualización entre dos entregas del mismo canal. La clave local de pruebas no debe utilizarse para actualizar una instalación de Play.
- **Revisión previa.** Revisar fallos, ANR, accesibilidad y capturas del informe de lanzamiento previo. Bloquear el avance si hay pérdida de datos, duplicados, importes incorrectos, acceso sin consentimiento, exposición de saldos protegidos o fallos de actualización. Corregir y repetir el caso además de los flujos afectados.
- **Prueba cerrada.** Facilitar el enlace, instrucciones, canal de soporte y mecanismo de salida. Documentar uso, comentarios y cambios reales. Si se admite cuenta personal creada después del 13 de noviembre de 2023, mantener al menos 12 testers inscritos durante 14 días seguidos y solicitar acceso a producción. [Condiciones oficiales](https://support.google.com/googleplay/android-developer/answer/14151465?hl=es).

## 5. Salida y respuesta ante fallos

Completar ficha, contacto, acceso, anuncios, público, clasificación IARC, seguridad de datos y funciones financieras. Revisar la URL publicada y la coherencia entre todos los canales. Resolver las alertas y solicitar autorización del titular antes de enviar a revisión. Consultar [Preparar una aplicación para revisión](https://support.google.com/googleplay/android-developer/answer/9859455?hl=es).

Para el primer lanzamiento controlar el alcance mediante pruebas y territorios autorizados. Para actualizaciones que admitan [despliegue gradual](https://support.google.com/googleplay/android-developer/answer/6346149?hl=es), se propone 5 %, 20 %, 50 % y 100 %, solo cuando haya muestra suficiente y sin incidentes críticos. Evaluar Android vitals y soporte antes de avanzar. Si aparece una regresión, detener la expansión disponible y analizar el alcance. Detenerla no retira la versión de quienes ya actualizaron. Preparar una corrección con código superior, probar la migración desde la versión afectada sin borrar datos y volver al canal interno.
