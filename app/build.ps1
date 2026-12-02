# Builds, signs and (unless -NoInstall) installs Open IR Remote on Windows, without Gradle.
# Usage: app\build.ps1 [-NoInstall] [-out <path>]
# Needs the Android command line tools unpacked under %LOCALAPPDATA%\AndroidTools (see docs/BUILDING.md).
# Signing: signing.local.ps1 in the repo root (copy signing.example.ps1), or the KS_PATH, KS_PASS and
# KS_ALIAS environment variables. The VT_KS_* names are also accepted.
param([switch]$NoInstall, [string]$out = "$PSScriptRoot\..\build-out\OpenIRRemote.apk")
$ErrorActionPreference = 'Stop'
$t = "$env:LOCALAPPDATA\AndroidTools"
$jdk = (Get-ChildItem $t -Recurse -Filter javac.exe | Select-Object -First 1).DirectoryName
$d8 = (Get-ChildItem $t -Recurse -Filter d8.jar | Select-Object -First 1).FullName
$aapt2 = (Get-ChildItem $t -Recurse -Filter aapt2.exe | Select-Object -First 1).FullName
$zip = (Get-ChildItem $t -Recurse -Filter zipalign.exe | Select-Object -First 1).FullName
$signer = (Get-ChildItem $t -Recurse -Filter apksigner.jar | Select-Object -First 1).FullName
$aj = "$t\platform\android-35\android.jar"
$d = $PSScriptRoot
if (Test-Path "$d\..\signing.local.ps1") { . "$d\..\signing.local.ps1" }
if (-not $env:KS_PATH) { $env:KS_PATH = $env:VT_KS_PATH; $env:KS_PASS = $env:VT_KS_PASS; $env:KS_ALIAS = $env:VT_KS_ALIAS }
if (-not $env:KS_PATH -or -not $env:KS_PASS -or -not $env:KS_ALIAS) { throw 'Signing not set up: copy signing.example.ps1 to signing.local.ps1 and fill it in' }

$w = Join-Path $env:TEMP ("openir-" + [guid]::NewGuid())
New-Item -ItemType Directory "$w\obj", "$w\dex" | Out-Null
New-Item -ItemType Directory (Split-Path $out) -Force | Out-Null
try {
  $src = Get-ChildItem "$d\src" -Recurse -Filter *.java | ForEach-Object FullName
  & "$jdk\javac.exe" -encoding UTF-8 --release 11 -classpath $aj -d "$w\obj" @src; if ($LASTEXITCODE) { throw 'javac' }
  Push-Location "$w\obj"; & "$jdk\jar.exe" cf "$w\classes.jar" .; Pop-Location
  & "$jdk\java.exe" -cp $d8 com.android.tools.r8.D8 --release --min-api 26 --lib $aj --output "$w\dex" "$w\classes.jar"; if ($LASTEXITCODE) { throw 'd8' }
  & $aapt2 link --manifest "$d\AndroidManifest.xml" -I $aj --min-sdk-version 26 --target-sdk-version 34 -o "$w\base.apk"; if ($LASTEXITCODE) { throw 'link' }
  Copy-Item "$w\dex\classes.dex" "$w\classes.dex" -Force
  Push-Location $w; & "$jdk\jar.exe" uf base.apk classes.dex; Pop-Location
  & $zip -f 4 "$w\base.apk" "$w\aligned.apk"; if ($LASTEXITCODE) { throw 'zipalign' }
  & "$jdk\java.exe" -jar $signer sign --ks $env:KS_PATH --ks-pass env:KS_PASS --ks-key-alias $env:KS_ALIAS --out $out "$w\aligned.apk"; if ($LASTEXITCODE) { throw 'sign' }
  Remove-Item "$out.idsig" -ErrorAction SilentlyContinue
  Write-Host "Built $out"
  if (-not $NoInstall) { & "$t\platform-tools\adb.exe" install -r $out }
} finally {
  Remove-Item $w -Recurse -Force -ErrorAction SilentlyContinue
}
