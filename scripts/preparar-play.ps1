[CmdletBinding()]
param([switch]$Firmar)
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    $policy = Get-Content app/src/main/res/raw/privacidad.txt -Encoding UTF8 -Raw
    $draft = $policy -match '(?i)borrador|pendiente de definición'
    $output = New-Item -ItemType Directory -Force -Path 'build/play'
    $header = ($policy.Trim() -split '\r?\n\r?\n')[0]
    $faq = Get-Content app/src/main/res/raw/ayuda.txt -Encoding UTF8 -Raw
        foreach ($page in 'privacidad','soporte') {
        $policy = if ($page -eq 'soporte') { "$header`n`n$faq" } else { $policy }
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
        $robots = if ($draft) { '<meta name="robots" content="noindex,nofollow">' } else { '' }
        $html = Get-Content "$PSScriptRoot/privacidad.template.html" -Raw -Encoding UTF8
        $html = $html.Replace('{{ROBOTS}}', $robots).Replace('{{VERSION}}', $items[0].Title).Replace('{{CONTACTO}}', $items[0].Body)
        $html = $html.Replace('{{INDICE}}', ($links -join [Environment]::NewLine)).Replace('{{TEXTO}}', ($blocks -join [Environment]::NewLine))
        if ($page -eq 'soporte') {
            $html = $html.Replace('Política de privacidad', 'Ayuda y soporte')
            $html = $html.Replace('{{OTRA_PAGINA}}', '<a href="privacidad.html">Política de privacidad</a>')
        } else {
            $html = $html.Replace('{{OTRA_PAGINA}}', '<a href="soporte.html">Ayuda y soporte</a>')
        }
        $html | Set-Content "$output/$page.html" -Encoding UTF8
        Write-Output "Vista web local creada en build/play/$page.html"
    }
    if (!$Firmar) { return }
    & python "$PSScriptRoot/privacidad_play.py"
    if ($LASTEXITCODE) { throw 'Revisar registros de diagnóstico.' }
    & python "$PSScriptRoot/verificar_play.py" --preflight
    if ($LASTEXITCODE) { throw 'Firma detenida. Revisa la identidad, el contacto y la URL aprobada.' }
    foreach ($key in 'FRANCA_PLAY_KEYSTORE','FRANCA_PLAY_ALIAS','FRANCA_PLAY_STORE_PASSWORD','FRANCA_PLAY_KEY_PASSWORD') {
        if (![Environment]::GetEnvironmentVariable($key)) { throw "Falta $key" }
    }
    $store = (Resolve-Path -LiteralPath $env:FRANCA_PLAY_KEYSTORE).Path
    if ($store.StartsWith((Get-Location).Path + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
        throw 'La clave de carga debe mantenerse fuera del repositorio.'
    }
    $cert = & keytool -J-Duser.language=en -list -v -keystore $store -alias $env:FRANCA_PLAY_ALIAS -storepass:env FRANCA_PLAY_STORE_PASSWORD
    if ($LASTEXITCODE -ne 0 -or $cert -match 'CN\s*=\s*Android Debug' -or !($cert -match 'PrivateKeyEntry')) { throw 'Certificado de carga no válido.' }
    $fingerprint = $env:FRANCA_PLAY_UPLOAD_SHA256 -replace ':',''
    if ($fingerprint -notmatch '^[a-fA-F0-9]{64}$' -or !(($cert -replace ':','') -match "SHA256\s+$fingerprint\s*$")) { throw 'La huella SHA-256 no coincide con el certificado aprobado.' }
    if ($IsWindows -or $PSVersionTable.PSEdition -eq 'Desktop') { $wrapper = '.\gradlew.bat' } else { $wrapper = './gradlew' }
    & $wrapper --warning-mode=fail :app:testValidationUnitTest :app:lintRelease :app:lintValidation :app:inventoryPlayRuntime :app:bundleRelease
    if ($LASTEXITCODE) { throw 'No se pudo generar el paquete.' }
    & "$PSScriptRoot/auditar-manifiesto.ps1"
    $aab = "app/build/outputs/bundle/release/app-release.aab"
    & python "$PSScriptRoot/verificar_play.py" --final
    if ($LASTEXITCODE) { throw 'El AAB no pasó las comprobaciones de publicación.' }
    $target = Join-Path $output ("Franca-" + [Guid]::NewGuid().ToString('N') + ".aab")
    $pending = "$target.partial"
    & jarsigner -keystore $store -storepass:env FRANCA_PLAY_STORE_PASSWORD -keypass:env FRANCA_PLAY_KEY_PASSWORD -signedjar $pending $aab $env:FRANCA_PLAY_ALIAS
    if ($LASTEXITCODE) { throw 'Falló la firma.' }
    & jarsigner -verify -keystore $store -storepass:env FRANCA_PLAY_STORE_PASSWORD -strict $pending $env:FRANCA_PLAY_ALIAS
    if ($LASTEXITCODE) { throw 'No se pudo verificar la firma.' }
    & python "$PSScriptRoot/verificar_play.py" --signed $pending
    if ($LASTEXITCODE) { throw 'El contenido cambió durante la firma.' }
    Move-Item -LiteralPath $pending -Destination $target
    Get-FileHash $target
} finally {
    Pop-Location
}
