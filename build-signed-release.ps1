<#
.SYNOPSIS
  Builds the playProdRelease universal APK and signs it with apksigner.

.PARAMETER KeystorePath
  Keystore to sign with. Defaults to the Android debug keystore.
.PARAMETER KeyAlias
  Key alias. Defaults to androiddebugkey.
.PARAMETER KeystorePassword / KeyPassword
  Passwords. Default to "android" (debug keystore). If omitted for a custom
  keystore, set env vars SIGNING_STORE_PASSWORD / SIGNING_KEY_PASSWORD instead.
.PARAMETER SkipBuild
  Sign the existing unsigned APK without running Gradle.
#>
param(
  [string]$KeystorePath = (Join-Path $HOME '.android\debug.keystore'),
  [string]$KeyAlias = 'androiddebugkey',
  [string]$KeystorePassword = $(if ($env:SIGNING_STORE_PASSWORD) { $env:SIGNING_STORE_PASSWORD } else { 'android' }),
  [string]$KeyPassword = $(if ($env:SIGNING_KEY_PASSWORD) { $env:SIGNING_KEY_PASSWORD } else { 'android' }),
  [string]$JavaHome,
  [switch]$SkipBuild
)

$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

# Gradle needs JDK 21+
if (-not $JavaHome) {
  $JavaHome = Get-ChildItem 'C:\Program Files\Eclipse Adoptium', 'C:\Program Files\Java', 'C:\Program Files\Microsoft' -Directory -Filter '*jdk*21*' -ErrorAction SilentlyContinue |
    Sort-Object Name -Descending | Select-Object -First 1 -ExpandProperty FullName
}
if (-not $JavaHome -or -not (Test-Path "$JavaHome\bin\java.exe")) {
  throw 'JDK 21 not found. Pass -JavaHome <path>.'
}
$env:JAVA_HOME = $JavaHome
$env:Path = "$JavaHome\bin;$env:Path"

# SDK location
$sdk = $env:ANDROID_HOME
if (-not $sdk -and (Test-Path local.properties)) {
  $line = Get-Content local.properties | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
  if ($line) { $sdk = ($line -split '=', 2)[1] -replace '\\:', ':' -replace '\\\\', '\' }
}
if (-not $sdk -or -not (Test-Path $sdk)) { throw 'Android SDK not found. Set ANDROID_HOME or sdk.dir in local.properties.' }

$apksigner = Get-ChildItem (Join-Path $sdk 'build-tools') -Directory |
  Sort-Object { [version]($_.Name -replace '[^\d.].*$', '') } -Descending |
  ForEach-Object { Join-Path $_.FullName 'apksigner.bat' } |
  Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $apksigner) { throw 'apksigner not found in SDK build-tools.' }
if (-not (Test-Path $KeystorePath)) { throw "Keystore not found: $KeystorePath" }

if (-not $SkipBuild) {
  & .\gradlew.bat :Signal-Android:assemblePlayProdRelease --console=plain
  if ($LASTEXITCODE -ne 0) { throw "Gradle build failed ($LASTEXITCODE)" }
}

$outDir = 'app\build\outputs\apk\playProd\release'
$unsigned = Get-ChildItem $outDir -Filter '*universal-release-unsigned*.apk' |
  Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $unsigned) { throw "Unsigned universal APK not found in $outDir" }

$signed = Join-Path $outDir ($unsigned.Name -replace 'unsigned', 'signed')

& $apksigner sign --ks $KeystorePath --ks-key-alias $KeyAlias `
  --ks-pass "pass:$KeystorePassword" --key-pass "pass:$KeyPassword" `
  --out $signed $unsigned.FullName
if ($LASTEXITCODE -ne 0) { throw "Signing failed ($LASTEXITCODE)" }

& $apksigner verify $signed
if ($LASTEXITCODE -ne 0) { throw "Verification failed ($LASTEXITCODE)" }

Write-Host "Signed APK: $((Resolve-Path $signed).Path)"
