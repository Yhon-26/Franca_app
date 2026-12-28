# Franca 0.3.4 (76) · Voz, avisos y widgets

## Compilación local

Se actualizaron Android Gradle Plugin a 9.5.3 y KSP a 2.3.16. El NDK 27.1.12297006 permite procesar las bibliotecas nativas. Se migraron las reglas de Compose a v2, se corrigieron los destinos de RawRes, los iconos direccionales y el acceso al estado de la excepción de Google en validación. La prueba de dos gastos ahora espera la confirmación antes de solicitar una lectura que comparte el mismo bloqueo.

La compilación local con --warning-mode=fail terminó sin avisos de Kotlin ni de obsolescencia de Gradle. Android Lint no informó incidencias en release ni validation. Pasaron 131 pruebas unitarias. El inventario de Play coincidió con 119 artefactos, 8 permisos y 6 componentes exportados. Zipalign y las ocho bibliotecas nativas de 64 bits pasaron la revisión para páginas de 16 KB. El flujo de GitHub Actions quedó actualizado y no se ejecutó en remoto.

## Redmi · API 36

Se instalaron solo com.grafito.finanzas.validation y su APK de pruebas. En la pasada final se aprobaron los 31 casos seleccionados. Los importes, cuentas y beneficiarios de prueba eran ficticios. Tras verificar las huellas se retiraron los dos paquetes. La app personal mantuvo el código 72 y su fecha de actualización.

- **Dictado real.** Con autorización del usuario, la modalidad que permite usar el servicio de Android presentó S/ 15 por almuerzo. La modalidad local inicialmente informó que el idioma no estaba disponible. El dispositivo indicó que tenía es-US instalado. Se prioriza es-PE y, en Android 13 o superior, se admite otra variante de español instalada. No se descargaron modelos. El usuario confirmó el dictado local de S/ 15 para taxi. El concepto llegó como «Gas de en taxi». La corrección posterior del análisis se comprobó con una prueba automatizada de esa transcripción y contraejemplos de gastos de gas. No se repitió el dictado físico después de esa última corrección.
- **Avisos.** Se publicaron avisos simulados y se procesaron los de la propia aplicación con el mismo código que usa el lector. Se revisaron Yape, Plin, alerta BCP, duplicados, acciones, bloqueo y deshacer. No se habilitó el acceso general a notificaciones. Queda fuera de esta prueba la entrega de avisos desde aplicaciones bancarias reales al servicio de Android.
- **Widgets.** Se renderizaron las tres variantes con RemoteViews en el Redmi, visibles y bloqueadas. Se comprobaron tamaños, saldos, presupuesto, estado privado, iconos y acciones configuradas. La prueba resuelve la dirección de lectura del dispositivo para poder dibujar los iconos sin un escritorio anfitrión. No se añadieron widgets al escritorio.
- **Alcance.** La firma y distribución de Play, el contacto de privacidad y la ejecución de toda la suite instrumentada quedan fuera de esta comprobación. El AAB se generó sin firma de distribución.

## Reproducción

Usar únicamente un paquete de validación desechable con datos simulados. Las pruebas reemplazan el contenido de su propia base.

```powershell
.\gradlew.bat --warning-mode=fail :app:assembleValidation :app:assembleValidationAndroidTest :app:testValidationUnitTest :app:inventoryPlayRuntime :app:assembleRelease :app:bundleRelease :app:lintRelease :app:lintValidation
.\scripts\auditar-manifiesto.ps1
$casos = @(
    'com.grafito.finanzas.VoiceCommandDeviceTest'
    'com.grafito.finanzas.WidgetTest'
    'com.grafito.finanzas.PrivacyTest'
    'com.grafito.finanzas.BcpReceiptTest#paymentAlertUsesHighImportanceAndKeepsItsReviewAction'
    'com.grafito.finanzas.ReadableFinanceUiTest#manualVoiceReviewsAllThreeTypesBeforeSaving'
    'com.grafito.finanzas.YapePilotTest#conversationalPlin'
    'com.grafito.finanzas.YapePilotTest#conversationalYape'
    'com.grafito.finanzas.YapePilotTest#conversationalFollowUp'
    'com.grafito.finanzas.YapePilotTest#quickExpenseSavesOnceAndUndoRestoresBalanceAndAlert'
    'com.grafito.finanzas.YapePilotTest#appLockInvalidatesQuickAction'
    'com.grafito.finanzas.YapePilotTest#changedHistoryInvalidatesQuickAction'
    'com.grafito.finanzas.YapePilotTest#quickUndoNeverDeletesAnEditedExpense'
    'com.grafito.finanzas.YapePilotTest#merchantLearnsAcrossBranchesAndUndoRestoresAlert'
    'com.grafito.finanzas.YapePilotTest#restaurantSharesHistoryWithYapeAndRespectsCorrections'
    'com.grafito.finanzas.YapePilotTest#pairedTransferCanBeUndoneAndCannotConsumeAChangedMatch'
    'com.grafito.finanzas.YapePilotTest#sentAlertOpensExpenseReviewAndSavesOnce'
    'com.grafito.finanzas.YapePilotTest#tappingAlertCanSaveAnInternalTransferWithoutChangingTotalBalance'
    'com.grafito.finanzas.LocalSpeechSupportTest'
)
adb -s $dispositivo shell am instrument --user 0 -w -r -e class ($casos -join ',') com.grafito.finanzas.validation.test/androidx.test.runner.AndroidJUnitRunner
```

## Huellas SHA-256

- APK de validación final — 04A220CBB60C6FA17ADB6E10F861374CAA8D1D081DC216F40F4247CF613D11EE
- APK de pruebas — E109076423196800F34086EC7FC99E230B370950E79C505F7023BB2EFAC3705C
- AAB — 1A94607AF07E1CB2B9F9B409C40282A2E9B52572D3D01989F511A6BFC322E8DB
