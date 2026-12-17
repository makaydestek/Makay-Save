# VERSION.txt surumunu artirir (X.Y.Z -> X.Y.(Z+1)) ve "onceki|yeni" yazar.
$ErrorActionPreference = 'Stop'
$versionFile = Join-Path (Split-Path -Parent $PSScriptRoot) 'VERSION.txt'
$old = (Get-Content -Path $versionFile -Raw).Trim()
if ($old -notmatch '^(\d+)\.(\d+)\.(\d+)$') { throw "VERSION.txt gecersiz: $old" }
$major = [int]$Matches[1]; $minor = [int]$Matches[2]; $patch = [int]$Matches[3]
$new = "$major.$minor.$($patch + 1)"
Set-Content -Path $versionFile -Value $new -Encoding ascii
Write-Output "$old|$new"
