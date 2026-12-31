[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidatePattern('^emulator-[0-9]+$')][string]$Serial,
    [Parameter(Mandatory)][string]$AvdTemporal,
    [string]$Adb = 'adb',
    [int]$Puerto = 5037
)
$ErrorActionPreference = 'Stop'
$pkg = 'com.grafito.finanzas.validation'
$runner = "$pkg.test/androidx.test.runner.AndroidJUnitRunner"
function Invoke-FrancaTestDevice {
    & $Adb -P $Puerto -s $Serial @args
    if ($LASTEXITCODE) { throw "Error al comunicarse con $Serial" }
}
function Confirm-FrancaTestDevice {
    $name = (Invoke-FrancaTestDevice emu avd name | Select-Object -First 1).Trim()
    if (!$name -or $name -cne $AvdTemporal) { throw 'El emulador no coincide con el autorizado.' }
    if (!(Invoke-FrancaTestDevice shell pm path $pkg)) { throw 'Falta la variante validation.' }
}
function Test-FrancaStorage($Case, $Phase) {
    $result = Invoke-FrancaTestDevice shell am instrument -w -e class "com.grafito.finanzas.StorageRecoveryTest#$Case" -e storagePhase $Phase $runner
    if (!($result -match '^OK \(1 test\)')) { throw ($result -join [Environment]::NewLine) }
    Write-Output "Correcto $Case $Phase"
}
# Usar solo en un AVD desechable. Sustituye el contenido de la instalación de validación.
Confirm-FrancaTestDevice
Test-FrancaStorage limitedDatabaseRejectsGrowthWithoutLosingBalance quota
$marker = 'files/pending-038'
Invoke-FrancaTestDevice shell run-as $pkg rm -f $marker
Invoke-FrancaTestDevice shell "nohup setsid am instrument -w -e class com.grafito.finanzas.StorageRecoveryTest#interruptedWrite -e storagePhase write $runner >/dev/null 2>&1 </dev/null &"
for ($attempt = 0; $attempt -lt 35; $attempt++) {
    Start-Sleep 1
    if ((Invoke-FrancaTestDevice shell "run-as $pkg cat $marker 2>/dev/null || echo waiting") -eq 'ready') {
        Confirm-FrancaTestDevice
        Invoke-FrancaTestDevice shell am force-stop $pkg
        Test-FrancaStorage interruptedWrite verify
        return
    }
}
throw 'Sin señal de escritura. No se interrumpió el proceso.'
