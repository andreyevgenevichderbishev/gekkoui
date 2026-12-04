[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Keystore,
    [Parameter(Mandatory = $true)][string]$Alias,
    [string]$BuildTools = '',
    [string]$JavaHome = '',
    [Parameter(Mandatory = $true)][ValidateRange(1, 2100000000)][int]$VersionCode,
    [Parameter(Mandatory = $true)][string]$UnsignedApk,
    [Parameter(Mandatory = $true)][string]$OutputApk
)

$ErrorActionPreference = 'Stop'

$unsignedPath = (Resolve-Path -LiteralPath $UnsignedApk).Path
$keyPath = (Resolve-Path -LiteralPath $Keystore).Path
$outputPath = [System.IO.Path]::GetFullPath($OutputApk)
foreach ($path in $outputPath, "$outputPath.sha256", "$outputPath.idsig") {
    if (Test-Path -LiteralPath $path) { throw "Output already exists: $path. Choose another -OutputApk." }
}
if (-not (Test-Path -LiteralPath (Split-Path -Parent $outputPath) -PathType Container)) {
    throw 'Output directory must already exist.'
}
if ($JavaHome) { $env:JAVA_HOME = $JavaHome }
if (-not $env:JAVA_HOME -or -not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    throw 'Set JAVA_HOME to JDK 17, or pass -JavaHome.'
}
if (-not $BuildTools) {
    $sdkPath = $env:ANDROID_HOME
    if (-not $sdkPath) { $sdkPath = $env:ANDROID_SDK_ROOT }
    if (-not $sdkPath) { $sdkPath = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    $toolDirectories = Get-ChildItem -LiteralPath (Join-Path $sdkPath 'build-tools') -Directory |
        Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' } |
        Sort-Object { [version]$_.Name } -Descending
    $toolDirectory = $toolDirectories | Where-Object {
        (Test-Path -LiteralPath (Join-Path $_.FullName 'apksigner.bat')) -and
        (Test-Path -LiteralPath (Join-Path $_.FullName 'zipalign.exe')) -and
        (Test-Path -LiteralPath (Join-Path $_.FullName 'aapt.exe'))
    } | Select-Object -First 1
    if (-not $toolDirectory) { throw 'SDK Build Tools not found; pass -BuildTools.' }
    $BuildTools = $toolDirectory.FullName
}
$zipalign = Join-Path $BuildTools 'zipalign.exe'
$apksigner = Join-Path $BuildTools 'apksigner.bat'
$aapt = Join-Path $BuildTools 'aapt.exe'
foreach ($tool in $zipalign, $apksigner, $aapt) {
    if (-not (Test-Path -LiteralPath $tool -PathType Leaf)) { throw "Missing SDK tool: $tool" }
}
$badging = & $aapt dump badging $unsignedPath
if ($LASTEXITCODE -ne 0) { throw 'Could not read the APK manifest.' }
$expected = "^package: name='com\.example\.flashlight\.absolute' versionCode='$VersionCode' "
if (-not ($badging -match $expected) -or ($badging -contains 'application-debuggable')) {
    throw "Expected a release APK for com.example.flashlight.absolute with versionCode $VersionCode."
}
$minSdk = [regex]::Match(($badging -join "`n"), "(?m)^sdkVersion:'(\d+)'$")
if (-not $minSdk.Success) { throw 'Could not read the minimum Android API level.' }
$v1SigningEnabled = if ([int]$minSdk.Groups[1].Value -lt 24) { 'true' } else { 'false' }

# AGP aligns this APK when building it. Validate before signing; never modify a signed APK.
& $zipalign -c -P 16 4 $unsignedPath
if ($LASTEXITCODE -ne 0) { throw 'APK alignment check failed. Rebuild with Gradle before signing.' }

# No password arguments or files: apksigner prompts interactively in the terminal.
& $apksigner sign --v1-signing-enabled $v1SigningEnabled --v4-signing-enabled false `
    --ks $keyPath --ks-key-alias $Alias --out $outputPath $unsignedPath
if ($LASTEXITCODE -ne 0) { throw 'Signing failed. Do not distribute the output.' }
& $apksigner verify --verbose --print-certs $outputPath
if ($LASTEXITCODE -ne 0) { throw 'Signature verification failed. Do not distribute the output.' }
& $zipalign -c -P 16 4 $outputPath
if ($LASTEXITCODE -ne 0) { throw 'Signed APK alignment check failed.' }
$hash = (Get-FileHash -LiteralPath $outputPath -Algorithm SHA256).Hash.ToLowerInvariant()
[System.IO.File]::WriteAllText("$outputPath.sha256", "$hash  $([System.IO.Path]::GetFileName($outputPath))`n")
Write-Host "Signed and verified: $outputPath"
Write-Host "SHA256: $hash"
