# Build (and optionally test) without Maven/Gradle: only a JDK 21+ on PATH is required.
#   powershell -ExecutionPolicy Bypass -File build.ps1          compile + jar -> build\ips.jar
#   powershell -ExecutionPolicy Bypass -File build.ps1 test     compile + jar + run unit tests
param([string]$Target = "")
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

function Invoke-Checked {
    param([string]$Exe, [string[]]$ArgList)
    & $Exe @ArgList
    if ($LASTEXITCODE -ne 0) { throw "$Exe failed with exit code $LASTEXITCODE" }
}

function Write-SourceList {
    param([string]$Dir, [string]$Out)
    $files = Get-ChildItem -Path $Dir -Recurse -Filter *.java | ForEach-Object { $_.FullName.Replace('\', '/') }
    # javac argument files must not start with a BOM
    [System.IO.File]::WriteAllLines((Join-Path $PSScriptRoot $Out), [string[]]$files, (New-Object System.Text.UTF8Encoding $false))
}

foreach ($d in "build/classes", "build/test-classes") {
    if (Test-Path $d) { Remove-Item -Recurse -Force $d }
    New-Item -ItemType Directory -Force $d | Out-Null
}

Write-SourceList "src/main/java" "build/main-sources.txt"
Invoke-Checked "javac" @("--release", "21", "-encoding", "UTF-8", "-Xlint:all,-serial", "-d", "build/classes", "@build/main-sources.txt")
Copy-Item -Recurse -Force "src/main/resources/*" "build/classes/"
[System.IO.File]::WriteAllText((Join-Path $PSScriptRoot "build/manifest.txt"), "Main-Class: ips.cli.Main`n", (New-Object System.Text.UTF8Encoding $false))
Invoke-Checked "jar" @("--create", "--file", "build/ips.jar", "--manifest", "build/manifest.txt", "-C", "build/classes", ".")
Write-Output "built build/ips.jar"

if ($Target -eq "test") {
    Write-SourceList "src/test/java" "build/test-sources.txt"
    Invoke-Checked "javac" @("--release", "21", "-encoding", "UTF-8", "-cp", "build/classes", "-d", "build/test-classes", "@build/test-sources.txt")
    Invoke-Checked "java" @("-cp", "build/classes;build/test-classes", "ips.testing.TestRunner", "build/test-classes")
}
