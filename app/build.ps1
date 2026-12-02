# Builds, signs and (unless -NoInstall) installs Open IR Remote on Windows, without Gradle.
# Usage: app\build.ps1 [-NoInstall] [-out <path>]
# Needs the Android command line tools unpacked under %LOCALAPPDATA%\AndroidTools (see docs/BUILDING.md).
# Signing: signing.local.ps1 in the repo root (copy signing.example.ps1), or the KS_PATH, KS_PASS and
# KS_ALIAS environment variables.
param([switch]$NoInstall, [string]$out = "$PSScriptRoot\..\build-out\OpenIRRemote.apk")
$ErrorActionPreference = 'Stop'
# Tools are looked for under ANDROID_HOME and JAVA_HOME if set, and under %LOCALAPPDATA%\AndroidTools.
$roots = @($env:ANDROID_HOME, $env:JAVA_HOME, "$env:LOCALAPPDATA\AndroidTools") | Where-Object { $_ -and (Test-Path $_) }
function Find($filter, $match = '.') {
  $f = Get-ChildItem $roots -Recurse -Filter $filter -ErrorAction SilentlyContinue | Where-Object { $_.FullName -match $match } | Select-Object -First 1
  if (-not $f) { throw "Cannot find $filter. See docs/BUILDING.md" }
  $f.FullName
}
$jdk = Split-Path (Find javac.exe)
$d8 = Find d8.jar
$aapt2 = Find aapt2.exe
$zip = Find zipalign.exe
$signer = Find apksigner.jar
$aj = Find android.jar 'android-35'
$d = $PSScriptRoot
if (Test-Path "$d\..\signing.local.ps1") { . "$d\..\signing.local.ps1" }
if (-not $env:KS_PATH -or -not $env:KS_PASS -or -not $env:KS_ALIAS) { throw 'Signing not set up: copy signing.example.ps1 to signing.local.ps1 and fill it in' }

$w = Join-Path $env:TEMP ("openir-" + [guid]::NewGuid())
New-Item -ItemType Directory "$w\obj", "$w\dex" | Out-Null
New-Item -ItemType Directory (Split-Path $out) -Force | Out-Null
try {
  $src = Get-ChildItem "$d\src" -Recurse -Filter *.java | ForEach-Object FullName
  & "$jdk\javac.exe" -encoding UTF-8 --release 11 -classpath $aj -d "$w\obj" @src; if ($LASTEXITCODE) { throw 'javac' }
  Push-Location "$w\obj"; & "$jdk\jar.exe" cf "$w\classes.jar" .; Pop-Location
  & "$jdk\java.exe" -cp $d8 com.android.tools.r8.D8 --release --min-api 26 --lib $aj --output "$w\dex" "$w\classes.jar"; if ($LASTEXITCODE) { throw 'd8' }
  & $aapt2 compile --dir "$d\res" -o "$w\res.zip"; if ($LASTEXITCODE) { throw 'compile' }
  & $aapt2 link --manifest "$d\AndroidManifest.xml" -I $aj --min-sdk-version 26 --target-sdk-version 34 -o "$w\base.apk" "$w\res.zip"; if ($LASTEXITCODE) { throw 'link' }
  Copy-Item "$w\dex\classes.dex" "$w\classes.dex" -Force
  Push-Location $w; & "$jdk\jar.exe" uf base.apk classes.dex; Pop-Location
  & $zip -f 4 "$w\base.apk" "$w\aligned.apk"; if ($LASTEXITCODE) { throw 'zipalign' }
  & "$jdk\java.exe" -jar $signer sign --ks $env:KS_PATH --ks-pass env:KS_PASS --ks-key-alias $env:KS_ALIAS --out $out "$w\aligned.apk"; if ($LASTEXITCODE) { throw 'sign' }
  Remove-Item "$out.idsig" -ErrorAction SilentlyContinue
  Write-Host "Built $out"
  if (-not $NoInstall) { & (Find adb.exe) install -r $out }
} finally {
  Remove-Item $w -Recurse -Force -ErrorAction SilentlyContinue
}
