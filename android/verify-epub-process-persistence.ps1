param([Parameter(Mandatory = $true)][string]$Serial, [string]$Adb = 'adb')
$ErrorActionPreference = 'Stop'
$verificationDatabase = 'epub-process-' + [Guid]::NewGuid().ToString('N') + '.db'
foreach ($phase in @('write', 'read')) {
    if ($phase -eq 'read') {
        & $Adb -s $Serial shell am force-stop br.com.voxlibris
        if ($LASTEXITCODE -ne 0) { throw 'Failed to stop application process.' }
    }
    $result = & $Adb -s $Serial shell am instrument -w -e class br.com.voxlibris.EpubProcessPersistenceTest -e processPhase $phase -e verificationDatabase $verificationDatabase br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
    $result | Write-Output
    if ($LASTEXITCODE -ne 0 -or ($result -join "`n") -notmatch 'OK \(1 test\)') {
        throw "EPUB process persistence verification failed in phase: $phase"
    }
}
