<#
  Pushes the Gemma 3n .task model onto a connected Android device into the
  app-private external dir that NavDrishti searches first. No root required.

  Usage:
    .\scripts\setup-model.ps1 -ModelPath "C:\path\to\gemma-3n-E2B-it-int4.task"
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$ModelPath,

    [string]$Package = "com.navdrishti.app"
)

if (-not (Test-Path $ModelPath)) {
    Write-Error "Model file not found: $ModelPath"
    exit 1
}

$adb = (Get-Command adb -ErrorAction SilentlyContinue)
if (-not $adb) {
    Write-Error "adb not found on PATH. Install Android platform-tools first."
    exit 1
}

$devices = (& adb devices) | Select-String -Pattern "device$"
if (-not $devices) {
    Write-Error "No device connected. Enable USB debugging and reconnect."
    exit 1
}

$dest = "/sdcard/Android/data/$Package/files/models"
$name = Split-Path $ModelPath -Leaf

Write-Host "Creating $dest on device..."
& adb shell mkdir -p $dest

Write-Host "Pushing $name (this is large, please wait)..."
& adb push "$ModelPath" "$dest/$name"

Write-Host "Done. Model is at $dest/$name"
Write-Host "Launch NavDrishti — it will find the model automatically."
