param([Parameter(Mandatory=$true)][string]$ProjectRoot)
$ErrorActionPreference='Stop'
# Check the public discovery contract without needing a phone or a particular manager.
$manifest=New-Object System.Xml.XmlDocument
$manifest.Load((Join-Path $ProjectRoot 'app/src/main/AndroidManifest.xml'))
$ns=New-Object System.Xml.XmlNamespaceManager($manifest.NameTable)
$ns.AddNamespace('a','http://schemas.android.com/apk/res/android')
$app='/manifest/application'
$main="intent-filter[action[@a:name='android.intent.action.MAIN']]"
$launcher="/category[@a:name='android.intent.category.LAUNCHER']"
$module="/category[@a:name='de.robv.android.xposed.category.MODULE_SETTINGS']"
$activity="$app/activity[@a:name='io.github.marketlite.MainActivity' and @a:exported='true' and not(@a:enabled='false')]"
$alias="$app/activity-alias[@a:name='io.github.marketlite.LauncherAlias' and @a:targetActivity='io.github.marketlite.MainActivity' and @a:exported='true' and not(@a:enabled='false')]"
function Expect-One([string]$path){if($manifest.SelectNodes($path,$ns).Count -ne 1){throw "Invalid manifest entry: $path"}}
Expect-One "$app/*/$main$launcher"
Expect-One "$alias/$main$launcher"
Expect-One "$activity/$main$module"
Expect-One "$app/meta-data[@a:name='io.github.marketlite.protocol' and @a:value='api102']"
if($manifest.SelectNodes("$app/meta-data[starts-with(@a:name,'xposed')]",$ns).Count){throw 'Unexpected legacy manifest metadata'}
if(Test-Path (Join-Path $ProjectRoot 'app/src/main/assets/xposed_init')){throw 'Modern APK cannot contain a legacy entry'}
$meta=Join-Path $ProjectRoot 'app/src/main/resources/META-INF/xposed'
if(([IO.File]::ReadAllText((Join-Path $meta 'java_init.list'))).Trim() -cne 'io.github.marketlite.ModernModule'){throw 'Wrong modern entry'}
if(([IO.File]::ReadAllText((Join-Path $meta 'scope.list'))).Trim() -cne 'com.xiaomi.market'){throw 'Unexpected modern scope'}
$properties=ConvertFrom-StringData ([IO.File]::ReadAllText((Join-Path $meta 'module.prop')))
if($properties.minApiVersion -cne '102' -or $properties.targetApiVersion -cne '102' -or $properties.staticScope -cne 'true' -or $properties.autoHotReload -cne 'false'){throw 'Wrong modern runtime contract'}
Write-Output 'EntryPoints: API 102 only; launcher and module settings independent; single static scope passed'
