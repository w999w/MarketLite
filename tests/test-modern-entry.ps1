# Offline JVM contract test. No Gradle, APK signing, running framework or device needed.
# ./tests/test-modern-entry.ps1 -DependencyCache 'E:/AI Project/ChatGPT/MarketLite/.build-cache' -JavaHome 'D:/Environments/Java/jdk-26'
[CmdletBinding()]
param(
    [string]$DependencyCache = $env:MARKETLITE_DEPENDENCY_CACHE,
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$AndroidJar
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).ProviderPath
if (!$DependencyCache) { $DependencyCache = Join-Path $root '.build-cache' }
$cache = (Resolve-Path -LiteralPath $DependencyCache).ProviderPath
$aar = Join-Path $cache 'api-102.0.0.aar'
$apiSHA256 = '423484a6e1807e7a423c4b88fcd8176d104318259d91791877fed88fe91479d0'
if ((Get-FileHash -LiteralPath $aar -Algorithm SHA256).Hash -ne $apiSHA256) { throw 'Unexpected API 102 AAR digest.' }
function JdkTool([string]$name) {
    if ($JavaHome) {
        $exe = if ($env:OS -eq 'Windows_NT') { "$name.exe" } else { $name }
        return (Get-Item -LiteralPath (Join-Path $JavaHome "bin/$exe")).FullName
    }
    return (Get-Command $name -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
}
function Extract-Entry([string]$file, [string]$member, [string]$destination) {
    $zip = [IO.Compression.ZipFile]::OpenRead($file)
    try {
        $entry = $zip.GetEntry($member)
        if ($null -eq $entry) { throw "Missing '$member' in '$file'." }
        [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $destination)
    } finally { $zip.Dispose() }
}
$javac = JdkTool 'javac'
$java = JdkTool 'java'
$scratch = (New-Item -ItemType Directory -Force -Path (Join-Path $root '.build-cache')).FullName
$run = 'modern-entry-test-' + [guid]::NewGuid().ToString('N')
$work = (New-Item -ItemType Directory -Path (Join-Path $scratch $run)).FullName
try {
    $api = Join-Path $work 'classes.jar'
    Extract-Entry $aar 'classes.jar' $api
    if (!$AndroidJar) {
        $AndroidJar = Join-Path $cache 'platform/android-35/android.jar'
        if (!(Test-Path -LiteralPath $AndroidJar -PathType Leaf)) {
            $platformZip = Join-Path $cache 'platform.zip'
            if (!(Test-Path -LiteralPath $platformZip -PathType Leaf)) { throw 'Specify -AndroidJar or provide the SDK 35 platform cache.' }
            if ((Get-FileHash -LiteralPath $platformZip -Algorithm SHA256).Hash -ne '0988cacad01b38a18a47bac14a0695f246bc76c1b06c0eeb8eb0dc825ab0c8e0') { throw 'Unexpected Android SDK 35 platform digest.' }
            $AndroidJar = Join-Path $work 'android.jar'
            Extract-Entry $platformZip 'android-35/android.jar' $AndroidJar
        }
    }
    $sdk = (Resolve-Path -LiteralPath $AndroidJar).ProviderPath
    $out = (New-Item -ItemType Directory -Path (Join-Path $work 'compiled')).FullName
    $sources = @(Get-ChildItem -LiteralPath (Join-Path $root 'app/src/main/java'),(Join-Path $root 'app/src/modern/java') -Recurse -File -Filter '*.java' | Sort-Object FullName | ForEach-Object FullName)
    $sources += Join-Path $PSScriptRoot 'ModernEntryTest.java'
    $sep = [IO.Path]::PathSeparator
    $cp = "$api$sep$sdk"
    & $javac --release 8 -proc:none -encoding UTF-8 -classpath $cp -d $out @sources
    if ($LASTEXITCODE -ne 0) { throw "javac failed ($LASTEXITCODE). The official 102 AAR requires JDK 17+." }
    & $java -classpath "$out$sep$cp" io.github.marketlite.ModernEntryTest
    if ($LASTEXITCODE -ne 0) { throw "ModernEntryTest failed ($LASTEXITCODE)." }
} finally {
    # Remove only the unique scratch directory this invocation created, never a dependency or another build.
    $actual = (Resolve-Path -LiteralPath $work).ProviderPath
    if ($run -notmatch '^modern-entry-test-[a-f0-9]{32}$' -or $actual -cne [IO.Path]::Combine($scratch, $run)) { throw "Unexpected scratch path: $actual" }
    [IO.Directory]::Delete($actual, $true)
}
