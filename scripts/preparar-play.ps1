[CmdletBinding()]
param([switch]$Firmar)
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    $policy = Get-Content app/src/main/res/raw/privacidad.txt -Encoding UTF8 -Raw
    $draft = $policy.Contains('Borrador pendiente')
    $sections = @($policy.Trim() -split '\r?\n\r?\n')
    $items = for ($i = 0; $i -lt $sections.Count; $i++) {
        $parts = $sections[$i] -split '\r?\n', 2
        if ($parts.Count -ne 2) { throw 'Cada sección necesita un título y un texto.' }
        [pscustomobject]@{
            Title = [Net.WebUtility]::HtmlEncode($parts[0])
            Body = [Net.WebUtility]::HtmlEncode($parts[1])
            Anchor = "parte-$i"
        }
    }
    $links = foreach ($item in $items | Select-Object -Skip 1) {
        '<li><a href="#' + $item.Anchor + '">' + $item.Title + '</a></li>'
    }
    $blocks = foreach ($item in $items | Select-Object -Skip 1) {
        '<section id="' + $item.Anchor + '"><h2>' + $item.Title + '</h2><p>' + $item.Body + '</p></section>'
    }
    $output = New-Item -ItemType Directory -Force -Path 'build/play'
    $robots = if ($draft) { '<meta name="robots" content="noindex,nofollow">' } else { '' }
    $html = Get-Content "$PSScriptRoot/privacidad.template.html" -Raw -Encoding UTF8
    $html = $html.Replace('{{ROBOTS}}', $robots).Replace('{{VERSION}}', $items[0].Title).Replace('{{CONTACTO}}', $items[0].Body)
    $html = $html.Replace('{{INDICE}}', ($links -join [Environment]::NewLine)).Replace('{{TEXTO}}', ($blocks -join [Environment]::NewLine))
    $html | Set-Content "$output/privacidad.html" -Encoding UTF8
    Write-Output 'Vista web local creada en build/play/privacidad.html'
    if (!$Firmar) { return }
    if ($draft -or $sections[0] -notmatch '[\w.+-]+@[\w.-]+\.[a-zA-Z]{2,}') { throw 'Firma detenida. Completa el responsable y contacto en privacidad.txt.' }
    foreach ($key in 'FRANCA_PLAY_KEYSTORE','FRANCA_PLAY_ALIAS','FRANCA_PLAY_STORE_PASSWORD','FRANCA_PLAY_KEY_PASSWORD') {
        if (![Environment]::GetEnvironmentVariable($key)) { throw "Falta $key" }
    }
    $store = (Resolve-Path -LiteralPath $env:FRANCA_PLAY_KEYSTORE).Path
    if ($store.StartsWith((Get-Location).Path + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
        throw 'La clave de carga debe mantenerse fuera del repositorio.'
    }
    $cert = & keytool -list -v -keystore $store -alias $env:FRANCA_PLAY_ALIAS -storepass:env FRANCA_PLAY_STORE_PASSWORD
    if ($LASTEXITCODE -ne 0 -or $cert -match 'CN=Android Debug') { throw 'Certificado de carga no válido.' }
    & .\gradlew.bat --warning-mode=fail :app:testValidationUnitTest :app:lintRelease :app:inventoryPlayRuntime :app:bundleRelease
    if ($LASTEXITCODE) { throw 'No se pudo generar el paquete.' }
    & "$PSScriptRoot/auditar-manifiesto.ps1"
    $aab = "app/build/outputs/bundle/release/app-release.aab"
    & python "$PSScriptRoot/verificar_play.py" --final
    if ($LASTEXITCODE) { throw 'El AAB no pasó las comprobaciones de publicación.' }
    $target = Join-Path $output ("Franca-" + [Guid]::NewGuid().ToString('N') + ".aab")
    & jarsigner -keystore $store -storepass:env FRANCA_PLAY_STORE_PASSWORD -keypass:env FRANCA_PLAY_KEY_PASSWORD -signedjar $target $aab $env:FRANCA_PLAY_ALIAS
    if ($LASTEXITCODE) { throw 'Falló la firma.' }
    & jarsigner -verify $target
    if ($LASTEXITCODE) { throw 'No se pudo verificar la firma.' }
    Get-FileHash $target
} finally {
    Pop-Location
}
