$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
& (Join-Path $root 'tests/EntryPointsTest.ps1') -ProjectRoot $root
$out = Join-Path $root '.build-cache\test-classes'
$java = 'D:\Environments\Java\jdk-26\bin'
New-Item -ItemType Directory -Force -Path $out | Out-Null
$src=Join-Path $root 'app/src/main/java/io/github/marketlite'
$names=@('SettingsPolicy','ReleaseVersion','KnownMarketBuild','CompatibleLayout','SettingsDefaults','ThemeColors','HookRuntime','ViewAccess','ActivationReceipt','PreferenceShape','AdaptiveLayout','DisplayRoles','FrameworkLabel','OfficialSyncState','ExtraShape','StoreLocation')
$sources=foreach($name in $names){Join-Path $src ($name+'.java'); Join-Path $root ('tests/'+$name+'Test.java')}
& (Join-Path $java 'javac.exe') --release 8 -encoding UTF-8 -d $out @sources
if ($LASTEXITCODE -ne 0) { throw 'Unit tests compilation failed' }
foreach($name in $names){
    & (Join-Path $java 'java.exe') -cp $out ("io.github.marketlite."+$name+"Test")
    if ($LASTEXITCODE -ne 0) { throw "$name tests failed" }
}
