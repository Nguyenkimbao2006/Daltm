$ErrorActionPreference = "Stop"

Set-Location $PSScriptRoot
$jarPath = Join-Path $PSScriptRoot "server\target\library-server.jar"
$sourceRoots = @(
    "common\src\main\java",
    "server\src\main\java",
    "client\src\main\java"
)
$buildFiles = @("pom.xml", "common\pom.xml", "server\pom.xml", "client\pom.xml")
$needsBuild = -not (Test-Path $jarPath)

if (-not $needsBuild) {
    $jarTimestamp = (Get-Item $jarPath).LastWriteTimeUtc
    foreach ($file in $buildFiles) {
        if ((Get-Item $file).LastWriteTimeUtc -gt $jarTimestamp) {
            $needsBuild = $true
            break
        }
    }
    if (-not $needsBuild) {
        foreach ($root in $sourceRoots) {
            $newerSource = Get-ChildItem -Path $root -Recurse -File |
                Where-Object { $_.LastWriteTimeUtc -gt $jarTimestamp } |
                Select-Object -First 1
            if ($newerSource) {
                $needsBuild = $true
                break
            }
        }
    }
}

if ($needsBuild) {
    Write-Host "Building executable JARs..." -ForegroundColor Cyan
    mvn -q package -DskipTests
    if ($LASTEXITCODE -ne 0) {
        throw "Maven build failed with exit code $LASTEXITCODE. Close running library apps and retry."
    }
} else {
    Write-Host "Server JAR is up to date." -ForegroundColor DarkGray
}

Write-Host "Starting Online Library TCP Server..." -ForegroundColor Green
java -jar "server\target\library-server.jar"
