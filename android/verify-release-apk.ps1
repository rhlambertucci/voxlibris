param(
    [Parameter(Mandatory = $true)][string]$Apk,
    [Parameter(Mandatory = $true)][string]$CertificateSha256,
    [string]$PreviousApk,
    [string]$Sdk = $env:ANDROID_HOME
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$expected = $CertificateSha256.Replace(':', '').ToLowerInvariant()
if ($expected -notmatch '^[0-9a-f]{64}$') { throw 'Supply the trusted SHA-256 certificate fingerprint.' }
if (-not $Sdk) { throw 'Set ANDROID_HOME or pass -Sdk.' }
$apksigner = Join-Path $Sdk 'build-tools/36.0.0/apksigner.bat'
$aapt = Join-Path $Sdk 'build-tools/36.0.0/aapt2.exe'
if (-not (Test-Path -LiteralPath $apksigner) -or -not (Test-Path -LiteralPath $aapt)) {
    throw 'Android SDK build-tools 36.0.0 are required.'
}
function Read-VerifiedApk([string]$Path) {
    $file = Get-Item -LiteralPath $Path
    if ($file.PSIsContainer) { throw 'Supply an APK file, not a directory.' }
    $ErrorActionPreference = 'Continue'
    $signature = & $apksigner verify --verbose --print-certs $file.FullName 2>&1
    $signatureExit = $LASTEXITCODE
    $badging = & $aapt dump badging $file.FullName 2>&1
    $badgingExit = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($signatureExit -ne 0 -or $badgingExit -ne 0) { throw 'APK signature or package verification failed.' }
    $signers = @($signature | ForEach-Object {
        if ("$_" -match '^Signer #[0-9]+ certificate SHA-256 digest: ([0-9a-fA-F]{64})$') { $Matches[1].ToLowerInvariant() }
    })
    if ($signers.Count -ne 1 -or $signers[0] -ne $expected) { throw 'APK does not have the single trusted signing certificate.' }
    $package = @($badging | Where-Object { "$_" -match '^package:' })
    if ($package.Count -ne 1 -or $package[0] -notmatch "^package: name='br\.com\.voxlibris' versionCode='([0-9]+)' versionName='([^']+)'") {
        throw 'APK must use the stable br.com.voxlibris application ID.'
    }
    $code = [long]$Matches[1]
    $versionName = $Matches[2]
    if ($code -lt 1 -or $code -gt 2100000000) { throw 'APK versionCode is outside the supported release range.' }
    if (($badging -join "`n") -match '(?m)^application-debuggable') { throw 'A debuggable APK is not a distribution release.' }
    [pscustomobject]@{
        Apk = $file.FullName
        ApplicationId = 'br.com.voxlibris'
        VersionCode = $code
        VersionName = $versionName
        CertificateSha256 = $signers[0]
        ApkSha256 = (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    }
}
$candidate = Read-VerifiedApk $Apk
if ($PreviousApk) {
    $previous = Read-VerifiedApk $PreviousApk
    if ($candidate.VersionCode -le $previous.VersionCode) { throw 'An update requires a strictly increasing versionCode.' }
}
$candidate
