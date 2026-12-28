# Franca 0.3.1 · Auditoría de seguridad y privacidad

**Decisión propuesta** — Aplazar la distribución pública hasta cerrar los puntos de prioridad alta y revisar la variante que se entregará a Google. El riesgo principal es que información financiera aparezca fuera de las pantallas protegidas y que el usuario no conozca el alcance de algunos tratamientos.

Base `84ce95c` de `pulir-experiencia-movil`. Rama de trabajo `preparar-publicacion-google-play`, código de versión 73. Se mantuvo el identificador base para examinar el comportamiento existente. **El artefacto local de auditoría no debe distribuirse sobre la edición familiar.** Esta fase documenta el estado y añade controles de revisión. No cambia los flujos financieros ni corrige los hallazgos.

## Alcance y criterio

Se revisaron el código Android, el manifiesto fusionado, recursos, preferencias, almacenamiento, entradas externas, procesos en segundo plano, configuración de compilación, CI y pruebas. Se consideraron el propietario, las personas con acceso al teléfono desbloqueado, otras apps, el sistema Android y proveedores externos. Las rutas Kotlin se indican desde [el código principal](../../app/src/main/java/com/grafito/finanzas/). Las prioridades son decisiones técnicas internas para la preparación de Play. No constituyen una certificación o un dictamen legal.

## Hallazgos y criterios de cierre

### Alta · 01. Importes de avisos con bloqueo activo

**Evidencia de código.** En `notifications/YapeAlerts.kt:49–94`, el bloqueo condiciona la cuenta de acción rápida, mientras el título conserva la etiqueta y el importe, y el cuerpo puede incluir la categoría. `receipts/BcpMailAlerts.kt:24–39` incluye el importe en el piloto de correo. La variante pública genérica y VISIBILITY_PRIVATE dependen de cómo Android presente los avisos. Una persona con el dispositivo desbloqueado podría leer información sin abrir Franca. Esto no implica acceso a la base de datos. [Visibilidad en Android](https://developer.android.com/develop/ui/compose/notifications/create-notification).

`data/UserPreferences.kt:99–110` oculta widgets y cancela los resúmenes al activar el bloqueo. No se observa allí la retirada de todos los avisos previos de pagos, calendario o deshacer. `CalendarWorker.kt` usa texto genérico para nuevos avisos con bloqueo, pero omite claves que ya considera vistas. `BudgetMonitor.kt` sí observa el cambio de bloqueo.

**Cierre** — Centralizar la redacción según el bloqueo, ocultar importes, contrapartes y categorías también en vistas expandidas y acciones. Actualizar o cancelar avisos ya emitidos. Si no se puede leer la preferencia, usar contenido genérico. Probar antes y después de activar el bloqueo con la pantalla del sistema abierta y cerrada, incluidas notificaciones agrupadas, historial del sistema y acciones pendientes. No prometer retirar copias que ya se entregaron a terceros.

### Alta · 02. Explicación y consentimiento del lector de notificaciones

`ui/screens/YapePanel.kt:141–181` permite activar la preferencia antes de la explicación de acceso. `strings_finance_ui.xml:110` solo indica que se concederá acceso para detectar pagos. Si el acceso del sistema ya existe, esa explicación puede omitirse. `notifications/YapeNotificationListener.kt:38–41,68–140` revisa avisos activos al conectarse, filtra Yape e Interbank antes de extraer texto, comprueba fecha y activación y procesa avisos en segundo plano. El filtro es una salvaguarda importante, pero Android concede acceso de alcance más amplio. No se identificó lectura de SMS, contactos ni servicios de accesibilidad en el manifiesto.

**Cierre** — Antes de habilitar la lectura, explicar alcance del permiso, apps filtradas, importes, fechas, contrapartes, finalidad, segundo plano, conservación y revocación. Ofrecer aceptar o continuar manualmente. Separar lectura de publicación de avisos. Comprobar primera activación, denegación, permiso ya concedido, desactivación, reinicio y revocación. Verificar que con la función apagada no se creen sugerencias. [Política de datos de usuario](https://support.google.com/googleplay/android-developer/answer/10144311?hl=es).

### Alta · 03. Política pública y declaraciones incompletas

En `ui/screens/SettingsScreen.kt:169–175` y `strings_finance_ui.xml:99` se muestra una explicación breve. No se encontró una política completa o enlace en la app. El texto menciona conectar Gmail, aunque `BcpPanel.kt:37–41` ofrece compartir comprobantes y revisar pendientes. No se verificó si existe una web externa o una ficha en Play Console.

**Cierre** — Publicar política accesible en web y app que identifique responsable y contacto, finalidad por dato, destinatarios, conservación, borrado, seguridad y tratamiento de copias. Ajustar el texto al producto efectivo. Conciliar la declaración de Seguridad de los datos con la versión final y completar [funciones financieras](https://support.google.com/googleplay/android-developer/answer/13849271?hl=es) según la función real. No se observó un sistema de cuentas de usuario de Franca. Las cuentas de dinero locales son registros financieros.

### Alta · 04. Voz y servicios de terceros

`notifications/VoiceRecognition.kt:14–36` prefiere reconocimiento local cuando es compatible y puede usar el servicio predeterminado. [Android advierte que este servicio puede enviar audio a servidores](https://developer.android.com/reference/android/speech/SpeechRecognizer). `ManualVoiceButton.kt` y `FrancaVoiceActivity.kt` gestionan el permiso de micrófono. `QuestionsDialog.kt:94` menciona el servicio, pero no explica todas las rutas de dictado. No se observó almacenamiento deliberado de grabaciones en Franca. No se midió el tráfico real.

**Cierre** — Explicar el posible tratamiento externo antes del dictado en todas las entradas y ofrecer escritura manual. Decidir entre modo exclusivamente local y alternativa externa informada. Verificar indisponibilidad del idioma, denegación y cancelación. Revisar también los diagnósticos de [ML Kit](https://developers.google.com/ml-kit/android-data-disclosure) antes de declarar que no hay recopilación. La existencia de telemetría del SDK no demuestra que se envíen comprobantes.

### Alta · 05. Separación de identidad y firma

`app/build.gradle.kts:17–43` mantiene el paquete base `com.grafito.finanzas` utilizado por la familia. La variante personal agrega `.personal` con firma de depuración. La validación usa `.validation`. El script `scripts/validar-entrega.ps1` contempla firma de APK mediante variables de entorno. Este análisis no inspecciona claves privadas ni acredita una configuración de Play App Signing.

**Cierre** — Decidir un identificador público independiente y comprobar su disponibilidad. Separar clave de carga y firma de distribución, proteger su recuperación, impedir entregas de depuración y probar instalación paralela, actualización y transferencia voluntaria por copia. [Firma en Android](https://developer.android.com/studio/publish/app-signing).

### Media · 06. Retención y eliminación

`data/YapeSuggestion.kt:74–87,126–137,204` marca descartes y pone el importe en cero. Pueden permanecer campos como comercio o referencias de contraparte hasta la limpieza. El umbral es siete días y la purga se ejecuta al procesar o cargar datos (`model/YapePaymentsViewModel.kt:57,84`). No equivale a borrado garantizado en el día siete. `data/BcpMailSuggestion.kt:31–35` conserva identificador y fecha tras descartar, sin plazo visible en ese DAO. Al restaurar se desactivan pendientes y se reemplazan registros en una transacción (`FinanceRepository.kt:278–300`).

**Cierre** — Documentar plazos, separar lo imprescindible para deduplicación de los datos de presentación y limpiar estos últimos cuando ya no se necesiten para deshacer. Verificar descartes, inactividad, restauración y reinicio. Proporcionar instrucciones de borrado de datos y copias exportadas sin afectar las otras ediciones.

### Media · 07. Comprobantes compartidos

`receipts/BcpReceiptActivity.kt:176–206` puede guardar automáticamente un gasto con origen reconocido, importe e identificador antes de elegir categoría. Se trata de un asiento local. El OCR es una estimación. `SharedReceiptReader.kt:45–76,120–172` comprueba origen para el registro automático, acepta URI de contenido, limita texto a 12 000 caracteres y archivos a 12 MiB, reduce imágenes y trata el PDF en caché privada, con borrado en la salida normal y por excepción. Una interrupción del proceso puede dejar restos.

**Cierre** — Explicar el guardado automático, ofrecer revisión previa o deshacer, comprobar importes y duplicados con comprobantes simulados de distintos formatos. Verificar limpieza de temporales tras interrupción, sin eliminar otros archivos.

### Media · 08. Piloto de Gmail y minimización del paquete

`receipts/BcpGmailClient.kt:20–23,70` solicita [gmail.readonly](https://developers.google.com/workspace/gmail/api/auth/scopes) y usa HTTPS. El piloto guarda correo, estado y fechas en DataStore (`BcpGmailSync.kt:28–49`). No se encontró llamada a la pantalla de conexión desde Ajustes. La búsqueda de cadenas en el DEX del AAB de esta revisión no encontró `gmail.readonly`, `gmail.googleapis.com` ni `Conectar Gmail`. El manifiesto fusionado conserva componentes de autenticación. La búsqueda estática no prueba ausencia de comunicaciones.

**Cierre** — Aislar el piloto, sus dependencias, trabajo programado y textos de la edición pública. Si se reactiva, revisar autorización, permisos, revocación, destino de datos y requisitos de Google. No eliminar datos heredados sin un plan de transición.

### Media · 09. Configuración, diagnósticos y entrega

DataStore guarda opciones de bloqueo, marcas temporales de captura y visibilidad de widgets. SharedPreferences registra avisos de presupuesto y calendario vistos. Estos metadatos quedan en almacenamiento privado, fuera de SQLCipher. `widgets/FrancaWidget.kt:127` registra una excepción y el piloto de Gmail registra estados de autorización. No se observó registro explícito del contenido de movimientos en esas llamadas. No se garantiza el contenido de excepciones de terceros.

**Cierre** — Revisar logs de release con datos ficticios, minimizar metadatos y verificar su eliminación. Revisar dependencias y avisos de seguridad antes de publicar. El wrapper fija la suma de la distribución y CI usa acciones fijadas por commit. No se encontró configuración de verificación de artefactos de Gradle en `gradle/`. El flujo Android se ejecuta por solicitud de integración o push a main o familia. Esta rama requiere ejecución local o una solicitud de integración para ese flujo.

## Inventario de tratamiento

| Datos | Dónde se procesan o guardan | Destino y control |
|---|---|---|
| Cuentas, movimientos, categorías, metas, presupuestos, deudas, calendario, favoritos | Room y SQLCipher en el dispositivo | Persisten hasta su eliminación o sustitución. Los resúmenes, widgets y copias son salidas separadas |
| Notificaciones de pagos | Lector opcional, base local y avisos propios | Se filtra por paquetes de Yape e Interbank. Aplican los hallazgos 01, 02 y 06 |
| Imágenes, PDF, texto, importes y referencias de operación | URI compartida, OCR y caché privada | Se guardan datos derivados de operaciones. Revisar telemetría de ML Kit y temporales |
| Audio y transcripción | Micrófono y reconocedor de Android | Puede intervenir el proveedor externo. El movimiento confirmado puede contener datos dictados |
| Copia manual | Archivo cifrado elegido con el selector del sistema | Puede salir del equipo si se elige un proveedor en la nube. Su borrado depende del destino elegido |
| Autenticación | Credencial del sistema o biometría | La app recibe el resultado de autenticación. No se identificó almacenamiento de plantillas biométricas |
| Preferencias y diagnósticos | Archivos privados, sistema y SDK | Verificar por biblioteca y distinguir información local de la efectivamente transmitida |

## Controles observados

- `EncryptedFinanceOpenHelper.kt:42–78,123–160` protege la contraseña de SQLCipher mediante Android Keystore y AES-GCM. La clave envuelta está en noBackupFilesDir. La preferencia de bloqueo cubre la interfaz y no exige autenticar cada consulta en segundo plano.
- `BackupCipher.kt`, `BackupFiles.kt`, `BackupSnapshot.kt` y `BackupViewModel.kt` implementan cifrado autenticado, contraseña de al menos 12 caracteres, límite de 16 MiB, validación de referencias, limpieza de búferes y vista previa. Una copia no reemplaza el almacenamiento seguro de su contraseña.
- `AndroidManifest.xml` desactiva copias automáticas y tráfico en claro. `res/xml/data_extraction_rules.xml` excluye los dominios de nube y transferencia. No se verificó cada implementación de fabricante.
- `FrancaAppLock.kt:45–90` protege la ventana mediante FLAG_SECURE al estar habilitado o pendiente de lectura, bloquea al detenerse y no presenta el contenido si la preferencia no se puede leer. El bloqueo está desactivado por defecto. La acción rápida también consulta el bloqueo del dispositivo y de la app en `ExpenseActionReceiver.kt:59–66`.
- El manifiesto fusionado declara Internet, biometría, publicación de notificaciones, micrófono, activación de CPU, estado de red, arranque, servicio en primer plano y permiso propio del receptor dinámico. El servicio de escucha está restringido por BIND_NOTIFICATION_LISTENER_SERVICE. No aparece permiso de lectura de SMS, contactos, ubicación o almacenamiento general.
- De siete componentes con exportación explícita, tres son propios. MainActivity gestiona navegación, BcpReceiptActivity recibe comprobantes y FrancaToneProvider permite leer tonos predefinidos. Los otros cuatro son de Google Sign-In, WorkManager y ProfileInstaller con permisos en el manifiesto. Revisar cada cambio de dependencia.
- La revisión de nombres y patrones en archivos rastreados no encontró almacenes de claves, bases locales, archivos de entorno, claves privadas o tokens de los formatos buscados. No se inspeccionaron el historial completo, los secretos externos ni las credenciales de firma.

## Evidencias y reproducción

Ejecución local del 28 de diciembre de 2026. Desde la raíz, con el SDK disponible y dependencias en caché, usar PowerShell.

```powershell
.\gradlew.bat --offline --max-workers=2 :app:testValidationUnitTest :app:bundleRelease
.\scripts\auditar-manifiesto.ps1
.\gradlew.bat --offline --max-workers=2 :app:assembleValidation :app:assembleValidationAndroidTest
```

- 127 pruebas unitarias aprobadas sin omisiones ni errores. Incluyen el ciclo de copia, rechazo de contraseña incorrecta, archivo alterado y truncamiento.
- AAB de revisión sin firma, confirmado con jarsigner. SHA-256 local `46C1A209EFC64B941DA4B09BF40F4E283D7929ABC24486F9C6B090C23D11D155`. Compilación y lintVitalRelease correctos. Gradle avisó que empaquetó cuatro bibliotecas nativas sin retirar símbolos. Revisar el paquete definitivo. No se ejecutó lint completo en esta revisión.
- [Comprobación del manifiesto](../../scripts/auditar-manifiesto.ps1) aprobada. Compara versión, paquete, copias, depuración, tráfico en claro, permisos y componentes exportados explícitamente con el inventario de esta auditoría. Recompilar antes de usarla. Si cambia la identidad pública, revisar el inventario antes de modificarlo. La comparación detecta diferencias, no certifica la seguridad del comportamiento.
- Prueba dinámica en emulador temporal API 37 x86_64 con `getconf PAGE_SIZE` igual a 16384, solo paquetes de validación y datos simulados. No se instaló el AAB. Para repetir, instalar los dos APK de validación únicamente en un emulador desechable y ejecutar desde Android Studio las siguientes selecciones de androidTest.

| Prueba | Resultado |
|---|---|
| `AppLockUiTest` | Aprobada |
| `WidgetTest#lockClearsVisibilityForAllInstances` | Aprobada |
| `WidgetTest#budgetStatesAndPrivacyOnSameWidget` | Aprobada |
| `FinanceIntegrationTest#encryptedRoundTripAndMalformedSnapshotPreserveData` | Aprobada |
| `FinanceIntegrationTest#failedRestoreRollsBackEntireDatabase` | Aprobada |
| `FinanceIntegrationTest#persistedDatabaseSurvivesCloseAndReopen` | Aprobada |
| `BcpReceiptTest#sharedSinglePagePdfIsReadLocally` | Falló dos veces |
| `BcpMailControlTest#disablingMailCancelsChecksAndPreservesMovements` | Aprobada |
| `FinanceUiTest#lateSummaryUsesPreviousDateAndProtectsLockedAmounts` | Aprobada |
| `FinanceUiTest#weeklyPrivacyAndDeduplicationPreserveDailyNotice` | Aprobada |

**Resultado del PDF** — 9 de 10 casos aprobados. La aserción en `BcpReceiptTest.kt:322` esperaba 1250 céntimos y recibió null, también al repetir por separado. No se alcanzó la comprobación de la referencia de operación. Tras la prueba no se encontraron temporales con prefijo franca-receipt en la caché del paquete. El lector limita el OCR a 15 segundos y comparte el resultado vacío entre varios caminos. No se aisló la causa. El fallo indica un problema de reconocimiento en este entorno, sin evidencia de fuga de datos. Antes de publicar, distinguir tiempo agotado, error del motor y texto ambiguo sin registrar el comprobante, repetir en ARM64 y confirmar que no se guarde un importe incorrecto.

## Límites y siguiente revisión

La muestra confirma funcionamiento parcial en 16 KB. No se hizo una prueba exhaustiva del paquete final en ARM64, tráfico real por proveedor, cuentas bancarias, Gmail autorizado, hardware biométrico, recuperación tras pérdida de credenciales, sesiones prolongadas ni revisión de Play Console. Queda pendiente contrastar la política y las declaraciones del editor con la variante final. Las pruebas de resúmenes no cubren los avisos de pago del hallazgo 01.

Orden recomendado para 0.3.2 — primero avisos privados y consentimiento del lector, después voz y retirada del piloto de correo, política y mapa de datos. En paralelo resolver el PDF y, antes de cualquier distribución, separar paquete, firma y canal. Repetir las pruebas con datos simulados y documentar la evidencia de cierre de cada punto.
