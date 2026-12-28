[CmdletBinding()]
param([switch]$Firmar)
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    $policy = Get-Content app/src/main/res/raw/privacidad.txt -Encoding UTF8 -Raw
    $draft = $policy.Contains('Borrador pendiente')
    $sections = foreach ($section in ($policy.Trim() -split '\r?\n\r?\n')) {
        $parts = $section -split '\r?\n', 2
        if ($parts.Count -ne 2) { throw 'Cada sección necesita un título y un texto.' }
        '<h2>' + [Net.WebUtility]::HtmlEncode($parts[0]) + '</h2><p>' + [Net.WebUtility]::HtmlEncode($parts[1]) + '</p>'
    }
    $output = New-Item -ItemType Directory -Force -Path 'build/play'
    $html = @'
<!doctype html>
<html lang="es"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Franca · Política de privacidad</title>
<style>body{background:#f6f8fc;color:#15264c;font:1.06rem/1.65 system-ui;margin:auto;max-width:44rem;padding:2rem 1.25rem}h1,h2{line-height:1.2}h2{margin-top:2rem;color:#1744ab;font-size:1.2rem}</style>
<main><h1>Política de privacidad</h1>
'@
    @($html) + $sections + '</main></html>' | Set-Content "$output/privacidad.html" -Encoding UTF8
    Write-Output 'Vista web local creada en build/play/privacidad.html'
    if (!$Firmar) { return }
    if ($draft) { throw 'Firma detenida. Completa el responsable y contacto en privacidad.txt.' }
    foreach ($key in 'FRANCA_PLAY_KEYSTORE','FRANCA_PLAY_ALIAS','FRANCA_PLAY_STORE_PASSWORD','FRANCA_PLAY_KEY_PASSWORD') {
        if (![Environment]::GetEnvironmentVariable($key)) { throw "Falta $key" }
    }
    $store = (Resolve-Path -LiteralPath $env:FRANCA_PLAY_KEYSTORE).Path
    if ($store.StartsWith((Get-Location).Path + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
        throw 'La clave de carga debe mantenerse fuera del repositorio.'
    }
    $cert = & keytool -list -v -keystore $store -alias $env:FRANCA_PLAY_ALIAS -storepass:env FRANCA_PLAY_STORE_PASSWORD
    if ($LASTEXITCODE -ne 0 -or $cert -match 'CN=Android Debug') { throw 'Certificado de carga no válido.' }
    & .\gradlew.bat :app:inventoryPlayRuntime :app:bundleRelease
    if ($LASTEXITCODE) { throw 'No se pudo generar el paquete.' }
    & "$PSScriptRoot/auditar-manifiesto.ps1"
    $aab = "app/build/outputs/bundle/release/app-release.aab"
    $target = Join-Path $output ("Franca-" + [Guid]::NewGuid().ToString('N') + ".aab")
    & jarsigner -keystore $store -storepass:env FRANCA_PLAY_STORE_PASSWORD -keypass:env FRANCA_PLAY_KEY_PASSWORD -signedjar $target $aab $env:FRANCA_PLAY_ALIAS
    if ($LASTEXITCODE) { throw 'Falló la firma.' }
    & jarsigner -verify $target
    if ($LASTEXITCODE) { throw 'No se pudo verificar la firma.' }
    Get-FileHash $target
} finally {
    Pop-Location
}
