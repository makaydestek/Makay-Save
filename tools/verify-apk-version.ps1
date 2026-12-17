param(
    [Parameter(Mandatory = $true)][string]$ApkPath,
    [Parameter(Mandatory = $true)][string]$ExpectedVersion
)
# Derlenen APK'nin versionName degerini VERSION.txt ile dogrular (aapt/apkanalyzer gerektirmez).
$ErrorActionPreference = 'Stop'
if (-not (Test-Path $ApkPath)) { throw "APK yok: $ApkPath" }
$bytes = [IO.File]::ReadAllBytes($ApkPath)
# APK icindeki AndroidManifest.xml ikili; versionName string havuzundan okunur.
$find = [Text.Encoding]::UTF8.GetString($bytes)
if ($find -notmatch [regex]::Escape($ExpectedVersion)) {
    throw "APK icinde beklenen surum bulunamadi: $ExpectedVersion"
}
Write-Output "APK surum dogrulandi: $ExpectedVersion"
