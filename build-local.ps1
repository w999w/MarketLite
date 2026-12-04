# Windows, JDK 17+, no Gradle required. The supplied cache is always read-only.
# .\build-local.ps1 -DependencyCache 'E:\AI Project\ChatGPT\MarketLite\.build-cache' -Offline
[CmdletBinding()]
param(
    [ValidateNotNullOrEmpty()][string]$DependencyCache = $(if ($env:MARKETLITE_DEPENDENCY_CACHE) { $env:MARKETLITE_DEPENDENCY_CACHE } else { Join-Path $PSScriptRoot '.build-cache' }),
    [string]$JavaHome = $env:JAVA_HOME,
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$root = $PSScriptRoot
$src = Join-Path $root 'app/src/main'
$cache = (Resolve-Path -LiteralPath $DependencyCache).ProviderPath
$key = Join-Path $cache 'test-signing.jks'
if (!(Test-Path -LiteralPath $key -PathType Leaf)) { throw "Original signing keystore missing: $key. Will not create a new signing identity." }
if (Test-Path -LiteralPath (Join-Path $src 'assets/xposed_init')) { throw 'Remove the obsolete assets/xposed_init before building an API 102 APK.' }

# Parse only literal fields; fail on a changed DSL rather than publish a stale version.
$dsl = [IO.File]::ReadAllText((Join-Path $root 'app/build.gradle'))
function Get-Literal([string]$name) {
    $pattern = '(?m)^\s*' + [regex]::Escape($name) + "\s+(?:'([^']+)'|([0-9]+))\s*$"
    $m = [regex]::Matches($dsl, $pattern)
    if ($m.Count -ne 1) { throw "Expected one literal '$name' in app/build.gradle." }
    return ($m[0].Groups[1].Value + $m[0].Groups[2].Value)
}
$appId = Get-Literal 'applicationId'
$versionName = Get-Literal 'versionName'
$versionCode = Get-Literal 'versionCode'
$minApi = Get-Literal 'minSdk'
$targetApi = Get-Literal 'targetSdk'
$apiHash = Get-Literal 'def apiSha256 ='
$signerHash = Get-Literal 'def expectedSigner ='
if ((Get-Literal 'compileSdk') -ne '35' -or (Get-Literal 'buildToolsVersion') -ne '35.0.0') { throw 'Update the pinned Google SDK archives to match Gradle.' }

function JdkTool([string]$tool) {
    if ($JavaHome) { return (Get-Item -LiteralPath (Join-Path $JavaHome "bin/$tool.exe")).FullName }
    return (Get-Command "$tool.exe" -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
}
function Invoke-Checked([string]$program, [string[]]$arguments) {
    & $program @arguments
    if ($LASTEXITCODE -ne 0) { throw "$program exited with $LASTEXITCODE." }
}
$javac = JdkTool 'javac'
$java = JdkTool 'java'
function Invoke-ToFile([string]$outputPath,[string]$program,[string[]]$arguments) {
    Invoke-Checked $java (@('--source','17',"$root/tools/BuildToolOutput.java",$outputPath,$program) + $arguments)
}

# Use SHA-256-pinned vendor archives, not the first executable found in an
# arbitrarily extracted SDK. A missing archive may be fetched only into this run's
# private work directory. In offline mode nothing is downloaded.
function Get-VerifiedArchive([string]$name, [string]$url, [string]$hash) {
    $file = Join-Path $cache $name
    if (!(Test-Path -LiteralPath $file -PathType Leaf)) {
        if ($Offline) { throw "Offline cache is missing $name ($url, SHA-256 $hash)." }
        $file = Join-Path $work $name
        Write-Host "Downloading $url"
        Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $file -TimeoutSec 180
    }
    $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath $file).Hash
    if ($actual -ne $hash) { throw "SHA-256 mismatch for $name. Expected $hash; got $actual. Refusing to execute or package it." }
    return $file
}
function Expand-Members([string]$archive, [string[]]$members, [string]$destination) {
    $zip = [IO.Compression.ZipFile]::OpenRead($archive)
    try {
        foreach ($name in $members) {
            $entry = $zip.GetEntry($name)
            if ($null -eq $entry) { throw "Missing entry '$name' in $archive" }
            $outFile = Join-Path $destination ([IO.Path]::GetFileName($name))
            [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $outFile)
        }
    } finally { $zip.Dispose() }
}
function Add-ApkMember($zip, [string]$file, [string]$name) {
    if ($null -ne $zip.GetEntry($name)) { throw "Duplicate APK member: $name" }
    $entry = $zip.CreateEntry($name, [IO.Compression.CompressionLevel]::NoCompression)
    $entry.LastWriteTime = [DateTimeOffset]::new(1980, 1, 1, 0, 0, 0, [TimeSpan]::Zero)
    $reader = [IO.File]::OpenRead($file)
    try { $writer = $entry.Open(); try { $reader.CopyTo($writer) } finally { $writer.Dispose() } }
    finally { $reader.Dispose() }
}

$scratch = (New-Item -ItemType Directory -Force -Path (Join-Path $root '.build-cache')).FullName
$lock = [IO.File]::Open((Join-Path $scratch 'build-local.lock'), 'OpenOrCreate', 'ReadWrite', 'None')
$run = 'api102-' + [guid]::NewGuid().ToString('N')
$work = Join-Path $scratch $run
try {
    [void](New-Item -ItemType Directory -Path $work)
    Invoke-ToFile "$work/jdk-version.txt" $javac @('-version')
    $jdk=[IO.File]::ReadAllText("$work/jdk-version.txt").Trim()
    if ($jdk -notmatch 'javac\s+(\d+)' -or [int]$Matches[1] -lt 17) { throw 'The API 102 classes require JDK 17 or later. Set -JavaHome or JAVA_HOME.' }
    foreach ($dir in 'sdk','api','classes','dex') { [void](New-Item -ItemType Directory -Path (Join-Path $work $dir)) }
    $platformZip = Get-VerifiedArchive 'platform.zip' 'https://dl.google.com/android/repository/platform-35_r02.zip' '0988cacad01b38a18a47bac14a0695f246bc76c1b06c0eeb8eb0dc825ab0c8e0'
    $toolsZip = Get-VerifiedArchive 'tools.zip' 'https://dl.google.com/android/repository/build-tools_r35_windows.zip' '5753c679a1b90bcf6fbc9945a2ce39dfb9e74f1df0831a1e1866ae5b594326f0'
    $aar = Get-VerifiedArchive 'api-102.0.0.aar' 'https://repo.maven.apache.org/maven2/io/github/libxposed/api/102.0.0/api-102.0.0.aar' $apiHash
    $sdk = Join-Path $work 'sdk'
    Expand-Members $platformZip @('android-35/android.jar') $sdk
    Expand-Members $toolsZip @('android-15/aapt2.exe','android-15/zipalign.exe','android-15/dexdump.exe','android-15/libwinpthread-1.dll','android-15/lib/d8.jar','android-15/lib/apksigner.jar') $sdk
    Expand-Members $aar @('classes.jar') (Join-Path $work 'api')
    $platform = Join-Path $sdk 'android.jar'
    $apiJar = Join-Path $work 'api/classes.jar'
    $sources = @(Get-ChildItem -LiteralPath (Join-Path $src 'java'),(Join-Path $root 'app/src/modern/java') -Recurse -File -Filter '*.java' | Sort-Object FullName | ForEach-Object FullName)
    Invoke-Checked $javac (@('--release','8','-encoding','UTF-8','-proc:none','-classpath',"$platform;$apiJar",'-d',"$work/classes") + $sources)
    [IO.Compression.ZipFile]::CreateFromDirectory("$work/classes", "$work/program.jar")
    # Only our own freshly compiled classes are program input. classes.jar stays on --classpath.
    Invoke-Checked $java @('-cp',"$sdk/d8.jar",'com.android.tools.r8.D8','--release','--min-api',$minApi,'--lib',$platform,'--classpath',$apiJar,'--output',"$work/dex","$work/program.jar")
    $dexFiles = @(Get-ChildItem -LiteralPath "$work/dex" -File -Filter 'classes*.dex' | Sort-Object Name)
    $classes = New-Object 'System.Collections.Generic.List[string]'
    foreach ($dex in $dexFiles) {
        $classDump=Join-Path $work ($dex.Name+'.txt')
        Invoke-ToFile $classDump "$sdk/dexdump.exe" @($dex.FullName)
        foreach($line in [IO.File]::ReadLines($classDump)) {
            if ($line -match "^\s*Class descriptor\s*:\s*'([^']+)'") { $classes.Add($Matches[1]) }
        }
    }
    if ($classes -cnotcontains 'Lio/github/marketlite/ModernModule;' -or ($classes -cmatch '^L(de/robv/android/xposed/|io/github/libxposed/|io/github/marketlite/LegacyModule[;$])')) { throw 'Invalid APK DEX: missing modern entry or bundled legacy/framework classes.' }

    $manifest = New-Object System.Xml.XmlDocument
    $manifest.Load((Join-Path $src 'AndroidManifest.xml'))
    $manifest.DocumentElement.SetAttribute('package', $appId) # AGP normally supplies this attribute.
    $manifest.Save("$work/AndroidManifest.xml")
    $aapt = Join-Path $sdk 'aapt2.exe'
    Invoke-Checked $aapt @('compile','--dir',"$src/res",'-o',"$work/resources.zip")
    $link = @('link','-o',"$work/unsigned.apk",'-I',$platform,'--manifest',"$work/AndroidManifest.xml",'--min-sdk-version',$minApi,'--target-sdk-version',$targetApi,'--version-code',$versionCode,'--version-name',$versionName)
    if (Test-Path -LiteralPath "$src/assets" -PathType Container) { $link += @('-A',"$src/assets") }
    Invoke-Checked $aapt ($link + "$work/resources.zip")
    $resources = Join-Path $src 'resources'
    $zip = [IO.Compression.ZipFile]::Open("$work/unsigned.apk", 'Update')
    try {
        foreach ($dex in $dexFiles) { Add-ApkMember $zip $dex.FullName $dex.Name }
        foreach ($file in (Get-ChildItem -LiteralPath $resources -Recurse -File | Sort-Object FullName)) {
            $name = $file.FullName.Substring($resources.Length + 1).Replace('\','/')
            Add-ApkMember $zip $file.FullName $name
        }
        $prefix = 'META-INF/xposed/'
        $xposed = @($zip.Entries | Where-Object { $_.FullName.StartsWith($prefix) })
        if ($xposed.Count -ne 3 -or $null -ne $zip.GetEntry('assets/xposed_init')) { throw 'Invalid API 102 metadata set.' }
        foreach ($name in 'java_init.list','module.prop','scope.list') { if ($null -eq $zip.GetEntry($prefix + $name)) { throw "Missing API 102 metadata: $name" } }
    } finally { $zip.Dispose() }
    Invoke-Checked "$sdk/zipalign.exe" @('-f','4',"$work/unsigned.apk","$work/aligned.apk")
    $signed = Join-Path $work 'signed.apk'
    $password = if ($env:MARKETLITE_STORE_PASSWORD) { 'env:MARKETLITE_STORE_PASSWORD' } else { 'pass:android' }
    Invoke-Checked $java @('-jar',"$sdk/apksigner.jar",'sign','--ks',$key,'--ks-key-alias','marketlite-test','--ks-pass',$password,'--key-pass',$password,'--v4-signing-enabled','false','--out',$signed,"$work/aligned.apk")
    Invoke-ToFile "$work/signer.txt" $java @('-jar',"$sdk/apksigner.jar",'verify','--verbose','--print-certs',$signed)
    $verify=[IO.File]::ReadAllLines("$work/signer.txt")
    $identities = @($verify | Where-Object { $_ -match '^Signer #\d+ certificate SHA-256 digest:' })
    if ($identities.Count -ne 1 -or $identities[0] -ine "Signer #1 certificate SHA-256 digest: $signerHash") { throw 'Release signer does not match the historical MarketLite certificate.' }
    Invoke-Checked "$sdk/zipalign.exe" @('-c','4',$signed)
    $out = (New-Item -ItemType Directory -Force -Path (Join-Path $root 'dist')).FullName
    $apk = Join-Path $out "MarketLite-$versionName.apk"
    [IO.File]::Copy($signed, $apk, $true)
    Write-Host "Verified API 102; $appId $versionName ($versionCode); signer SHA-256 $signerHash"
    Get-FileHash -Algorithm SHA256 -LiteralPath $apk
} finally {
    try {
        # Delete only the per-invocation directory this process created, never an input/cache or sibling build.
        if (Test-Path -LiteralPath $work) {
            $expected = [IO.Path]::Combine($scratch, $run)
            $actual = (Resolve-Path -LiteralPath $work).ProviderPath
            if ($run -notmatch '^api102-[0-9a-f]{32}$' -or $actual -cne $expected) { throw "Unexpected work path: $actual" }
            [IO.Directory]::Delete($actual, $true)
        }
    } finally { $lock.Dispose() }
}
