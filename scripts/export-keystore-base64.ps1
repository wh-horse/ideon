<#
.SYNOPSIS
  Exports local Android keystore (used to sign current app-release.apk) to Base64
  for GitHub Actions secret ANDROID_KEYSTORE_BASE64 so OTA updates preserve all user data.
#>
param(
    [string]$KeystorePath = (Join-Path $env:USERPROFILE ".android\debug.keystore")
)

if (-not (Test-Path $KeystorePath)) {
    Write-Error "Keystore not found at: $KeystorePath"
    exit 1
}

$bytes = [System.IO.File]::ReadAllBytes($KeystorePath)
$b64 = [Convert]::ToBase64String($bytes)

try {
    Set-Clipboard -Value $b64
    Write-Host "Copied Base64 keystore ($($bytes.Length) bytes) to clipboard." -ForegroundColor Green
} catch {
    Write-Host $b64
}

Write-Host ""
Write-Host "GitHub Secrets (Repository -> Settings -> Secrets and variables -> Actions):" -ForegroundColor Cyan
Write-Host "  ANDROID_KEYSTORE_BASE64   = <pasted from clipboard>"
Write-Host "  (Optional if using standard debug.keystore; defaults already match:)"
Write-Host "  ANDROID_KEYSTORE_PASSWORD = android"
Write-Host "  ANDROID_KEY_ALIAS         = androiddebugkey"
Write-Host "  ANDROID_KEY_PASSWORD      = android"
