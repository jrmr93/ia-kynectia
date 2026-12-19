$ErrorActionPreference = "Stop"

$avdName = "Pixel_8a"
$packageName = "com.kynectia.app"
$mainActivity = "com.kynectia.app/.MainActivity"
$apkPath = "app\build\outputs\apk\debug\app-debug.apk"

function Find-AvdSerial([string]$targetAvd) {
    $devices = adb devices | Select-String -Pattern "^(emulator-\d+)\s+device"
    foreach ($match in $devices) {
        $serial = $match.Matches[0].Groups[1].Value
        $out = @((adb -s $serial emu avd name 2>$null) -split "`r?`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ -ne "" -and $_ -ne "OK" })
        if ($out.Count -gt 0 -and $out[0] -eq $targetAvd) {
            return $serial
        }
    }
    return $null
}

$serial = Find-AvdSerial $avdName

if (-not $serial) {
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { "$env:LOCALAPPDATA\Android\Sdk" }
    $emulatorExe = Join-Path $sdk "emulator\emulator.exe"
    if (-not (Test-Path $emulatorExe)) {
        Write-Error "No se encontró emulator.exe en $emulatorExe"
        exit 1
    }

    Write-Host "[INFO] Iniciando emulador $avdName..." -ForegroundColor Cyan
    Start-Process -FilePath $emulatorExe -ArgumentList "-avd", $avdName

    Write-Host "[INFO] Esperando a que el emulador $avdName aparezca en ADB..." -ForegroundColor Yellow
    $timeout = (Get-Date).AddSeconds(120)
    while (-not $serial -and (Get-Date) -lt $timeout) {
        Start-Sleep -Seconds 2
        $serial = Find-AvdSerial $avdName
    }

    if (-not $serial) {
        Write-Error "Tiempo de espera agotado: el emulador $avdName no se conecto a ADB."
        exit 1
    }

    Write-Host "[INFO] Esperando arranque completo de Android en $serial..." -ForegroundColor Yellow
    adb -s $serial wait-for-device | Out-Null
    while (((adb -s $serial shell getprop sys.boot_completed 2>$null) | Out-String).Trim() -ne "1") {
        Start-Sleep -Seconds 2
    }
    Write-Host "[OK] Emulador $avdName ($serial) listo." -ForegroundColor Green
} else {
    Write-Host "[OK] Emulador $avdName detectado en ejecucion ($serial)." -ForegroundColor Green
}

Push-Location $PSScriptRoot
try {
    Write-Host "[1/3] Compilando APK Debug de Android Mobile..." -ForegroundColor Cyan
    .\gradlew.bat assembleDebug
    if ($LASTEXITCODE -ne 0) {
        Write-Error "Error al compilar la aplicacion Android Mobile."
        exit $LASTEXITCODE
    }

    Write-Host "[2/3] Instalando APK en $avdName ($serial)..." -ForegroundColor Cyan
    adb -s $serial install -r $apkPath
    if ($LASTEXITCODE -ne 0) {
        Write-Error "Error al instalar el APK en $serial."
        exit $LASTEXITCODE
    }

    Write-Host "[3/3] Abriendo Kynectia Mobile en $avdName ($serial)..." -ForegroundColor Green
    adb -s $serial shell am start -n $mainActivity
} finally {
    Pop-Location
}
