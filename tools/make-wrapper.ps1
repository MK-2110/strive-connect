# One-time: generate the Gradle 8.9 wrapper using an already-cached Gradle distribution.
$ErrorActionPreference = 'Stop'
$proj = Split-Path -Parent $PSScriptRoot
$g = Get-ChildItem "$env:USERPROFILE\.gradle\wrapper\dists\gradle-9.1.0-all\*\gradle-9.1.0\bin\gradle.bat" | Select-Object -First 1
$tmp = Join-Path $env:TEMP 'wrapgen'
New-Item -ItemType Directory -Force $tmp | Out-Null
Set-Content "$tmp\settings.gradle" ''
Push-Location $tmp
& $g.FullName wrapper --gradle-version 8.9 --distribution-type bin --no-daemon
Pop-Location
Copy-Item "$tmp\gradle" $proj -Recurse -Force
Copy-Item "$tmp\gradlew", "$tmp\gradlew.bat" $proj -Force
Write-Host "Wrapper created in $proj"
