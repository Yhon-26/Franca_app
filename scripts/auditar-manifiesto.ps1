# Ejecutar tras :app:bundleRelease sin sufijos. No instala ni firma la aplicación.
$ErrorActionPreference = 'Stop'
$root = Join-Path $PSScriptRoot '..'
$files = @(Get-ChildItem (Join-Path $root 'app/build/intermediates/merged_manifests/release') -Recurse -Filter AndroidManifest.xml)
if ($files.Count -ne 1) { throw 'Genera primero un único manifiesto release.' }
$manifest = ([xml](Get-Content $files[0].FullName -Raw)).manifest
$app = $manifest.application
$pkg = $manifest.package
$gradle = Get-Content (Join-Path $root 'app/build.gradle.kts') -Raw
if ($pkg -ne 'com.grafito.finanzas' -or
    $gradle -notmatch 'val baseVersion = "([^"]+)"' -or $manifest.versionName -ne $Matches[1] -or
    $gradle -notmatch 'versionCode = (\d+)' -or $manifest.versionCode -ne $Matches[1]) {
    throw 'Paquete o versión distintos de la referencia de auditoría. Comprueba la variante y recompila.'
}
Write-Output "$pkg $($manifest.versionName) ($($manifest.versionCode))"
if ($app.allowBackup -ne 'false' -or $app.usesCleartextTraffic -ne 'false' -or
    $app.debuggable -eq 'true' -or $app.dataExtractionRules -ne '@xml/data_extraction_rules') {
    throw 'Revisar depuración, copias de seguridad o tráfico sin cifrar.'
}
$permissions = @('INTERNET','USE_BIOMETRIC','POST_NOTIFICATIONS','RECORD_AUDIO','WAKE_LOCK',
    'ACCESS_NETWORK_STATE','RECEIVE_BOOT_COMPLETED','FOREGROUND_SERVICE') | ForEach-Object { "android.permission.$_" }
$permissions += "$pkg.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
$actual = @($manifest.SelectNodes('*[starts-with(local-name(),"uses-permission")]') | ForEach-Object { $_.name })
$exports = @(
    "$pkg.MainActivity|"
    "$pkg.notifications.FrancaToneProvider|"
    "$pkg.receipts.BcpReceiptActivity|"
    'com.google.android.gms.auth.api.signin.RevocationBoundService|com.google.android.gms.auth.api.signin.permission.REVOCATION_NOTIFICATION'
    'androidx.work.impl.background.systemjob.SystemJobService|android.permission.BIND_JOB_SERVICE'
    'androidx.work.impl.diagnostics.DiagnosticsReceiver|android.permission.DUMP'
    'androidx.profileinstaller.ProfileInstallReceiver|android.permission.DUMP'
)
$published = @($app.ChildNodes | Where-Object exported -eq 'true' | ForEach-Object { "$($_.name)|$($_.permission)" })
$changes = @(Compare-Object $permissions $actual -CaseSensitive)
$changes += @(Compare-Object $exports $published -CaseSensitive)
if ($changes.Count) {
    $changes | Format-Table | Out-Host
    throw 'Revisar los cambios antes de actualizar la referencia de permisos y componentes.'
}
Write-Output "Sin diferencias respecto al inventario de $($actual.Count) permisos y $($published.Count) componentes exportados."
