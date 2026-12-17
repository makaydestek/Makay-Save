# VERSION.txt'den surum ve versionCode uretir: "X.Y.Z|versionCode".
$ErrorActionPreference = 'Stop'
$versionFile = Join-Path (Split-Path -Parent $PSScriptRoot) 'VERSION.txt'
$v = (Get-Content -Path $versionFile -Raw).Trim()
if ($v -notmatch '^(\d+)\.(\d+)\.(\d+)$') { throw "VERSION.txt gecersiz: $v" }
$code = [long]$Matches[1] * 1000000 + [long]$Matches[2] * 1000 + [long]$Matches[3]
Write-Output "$v|$code"
