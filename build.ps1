# Builds dist\kernox.jar without Gradle (needs only a JDK 17+).
$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
$montoyaVersion = "2025.5"
$lib = Join-Path $root "libs\montoya-api-$montoyaVersion.jar"

if (-not (Test-Path $lib)) {
    New-Item -ItemType Directory -Force (Join-Path $root "libs") | Out-Null
    $url = "https://repo1.maven.org/maven2/net/portswigger/burp/extensions/montoya-api/$montoyaVersion/montoya-api-$montoyaVersion.jar"
    Write-Host "Downloading $url"
    Invoke-WebRequest -UseBasicParsing -OutFile $lib $url
}

function Find-JdkTool($name) {
    if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\$name.exe")) { return "$env:JAVA_HOME\bin\$name.exe" }
    $cmd = Get-Command $name -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $jdk = Get-ChildItem "C:\Program Files\Java", "C:\Program Files\Eclipse Adoptium", "C:\Program Files\Microsoft" -Directory -ErrorAction SilentlyContinue |
        Where-Object { Test-Path "$($_.FullName)\bin\$name.exe" } | Sort-Object Name -Descending | Select-Object -First 1
    if ($jdk) { return "$($jdk.FullName)\bin\$name.exe" }
    throw "Could not find $name.exe - install a JDK 17+ or set JAVA_HOME"
}

$javac = Find-JdkTool "javac"
$jar = Find-JdkTool "jar"

$build = Join-Path $root "build\classes"
if (Test-Path $build) { Remove-Item -Recurse -Force $build }
New-Item -ItemType Directory -Force $build | Out-Null

$sources = Get-ChildItem -Recurse (Join-Path $root "src\main\java") -Filter *.java | ForEach-Object { $_.FullName }
& $javac --release 17 -encoding UTF-8 -Xlint:-options -cp $lib -d $build @sources
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Copy-Item -Recurse -Force (Join-Path $root "src\main\resources\*") $build

$dist = Join-Path $root "dist"
New-Item -ItemType Directory -Force $dist | Out-Null
$out = Join-Path $dist "kernox.jar"
if (Test-Path $out) { Remove-Item -Force $out }
& $jar --create --file $out -C $build .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }
Write-Host "Built $out"
