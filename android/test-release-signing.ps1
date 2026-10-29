param([string]$Sdk = $env:ANDROID_HOME, [switch]$BuildApks)
$ErrorActionPreference = 'Stop'
$variables = @('VOXLIBRIS_KEYSTORE', 'VOXLIBRIS_STORE_PASSWORD', 'VOXLIBRIS_KEY_ALIAS', 'VOXLIBRIS_KEY_PASSWORD', 'VOXLIBRIS_CERT_SHA256', 'ANDROID_HOME')
$previous = @{}
foreach ($name in $variables) {
    $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
    [Environment]::SetEnvironmentVariable($name, $null, 'Process')
}
$temporaryRoot = Join-Path ([IO.Path]::GetTempPath()) ('voxlibris-signing-' + [Guid]::NewGuid().ToString('N'))
$releaseBuildStarted = $false
New-Item -ItemType Directory -Path $temporaryRoot | Out-Null
function Invoke-ReleaseGradle([string[]]$GradleArguments, [string]$ExpectedError) {
    Write-Output ('Checking Gradle task: ' + $GradleArguments[0])
    $ErrorActionPreference = 'Continue'
    $output = & .\gradlew.bat @GradleArguments --console=plain --no-daemon 2>&1
    $result = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    $text = $output -join "`n"
    if ($ExpectedError) {
        if ($result -eq 0 -or $text -notmatch $ExpectedError) { throw 'FAIL: release did not reject the invalid configuration as expected.' }
    } elseif ($result -ne 0) { throw 'FAIL: signed release build failed. Re-run locally without logging secrets to diagnose.' }
    foreach ($secret in @($env:VOXLIBRIS_STORE_PASSWORD, $env:VOXLIBRIS_KEY_PASSWORD)) {
        if ($secret -and $text.Contains($secret)) { throw 'FAIL: a signing password appeared in Gradle output.' }
    }
}
Push-Location $PSScriptRoot
try {
    if ($Sdk) { $env:ANDROID_HOME = $Sdk }
    $validVersion = @('-PvoxVersionCode=1', '-PvoxVersionName=0.1.0')
    Invoke-ReleaseGradle (@(':app:preReleaseBuild', '--no-configuration-cache') + $validVersion) 'Release signing requires all VOXLIBRIS_'
    Write-Output 'PASS: release rejects missing signing credentials.'
    $env:VOXLIBRIS_KEYSTORE = Join-Path $temporaryRoot 'disposable.jks'
    Invoke-ReleaseGradle (@(':app:validateReleaseIdentity', '--no-configuration-cache') + $validVersion) 'Release signing requires all VOXLIBRIS_'
    Write-Output 'PASS: partial credentials cannot produce a release.'
    $env:VOXLIBRIS_STORE_PASSWORD = [Guid]::NewGuid().ToString('N')
    $env:VOXLIBRIS_KEY_PASSWORD = $env:VOXLIBRIS_STORE_PASSWORD
    $env:VOXLIBRIS_KEY_ALIAS = 'disposable-test-only'
    $ErrorActionPreference = 'Continue'
    $null = & keytool -genkeypair -keystore $env:VOXLIBRIS_KEYSTORE -storetype JKS -alias $env:VOXLIBRIS_KEY_ALIAS -keyalg RSA -keysize 2048 -validity 2 -dname 'CN=Disposable test only' -storepass:env VOXLIBRIS_STORE_PASSWORD -keypass:env VOXLIBRIS_KEY_PASSWORD 2>&1
    $generated = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($generated -ne 0) { throw 'FAIL: could not generate the disposable test key.' }
    $certificate = Join-Path $temporaryRoot 'certificate.der'
    $ErrorActionPreference = 'Continue'
    $null = & keytool -exportcert -keystore $env:VOXLIBRIS_KEYSTORE -alias $env:VOXLIBRIS_KEY_ALIAS -storepass:env VOXLIBRIS_STORE_PASSWORD -file $certificate 2>&1
    $exported = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($exported -ne 0) { throw 'FAIL: could not read the disposable certificate.' }
    $env:VOXLIBRIS_CERT_SHA256 = (Get-FileHash -LiteralPath $certificate -Algorithm SHA256).Hash.ToLowerInvariant()
    Invoke-ReleaseGradle @(':app:validateReleaseIdentity', '--no-configuration-cache') 'Release requires explicit valid'
    foreach ($invalidCode in @('0', '2100000001', 'invalid')) {
        Invoke-ReleaseGradle @(':app:validateReleaseIdentity', '--no-configuration-cache', "-PvoxVersionCode=$invalidCode", '-PvoxVersionName=0.1.0') 'Release requires explicit valid'
    }
    Write-Output 'PASS: release requires explicit valid version metadata.'
    Invoke-ReleaseGradle @(':app:validateReleaseIdentity', '--no-configuration-cache', '-PvoxVersionCode=1', '-PvoxVersionName=invalid') 'Release requires explicit valid'
    $keystore = $env:VOXLIBRIS_KEYSTORE
    $env:VOXLIBRIS_KEYSTORE = Join-Path $PSScriptRoot 'gradlew.bat'
    Invoke-ReleaseGradle (@(':app:validateReleaseIdentity', '--no-configuration-cache') + $validVersion) 'keystore must be an existing file outside'
    $env:VOXLIBRIS_KEYSTORE = $keystore
    Write-Output 'PASS: signing material inside the repository is rejected.'
    Invoke-ReleaseGradle (@(':app:validateReleaseIdentity', '--configuration-cache') + $validVersion) 'Signing credentials must not be persisted'
    Write-Output 'PASS: configuration cache cannot persist signing credentials.'
    $fingerprint = $env:VOXLIBRIS_CERT_SHA256
    $env:VOXLIBRIS_CERT_SHA256 = '0' * 64
    Invoke-ReleaseGradle (@(':app:validateReleaseIdentity', '--no-configuration-cache') + $validVersion) 'Release signing identity could not be verified'
    $env:VOXLIBRIS_CERT_SHA256 = $fingerprint
    Write-Output 'PASS: an untrusted signing key is rejected.'
    $password = $env:VOXLIBRIS_KEY_PASSWORD
    $env:VOXLIBRIS_KEY_PASSWORD = [Guid]::NewGuid().ToString('N')
    Invoke-ReleaseGradle (@(':app:validateReleaseIdentity', '--no-configuration-cache') + $validVersion) 'Release signing identity could not be verified'
    $env:VOXLIBRIS_KEY_PASSWORD = $password
    Write-Output 'PASS: incorrect private-key credentials are rejected without disclosure.'
    Invoke-ReleaseGradle (@(':app:validateReleaseIdentity', '--no-configuration-cache') + $validVersion)
    Write-Output 'PASS: the protected key and trusted fingerprint are accepted.'
    if ($BuildApks) {
        $releaseBuildStarted = $true
        Invoke-ReleaseGradle (@(':app:assembleRelease', '--no-configuration-cache') + $validVersion)
        $first = Join-Path $temporaryRoot 'initial.apk'
        Copy-Item -LiteralPath 'app/build/outputs/apk/release/app-release.apk' -Destination $first
        Invoke-ReleaseGradle @(':app:assembleRelease', '--no-configuration-cache', '-PvoxVersionCode=2', '-PvoxVersionName=0.1.1')
        $second = Join-Path $temporaryRoot 'update.apk'
        Copy-Item -LiteralPath 'app/build/outputs/apk/release/app-release.apk' -Destination $second
        $verified = & ./verify-release-apk.ps1 -Apk $second -PreviousApk $first -CertificateSha256 $fingerprint -Sdk $Sdk
        if ($verified.VersionCode -ne 2 -or $verified.VersionName -ne '0.1.1') { throw 'FAIL: wrong release version in APK.' }
        $rejected = $false
        try { & ./verify-release-apk.ps1 -Apk $first -PreviousApk $second -CertificateSha256 $fingerprint -Sdk $Sdk | Out-Null }
        catch { if ($_.Exception.Message -notmatch 'strictly increasing') { throw }; $rejected = $true }
        if (-not $rejected) { throw 'FAIL: downgrade was accepted.' }
        $rejected = $false
        try { & ./verify-release-apk.ps1 -Apk $second -CertificateSha256 ('0' * 64) -Sdk $Sdk | Out-Null }
        catch { if ($_.Exception.Message -notmatch 'trusted signing certificate') { throw }; $rejected = $true }
        if (-not $rejected) { throw 'FAIL: untrusted APK was accepted.' }
        Write-Output 'PASS: two non-debuggable APKs share the trusted signer; update versions and negative checks pass.'
        Write-Output 'TEST ONLY: disposable APKs and signing material are removed on exit.'
    }
} finally {
    try {
        if ($releaseBuildStarted) {
            $workspace = [IO.Path]::GetFullPath($PSScriptRoot).TrimEnd('\')
            $releaseOutput = [IO.Path]::GetFullPath((Join-Path $workspace 'app/build/outputs/apk/release'))
            if (-not $releaseOutput.StartsWith($workspace + '\', [StringComparison]::OrdinalIgnoreCase)) {
                throw 'Unsafe release output cleanup path.'
            }
            if (Test-Path -LiteralPath $releaseOutput) {
                $directory = Get-Item -LiteralPath $releaseOutput -Force
                while ($directory -and $directory.FullName -ne $workspace) {
                    if ($directory.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Release cleanup cannot follow links.' }
                    $directory = $directory.Parent
                }
                $links = @(Get-ChildItem -LiteralPath $releaseOutput -Recurse -Force |
                    Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint })
                if ($links.Count -ne 0) { throw 'Release cleanup cannot follow links.' }
                Remove-Item -LiteralPath $releaseOutput -Recurse -Force
            }
        }
    } finally {
        Pop-Location
        foreach ($name in $variables) { [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process') }
        $resolved = [IO.Path]::GetFullPath($temporaryRoot)
        $temporaryParent = [IO.Path]::GetFullPath([IO.Path]::GetTempPath()).TrimEnd('\') + '\'
        if (-not $resolved.StartsWith($temporaryParent, [StringComparison]::OrdinalIgnoreCase) -or
            (Split-Path $resolved -Leaf) -notmatch '^voxlibris-signing-[0-9a-f]{32}$') { throw 'Unsafe temporary cleanup path.' }
        Remove-Item -LiteralPath $resolved -Recurse -Force
    }
}
