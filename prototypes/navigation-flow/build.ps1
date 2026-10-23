# Reconstrói bundle.js e index.html a partir dos pedaços.
# Uso: powershell -ExecutionPolicy Bypass -File build.ps1
$ErrorActionPreference = 'Stop'
$dir = Split-Path -Parent $MyInvocation.MyCommand.Path
$enc = New-Object System.Text.UTF8Encoding($false)

$parts = @('app.js', 'app2.js', 'app3.js', 'app4.js') | ForEach-Object {
  [System.IO.File]::ReadAllText((Join-Path $dir $_), $enc)
}
$bundle = $parts -join "`r`n`r`n"
[System.IO.File]::WriteAllText((Join-Path $dir 'bundle.js'), $bundle, $enc)

$shell = [System.IO.File]::ReadAllText((Join-Path $dir 'shell.html'), $enc)
if (-not $shell.Contains('/* APP_SCRIPT */')) {
  throw 'shell.html não contém o marcador /* APP_SCRIPT */'
}
[System.IO.File]::WriteAllText((Join-Path $dir 'index.html'), $shell.Replace('/* APP_SCRIPT */', $bundle), $enc)

Write-Host ('index.html: ' + (Get-Item (Join-Path $dir 'index.html')).Length + ' bytes')
