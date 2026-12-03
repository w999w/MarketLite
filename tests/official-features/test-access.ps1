[CmdletBinding()]
param([Parameter(Mandatory=$true)][string]$AndroidJar)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$classes = Join-Path $root '.build-cache/official-features/classes'
$null = New-Item -ItemType Directory -Force -Path $classes
$android = (Resolve-Path -LiteralPath $AndroidJar).Path
$src = Join-Path $root 'app/src/main/java/io/github/marketlite'
& javac --release 8 -Xlint:-options -encoding UTF-8 -cp $android -d $classes "$src/KnownMarketBuild.java" "$src/MarketVersion.java" "$src/NativeFeatureAccess.java" "$root/tests/NativeFeatureAccessTest.java"
if ($LASTEXITCODE) { throw 'NativeFeatureAccess test compilation failed.' }
& java -cp "$classes;$android" io.github.marketlite.NativeFeatureAccessTest
if ($LASTEXITCODE) { throw 'NativeFeatureAccess tests failed.' }
