# Milkis / Saajha Khata - Backend Start Script (PowerShell)
Write-Host "===================================================" -ForegroundColor Cyan
Write-Host "Starting Spring Boot Backend" -ForegroundColor Cyan
Write-Host "===================================================" -ForegroundColor Cyan

# Setup adb reverse if phone is connected
try {
    & "C:\Users\NINAD\AppData\Local\Android\Sdk\platform-tools\adb.exe" reverse tcp:8080 tcp:8080 2>$null
    Write-Host "[OK] ADB port 8080 forwarded to connected Android device." -ForegroundColor Green
} catch {
    Write-Host "[INFO] ADB device check completed." -ForegroundColor Yellow
}

Set-Location "$PSScriptRoot\backend"
.\gradlew.bat bootRun
