param([string]$Tasks = 'assembleDebug')
Set-Location (Split-Path -Parent $PSScriptRoot)
.\gradlew.bat --no-daemon --stacktrace $Tasks.Split(' ') *> build.log
