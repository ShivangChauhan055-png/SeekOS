[CmdletBinding()]
param(
    [ValidateSet('image', 'all', 'msi', 'exe')][string]$Target = 'image',
    [switch]$Window
)
$ErrorActionPreference = 'Stop'
if ($Target -ne 'image') {
    $bins = @()
    if ($env:WIX) { $bins += Join-Path $env:WIX 'bin' }
    $bins += Join-Path ${env:ProgramFiles(x86)} 'WiX Toolset v3.14\bin'
    foreach ($bin in $bins) {
        if (Test-Path (Join-Path $bin 'candle.exe')) {
            $env:PATH = "$bin;$env:PATH"
            break
        }
    }
}
$parameters = @('-B', (Join-Path $PSScriptRoot 'build.py'), $Target)
if ($Window) { $parameters += '--window' }
& python @parameters
if ($LASTEXITCODE -ne 0) { throw "SeekOS package build failed ($LASTEXITCODE)" }
