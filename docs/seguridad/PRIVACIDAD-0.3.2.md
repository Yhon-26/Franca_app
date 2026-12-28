# Franca 0.3.2 · Preparación de Google Play

Rama `preparar-publicacion-google-play`, versión 74. Seguimiento de [la auditoría 0.3.1](AUDITORIA-0.3.1.md). La edición de publicación usa `com.grafito.finanzas.play`. La disponibilidad de ese identificador en Play sigue pendiente. Las ediciones de validación, personal, depuración y comprobación de entrega conservan identidades distintas. El paquete de la familia `com.grafito.finanzas` queda fuera de las salidas normales de esta rama. No se migran datos entre paquetes automáticamente.

## Cambios por hallazgo

1. **Avisos.** PrivateNotices serializa el cambio de bloqueo con la comprobación al publicar. Activarlo retira los avisos activos de esta edición, incluidas acciones rápidas anteriores. Para pagos, calendario y deshacer, si el bloqueo está activo o falla la lectura, se crea un aviso genérico sin acciones ni datos de origen. Los resúmenes y presupuestos redactados conservan sus textos genéricos. Las copias ya entregadas a Android, relojes y otros lectores quedan fuera del control de Franca.
2. **Lectura de pagos.** Consentimiento afirmativo antes de activar el lector incluso con acceso del sistema. Se renueva la autorización interna con una nueva preferencia. Quien actualice desde una edición anterior tendrá que activar otra vez el lector si desea usarlo. Desactivarlo limpia las últimas marcas y rechaza capturas de sesiones anteriores. El permiso del sistema se revoca aparte en Android.
3. **Privacidad.** Ajustes permite consultar el [texto local](../../app/src/main/res/raw/privacidad.txt) sin conexión. El mismo recurso genera la vista web. El responsable y el correo están pendientes por decisión del propietario. Antes de publicar, completar el contacto, revisar el texto, alojarlo en una URL pública y declarar las prácticas en Play Console conforme a la [política de Google](https://support.google.com/googleplay/android-developer/answer/10144311?hl=es).
4. **Voz.** Se ofrece procesamiento local o autorización explícita del servicio de Android para el dictado. Si no existe el idioma local, la opción local no pasa al servicio externo. Se puede continuar a mano. No se guardan archivos de audio. La autorización de voz y el permiso del micrófono son independientes. [Reconocimiento de Android](https://developer.android.com/reference/android/speech/SpeechRecognizer).
5. **Entrega.** La identidad de publicación queda separada. La firma local usa variables FRANCA_PLAY_KEYSTORE, FRANCA_PLAY_ALIAS, FRANCA_PLAY_STORE_PASSWORD y FRANCA_PLAY_KEY_PASSWORD. La ruta de carga del AAB rechaza el borrador, almacenes dentro del repositorio y certificados Android Debug. El titular debe custodiar la clave de carga, guardar una copia independiente y configurar [Play App Signing](https://developer.android.com/studio/publish/app-signing). No se reutilizan credenciales familiares.
6. **Retención.** Al cerrar una sugerencia se borran monto, comercio y claves de asociación. Se conserva la referencia de transferencias propias cuando hace falta para identificar futuras transferencias. Deshacer restaura datos del aviso original. El inicio de la base depura sugerencias antiguas de Yape y Plin, y descartes BCP pasados siete días desde la operación. Los pendientes BCP históricos se mantienen hasta su revisión. La depuración depende de la ejecución de la app. Los movimientos guardados y las copias manuales tienen vida independiente.
7. **Comprobantes.** Un origen reconocido requiere confirmación antes de crear cuenta o gasto. Se puede modificar la propuesta o salir. El OCR distingue tiempo agotado, error de lectura y resultado incierto. Se limita el tamaño de renderizado del PDF, se retira el nombre del temporal tras abrirlo, se reintenta la limpieza al salir y se depuran temporales propios de más de una hora al arrancar.
8. **Gmail.** El cliente, su pantalla, el trabajador y las dependencias de autorización se compilan en validación. El código de revisión de pendientes históricos sigue disponible. El manifiesto release retira INTERNET. Los servicios externos del sistema, como voz y proveedores de documentos, tienen sus propios permisos.
9. **Diagnóstico y dependencias.** Los registros de widgets ya no imprimen excepciones. Se retiraron trazas del piloto. Los controles locales y de CI comparan permisos, exportaciones y [huellas de dependencias de ejecución](play-runtime.sha256). La referencia se generó desde la caché local. Detecta cambios posteriores, sin acreditar el origen de la primera descarga ni cubrir plugins, herramientas o vulnerabilidades conocidas.

## Preparación de las declaraciones

| Datos | Tratamiento que debe revisar el editor |
|---|---|
| Movimientos, presupuestos y deudas | Persistencia local cifrada. La copia manual puede salir del dispositivo al elegir un destino externo. |
| Notificaciones y comprobantes | Filtrado y reconocimiento locales. Revisar la información derivada y la conservación por tipo de registro. |
| Voz | El servicio de Android puede tratar audio externamente si se acepta. Probar los proveedores admitidos. |
| Diagnóstico | Revisar el comportamiento de [ML Kit](https://developers.google.com/ml-kit/android-data-disclosure) y servicios de Google con el AAB definitivo. No declarar ausencia de recopilación basándose solo en el permiso de Internet. |

No hay envío automático a Play Console. La ficha de seguridad de datos, declaración de funciones financieras, URL pública y decisión sobre la cuenta del editor quedan pendientes.

## Repetición de comprobaciones

Desde la raíz en PowerShell, con JDK y SDK Android configurados.

```powershell
.\gradlew.bat :app:testValidationUnitTest :app:assembleValidation :app:assembleValidationAndroidTest
.\gradlew.bat :app:inventoryPlayRuntime :app:bundleRelease :app:assembleRelease
.\scripts\auditar-manifiesto.ps1
.\scripts\preparar-play.ps1
```

La última orden solo genera `build/play/privacidad.html`. El parámetro opcional `-Firmar` compila y firma localmente con una clave de carga ya existente cuando el responsable haya finalizado el texto. No sube archivos. Verificar el certificado con Play Console antes de una primera entrega. Si cambian las dependencias, revisar la procedencia y diferencias de `app/build/reports/play-runtime.sha256` antes de actualizar la referencia.

## Evidencia de validación local

- Las 127 pruebas unitarias de validación pasaron sin omisiones. También pasaron los 28 casos instrumentados seleccionados en un emulador aislado API 37, x86_64, con páginas de 16 KB y datos simulados.
- Al repetir los casos conservando el historial, la prueba de transferencias reutilizaba identificadores. Ahora genera identificadores nuevos y comprueba que se rechaza una segunda captura del mismo pago. Se comprobaron también el deshacer, el bloqueo de acciones, las copias cifradas, la reversión de una restauración fallida y la revisión de comprobantes de texto, imagen y PDF.
- Compilación de APK y AAB de publicación sin firma. El APK pasó zipalign y la revisión de ocho bibliotecas de 64 bits para páginas de 16 KB. El manifiesto coincidió con los ocho permisos y seis componentes exportados esperados. Coincidieron las 120 huellas de ejecución. El AAB incluye la política. En su DEX no aparecieron los textos buscados de autorización, conexión ni endpoint de Gmail.
- SHA-256 del AAB local de esta ejecución, sin firma, `47D851EA1F096E06993B553E4FF002B294751E6458A806997DC5D1BC9D3FB229`.
- Lint terminó sin errores y con 29 advertencias por variante (release y validation), entre ellas las de SDK objetivo, versiones de dependencias, recursos y estilo. El script de firma rechazó el borrador.

La prueba instrumentada usa la variante de validación. Quedan pendientes la prueba de instalación y actualización con firma definitiva en dispositivo ARM, la comprobación del historial del sistema y de los proveedores de voz y pagos reales, la revisión de avisos de seguridad de terceros y los trámites de Play. El identificador público es provisional. La política no se publicó.

### Repetir los casos seleccionados

Usar únicamente un emulador de pruebas con datos ficticios y ambos APK de validación instalados. Definir el número de serie en `$emulador`.

```powershell
$casos = @(
    'com.grafito.finanzas.PrivacyTest#cleanupPreservesFreshAndUnrelatedFiles'
    'com.grafito.finanzas.PrivacyTest#disabledCaptureRejectsInFlightPayment'
    'com.grafito.finanzas.PrivacyTest#voiceRequiresChoice'
    'com.grafito.finanzas.PrivacyTest#lockedPaymentsHaveNoDetailsOrActions'
    'com.grafito.finanzas.PrivacyTest#discardMinimizesAndPrunes'
    'com.grafito.finanzas.FinanceUiTest#readerRequiresExplicitConsentAndCanBeRevoked'
    'com.grafito.finanzas.FinanceUiTest#lateSummaryUsesPreviousDateAndProtectsLockedAmounts'
    'com.grafito.finanzas.FinanceUiTest#privacyPolicyIsReadableOffline'
    'com.grafito.finanzas.FinanceUiTest#weeklyPrivacyAndDeduplicationPreserveDailyNotice'
    'com.grafito.finanzas.AppLockUiTest#financesAndPaymentReviewsRequireUnlockWhenEnabled'
    'com.grafito.finanzas.WidgetTest#lockClearsVisibilityForAllInstances'
    'com.grafito.finanzas.WidgetTest#budgetStatesAndPrivacyOnSameWidget'
    'com.grafito.finanzas.FinanceIntegrationTest#encryptedRoundTripAndMalformedSnapshotPreserveData'
    'com.grafito.finanzas.FinanceIntegrationTest#persistedDatabaseSurvivesCloseAndReopen'
    'com.grafito.finanzas.FinanceIntegrationTest#failedRestoreRollsBackEntireDatabase'
    'com.grafito.finanzas.BcpReceiptTest#sharedTextCanBeReviewedAsTransferBetweenOwnAccounts'
    'com.grafito.finanzas.BcpReceiptTest#bankImageRequiresConfirmationAndSavesOnlyOnce'
    'com.grafito.finanzas.BcpReceiptTest#yapeLearnsFromEditedExpenseAndForgetsDeletedPayments'
    'com.grafito.finanzas.BcpReceiptTest#sharedSinglePagePdfIsReadLocally'
    'com.grafito.finanzas.BcpReceiptTest#sharedYapeOfOneSolCreatesOneExpense'
    'com.grafito.finanzas.BcpReceiptTest#paymentAlertUsesHighImportanceAndKeepsItsReviewAction'
    'com.grafito.finanzas.BcpMailControlTest#disablingMailCancelsChecksAndPreservesMovements'
    'com.grafito.finanzas.YapePilotTest#quickExpenseSavesOnceAndUndoRestoresBalanceAndAlert'
    'com.grafito.finanzas.YapePilotTest#pairedTransferCanBeUndoneAndCannotConsumeAChangedMatch'
    'com.grafito.finanzas.YapePilotTest#appLockInvalidatesQuickAction'
    'com.grafito.finanzas.YapePilotTest#merchantLearnsAcrossBranchesAndUndoRestoresAlert'
    'com.grafito.finanzas.CalendarTest#reminders'
    'com.grafito.finanzas.ReadableFinanceUiTest#manualVoiceReviewsAllThreeTypesBeforeSaving'
)
adb -s $emulador shell am instrument -w -r -e class ($casos -join ',') com.grafito.finanzas.validation.test/androidx.test.runner.AndroidJUnitRunner
```
