# Preparación de Franca para Google Play

**0.3.10 (82) · Revisión local** — [Guía de publicación](PUBLICACION.md) · [Validación](VALIDACION-0.3.10.md) · [Matriz para testers](PRUEBAS.csv) · [Ficha](FICHA.md)

Los procedimientos de firma de las versiones anteriores son históricos. Para la entrega actual seguir la guía de publicación de 0.3.10.

[Pruebas de 0.3.9](VALIDACION-0.3.9.md) · [Pruebas de 0.3.8](VALIDACION-0.3.8.md) · [Pruebas de 0.3.7](VALIDACION-0.3.7.md) · [Guía de pruebas de 0.3.10](PARTICIPANTES.md) · [Preparación de consola](CONSOLA.md)

**0.3.6 (78)** · [Informe de rendimiento, accesibilidad y voz](VALIDACION-0.3.6.md) · [Recursos de la ficha](FICHA.md)

## Referencia histórica de la versión 0.3.5

**Decisión actual — mantener en pruebas locales.** El paquete de evaluación está sin firmar y la política sigue en borrador. No se creó una ficha, no se registró una clave y no se envió ninguna declaración.

## 1. Identidad y separación

Franca 0.3.5 (77), objetivo API 37. La edición pública usa provisionalmente `com.grafito.finanzas.play`. Confirmar este identificador antes de la primera carga. Si cambia, actualizar Gradle, la auditoría, el verificador, las autoridades y las pruebas afectadas. Volver a comprobar instalación y actualización.

La inspección del paquete encontró la etiqueta Franca, sin permiso INTERNET ni los indicadores revisados de Gmail o de paquetes personal y de validación en el código DEX. No activar opciones de instalación personal para construir el AAB. Mantener separados los datos y certificados de las otras ediciones.

## 2. Privacidad y declaraciones

- [Declaraciones propuestas, SDK y clasificación financiera](DECLARACIONES.md). Confirmar con Play la clasificación y el tipo de cuenta antes de elegir el titular.
- [Instrucciones para quien revise la aplicación](REVISION.md). Confirmar el recorrido con la versión firmada.
- Completar responsable y correo en [la fuente de la política](../../app/src/main/res/raw/privacidad.txt), quitar el aviso de borrador y regenerar. Revisar los flujos opcionales de dictado, avisos, documentos y copias con el titular. Validar la declaración contra todos los canales activos.
- Publicar la página en una URL HTTPS estable, accesible sin iniciar sesión. Comprobar desde otro dispositivo que coincida con el texto de la app. Registrar la URL en la ficha.

## 3. Compilación, firma y recuperación

Desde la raíz con JDK 21, SDK de Android, PowerShell y Python 3 en PATH, ejecutar en Windows sin credenciales de publicación:

```powershell
.\gradlew.bat --warning-mode=fail :app:assembleValidation :app:assembleValidationAndroidTest :app:testValidationUnitTest :app:inventoryPlayRuntime :app:assembleRelease :app:bundleRelease :app:lintRelease :app:lintValidation
.\scripts\auditar-manifiesto.ps1
.\scripts\preparar-play.ps1
python scripts/verificar_play.py
python scripts/verify_apk_16kb.py app/build/outputs/apk/release/app-release-unsigned.apk
```

Revisar `build/play/privacidad.html` y `app/build/outputs/bundle/release/app-release.aab`. La automatización de GitHub también comprueba el inventario, el borrador web y el AAB. En esta entrega solo se ejecutaron controles locales.

Cuando se aprueben identidad y política, definir [Play App Signing](https://developer.android.com/studio/publish/app-signing?hl=es-419) y una clave de carga exclusiva fuera del repositorio. Guardar una copia cifrada, el alias y las huellas de ambos certificados. Ensayar la recuperación en un entorno aislado. Si se pierde la clave de carga, solicitar su restablecimiento en Play Console.

Inyectar mediante un gestor de secretos `FRANCA_PLAY_KEYSTORE`, `FRANCA_PLAY_ALIAS`, `FRANCA_PLAY_STORE_PASSWORD` y `FRANCA_PLAY_KEY_PASSWORD`. Ejecutar `.\scripts\preparar-play.ps1 -Firmar` y verificar el certificado de la copia firmada antes de cargarla. El bloqueo por borrador funcionó. La firma con credenciales reales queda por probar.

## 4. Resultados de validación

| Comprobación | Evidencia local |
| --- | --- |
| Compilación | Gradle con avisos tratados como errores. 131 pruebas unitarias aprobadas, sin omisiones. Lint sin incidencias en release y validation. |
| Inventario | 8 permisos, 6 componentes exportados y 119 artefactos de ejecución coincidentes. Comprobados el servicio lector y el proveedor de tonos. Revisión por patrones de credenciales, limitada a los archivos que cubre el script. |
| AAB | SHA-256 `50d36ad9eb3950ce98c03e2d7f9123a91016a8061690888d9b09f0794a8f4164`. Validado con bundletool 1.18.3. El verificador rechazó el paquete anterior y bloqueó el modo final con el borrador. |
| Páginas de 16 KB | zipalign y 8 bibliotecas nativas de 64 bits aprobados en el APK release. Instalación limpia desde el AAB en emulador API 37.1 de 16 KB. |
| Actualización | APK universales derivados de los AAB con firma de prueba en API 34. La actualización 76 → 77 conservó S/ 55,00 ficticios en Efectivo. Sin red, al denegar el micrófono se pudo volver al registro manual. Falta comprobar la distribución de APK divididos por Play. |
| Instrumentación | 203 de 208 casos únicos aprobados en dos grupos y repeticiones específicas. Se corrigieron sincronización, confirmaciones de permisos y selección de filas en las pruebas. Se repitieron los fallos y se activaron selector de archivos, reapertura tras restaurar y rendimiento. |
| Interfaz | Pruebas de texto grande, ancho compacto, horizontal, contraste en ambos temas, estados accesibles y lectura sin conexión. Inspección de Inicio y Registrar a 1200 × 1600, 260 dpi y fuente al 130 %. Falta un recorrido manual completo con TalkBack. |
| Redmi | Dictado local confirmado por el usuario con Pasaje por S/ 1 en Efectivo. Se retiró la app temporal. La personal permaneció en 0.3.4 (76). |

Los cinco casos condicionales omitidos fueron `manualVoiceOnDevice`, `twoExpensesByRealVoice`, `askWithRealVoice`, `liveVoiceOnSimulatedPayment` y `SavingsTest.upgrade`. Los cuatro primeros requieren intervención de voz. El último necesita una instalación histórica con datos específicos anteriores a las metas. La prueba manual de voz y la actualización desde 0.3.4 cubren escenarios distintos.

### Rendimiento observado

En el emulador API 34 con 25 000 movimientos, la primera búsqueda lógica tardó **4,08 s** (una muestra). En caliente la mediana fue 23 ms en 15 intentos. Las medianas de interfaz fueron 283 ms al abrir el historial, 416 ms al buscar y 197 ms al cambiar el mes, con siete muestras por operación. En la prueba de desplazamiento, el percentil 95 fue 20 ms en cuentas y 28 ms en historial, con 11 de 370 y 15 de 372 fotogramas fuera de plazo respectivamente.

Muestras puntuales de memoria PSS de Android, 220 210 kB durante instrumentación y 45 928 kB en la apertura de la edición pública en el otro emulador. Son cargas y dispositivos distintos. No se midieron máximos ni se descartaron fugas. Repetir en hardware físico con compilación optimizada y perfilar la primera búsqueda antes de decidir cambios.

## 5. Criterios de salida

1. Confirmar identificador, titular, cuenta, contacto, política pública y clasificación. Resolver el tratamiento de las opciones que dependen de proveedores externos.
2. Preparar ficha y recursos definitivos con datos ficticios, países, precio, edades y cuestionario de clasificación. Revisar Seguridad de los datos, funciones financieras, anuncios y acceso.
3. Firmar, registrar huellas y hash del archivo definitivo e iniciar una prueba interna. Revisar el informe previo al lanzamiento, permisos denegados, actualización y recuperación de copias en dispositivos físicos.
4. Registrar los resultados pendientes, revisar rendimiento y accesibilidad, y ejecutar prueba cerrada si corresponde al tipo de cuenta. Registrar participantes, incidencias y correcciones reales.
5. Autorizar producción por separado. Supervisar fallos y bloqueos durante el despliegue. Si aparece una regresión, detener la expansión y distribuir una corrección con código de versión superior que conserve la base existente.
