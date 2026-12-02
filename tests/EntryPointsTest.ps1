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
Expect-One "$app/meta-data[@a:name='xposedminversion' and @a:value='82']"
Expect-One "$app/meta-data[@a:name='xposedscope' and @a:resource='@array/module_scope']"
$scope=New-Object System.Xml.XmlDocument
$scope.Load((Join-Path $ProjectRoot 'app/src/main/res/values/arrays.xml'))
$items=$scope.SelectNodes("/resources/string-array[@name='module_scope']/item")
if($items.Count -ne 1 -or $items[0].InnerText -cne 'com.xiaomi.market'){throw 'Unexpected recommended scope'}
Write-Output 'EntryPoints: launcher alias, independent module settings entry, legacy API and single recommended scope passed'
