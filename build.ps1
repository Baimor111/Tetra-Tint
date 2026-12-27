$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$version = '1.20.1-1.2.8'
$jarBase = 'palette_tint'
$lib = 'C:\Users\34654\Desktop\mc\.minecraft\libraries'
$modsDir = 'C:\Users\34654\Desktop\mc\.minecraft\versions\1.20.1-Forge_47.4.32\mods'
$forgeVersion = '1.20.1-47.4.32'
$jars = @(
  "$lib\net\minecraftforge\forge\$forgeVersion\forge-$forgeVersion-universal.jar",
  "$lib\net\minecraftforge\forge\$forgeVersion\forge-$forgeVersion-client.jar",
  "$lib\net\minecraft\client\1.20.1-20230612.114412\client-1.20.1-20230612.114412-srg.jar",
  "$lib\net\minecraftforge\fmlcore\$forgeVersion\fmlcore-$forgeVersion.jar",
  "$lib\net\minecraftforge\javafmllanguage\$forgeVersion\javafmllanguage-$forgeVersion.jar",
  "$lib\net\minecraftforge\fmlloader\$forgeVersion\fmlloader-$forgeVersion.jar",
  "$lib\net\minecraftforge\forgespi\6.0.0\forgespi-6.0.0.jar",
  "$lib\net\minecraftforge\eventbus\6.2.33\eventbus-6.2.33.jar",
  "$lib\org\spongepowered\mixin\0.8.5\mixin-0.8.5.jar",
  "$lib\org\ow2\asm\asm\9.9.1\asm-9.9.1.jar",
  "$lib\org\ow2\asm\asm-tree\9.9.1\asm-tree-9.9.1.jar",
  "$lib\org\ow2\asm\asm-commons\9.9.1\asm-commons-9.9.1.jar",
  "$lib\org\ow2\asm\asm-util\9.9.1\asm-util-9.9.1.jar",
  "$lib\org\ow2\asm\asm-analysis\9.9.1\asm-analysis-9.9.1.jar",
  "$lib\com\google\guava\guava\31.1-jre\guava-31.1-jre.jar",
  "$lib\com\google\guava\failureaccess\1.0.1\failureaccess-1.0.1.jar",
  "$lib\com\google\code\gson\gson\2.10.1\gson-2.10.1.jar",
  "$lib\com\google\code\findbugs\jsr305\3.0.2\jsr305-3.0.2.jar",
  "$lib\it\unimi\dsi\fastutil\8.5.9\fastutil-8.5.9.jar",
  "$lib\com\mojang\brigadier\1.1.8\brigadier-1.1.8.jar",
  "$lib\com\mojang\datafixerupper\6.0.8\datafixerupper-6.0.8.jar",
  "$lib\com\mojang\authlib\4.0.43\authlib-4.0.43.jar",
  "$lib\com\mojang\logging\1.1.1\logging-1.1.1.jar",
  "$lib\org\slf4j\slf4j-api\2.0.1\slf4j-api-2.0.1.jar",
  "$lib\org\apache\logging\log4j\log4j-api\2.19.0\log4j-api-2.19.0.jar",
  "$lib\org\joml\joml\1.10.5\joml-1.10.5.jar",
  "$lib\io\netty\netty-buffer\4.1.97.Final\netty-buffer-4.1.97.Final.jar",
  "$lib\io\netty\netty-common\4.1.97.Final\netty-common-4.1.97.Final.jar",
  "$modsDir\tetra-1.20.1-6.17.1.jar",
  "$modsDir\mutil-1.20.1-6.3.0.jar"
)
$cp = ($jars | Where-Object { Test-Path $_ }) -join ';'
$classes = Join-Path $root 'build\classes'
if (Test-Path $classes) { Remove-Item $classes -Recurse -Force }
New-Item -ItemType Directory -Force -Path $classes | Out-Null
$srcs = Get-ChildItem (Join-Path $root 'src') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$javac = 'C:\Users\34654\AppData\Roaming\.minecraft\runtime\java-runtime-delta\bin\javac.exe'
$env:JAVA_TOOL_OPTIONS = '-Duser.language=en'
& $javac --release 17 -encoding UTF-8 -nowarn -proc:none -cp $cp -d $classes @($srcs)
if ($LASTEXITCODE -ne 0) { exit 1 }
Copy-Item -Path (Join-Path $root 'resources\*') -Destination $classes -Recurse -Force
Copy-Item -LiteralPath (Join-Path $root 'LICENSE') -Destination (Join-Path $classes 'LICENSE') -Force
$manifest = @"
Manifest-Version: 1.0
Implementation-Version: $version
MixinConfigs: palette_tint.mixins.json
"@
Set-Content -LiteralPath (Join-Path $root 'build\MANIFEST.MF') -Value $manifest -Encoding ASCII
$jarExe = 'C:\Users\34654\AppData\Roaming\.minecraft\runtime\java-runtime-delta\bin\jar.exe'
$jarPath = Join-Path $root "build\$jarBase-$version.jar"
if (Test-Path $jarPath) { Remove-Item $jarPath -Force }
Push-Location $classes
& $jarExe cfm $jarPath (Join-Path $root 'build\MANIFEST.MF') .
Pop-Location
Write-Output "BUILT $jarPath"