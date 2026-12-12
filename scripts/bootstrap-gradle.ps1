$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
if ((Test-Path 'gradle/wrapper/gradle-wrapper.jar') -and (Test-Path 'gradlew.bat')) { Write-Host 'Wrapper already exists'; exit 0 }
$work = Join-Path ([System.IO.Path]::GetTempPath()) ([Guid]::NewGuid().ToString())
New-Item -ItemType Directory -Path $work | Out-Null
try {
    Set-Content -Path (Join-Path $work 'settings.gradle') -Value 'rootProject.name = "wrapper-bootstrap"'
    $zip = Join-Path $work 'gradle.zip'
    Invoke-WebRequest 'https://services.gradle.org/distributions/gradle-8.9-bin.zip' -OutFile $zip
    $expected = (Invoke-RestMethod 'https://services.gradle.org/distributions/gradle-8.9-bin.zip.sha256').ToString().Trim()
    if ((Get-FileHash $zip -Algorithm SHA256).Hash -ne $expected) { throw 'Gradle checksum mismatch' }
    Expand-Archive $zip -DestinationPath $work
    & (Join-Path $work 'gradle-8.9/bin/gradle.bat') -p $work wrapper --gradle-version 8.9 --distribution-type bin
    if ($LASTEXITCODE -ne 0) { throw 'Wrapper generation failed' }
    New-Item -ItemType Directory -Force 'gradle/wrapper' | Out-Null
    Copy-Item (Join-Path $work 'gradlew') .
    Copy-Item (Join-Path $work 'gradlew.bat') .
    Copy-Item (Join-Path $work 'gradle/wrapper/*') 'gradle/wrapper/'
    Write-Host 'Wrapper generated. Run .\gradlew.bat assembleDebug testDebugUnitTest'
} finally { Remove-Item -Recurse -Force $work }
