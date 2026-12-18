@echo off
setlocal EnableExtensions EnableDelayedExpansion
title MakaySave - APK Hazirlama + GitHub Yayin

REM ============================================================
REM  MakaySave - tek adimli yayin hatti (MakayCleaner ile ayni akis)
REM
REM   1) Acik (commitlenmemis) degisiklikleri commit et
REM   2) VERSION.txt surumunu artir
REM   3) Release APK derle  -> APK\MakaySave_vX.Y.Z.apk + .sha256
REM   4) Surum degisikligini commit et + depoya it (push)
REM   5) GitHub Release olustur + APK/SHA yukle
REM   6) Eski release'leri sil (yalnizca yeni surum kalir)
REM
REM  Gereksinim: git, gh (winget install GitHub.cli), gh auth login
REM  Kullanim: APK-Hazirla.bat [/nopause]
REM ============================================================

cd /d "%~dp0"
if errorlevel 1 (
    echo [HATA] Proje klasorune gidilemedi: %~dp0
    goto :END_FAIL
)

set "PROJECT_DIR=%CD%"
set "APK_DIR=%PROJECT_DIR%\APK"
set "GRADLEW=%PROJECT_DIR%\gradlew.bat"
set "VERSION_FILE=%PROJECT_DIR%\VERSION.txt"
set "REPO=makaydestek/makay-save"
set "NOPAUSE=0"
if /i "%~1"=="/nopause" set "NOPAUSE=1"

set "PATH=%ProgramFiles%\GitHub CLI;%LocalAppData%\Programs\GitHub CLI;%PATH%"
if not exist "%APK_DIR%" mkdir "%APK_DIR%"

echo.
echo ================================================
echo  MakaySave - APK + GitHub yayini
echo ================================================
echo  Proje   : %PROJECT_DIR%
echo  Repo    : https://github.com/%REPO%/releases
echo.

REM --- Mevcut surum ---
set "VERSION="
for /f "usebackq delims=" %%V in ("%VERSION_FILE%") do (
    if not defined VERSION set "VERSION=%%V"
)
if not defined VERSION (
    echo [HATA] VERSION.txt okunamadi.
    goto :END_FAIL
)

REM --- On kontroller ---
if not exist "%GRADLEW%" (
    echo [HATA] gradlew.bat yok: %GRADLEW%
    goto :END_FAIL
)
where git >nul 2>&1
if errorlevel 1 (
    echo [HATA] git bulunamadi.  winget install Git.Git
    goto :END_FAIL
)
where gh >nul 2>&1
if errorlevel 1 (
    echo [HATA] GitHub CLI ^(gh^) bulunamadi.
    echo        winget install --id GitHub.cli
    goto :END_FAIL
)
if not defined JAVA_HOME (
    echo [UYARI] JAVA_HOME tanimli degil; PATH'teki java kullanilacak.
)
echo  Surum   : %VERSION%
echo.

REM ============================================================
echo [1/6] Acik degisiklikler commit ediliyor...
REM ============================================================
git add -A >nul 2>&1
git diff --cached --quiet >nul 2>&1
if errorlevel 1 (
    call "%~dp0tool\git_commit.cmd" -m "MakaySave v%VERSION%: birikimli guncelleme" >nul 2>&1
    if errorlevel 1 (
        echo [HATA] Commit basarisiz. (tool\git_commit.cmd / depo durumu kontrol edin)
        goto :END_FAIL
    )
    echo  [OK] Acik degisiklikler commit edildi.
) else (
    echo  Atlandi - bekleyen degisiklik yok.
)
echo.

REM ============================================================
echo [2/6] Surum artiriliyor (VERSION.txt)...
REM ============================================================
set "OLD_VERSION=%VERSION%"
for /f "tokens=1,2,3 delims=." %%A in ("%VERSION%") do (
    set /a NEW_PATCH=%%C+1
    set "NEW_VERSION=%%A.%%B.!NEW_PATCH!"
)
echo %NEW_VERSION%> "%VERSION_FILE%"
set "VERSION=%NEW_VERSION%"
echo  Onceki : %OLD_VERSION%
echo  Yeni   : %VERSION%
echo.

REM ============================================================
echo [3/6] Release APK derleniyor (v%VERSION%)...
REM ============================================================
findstr /B /C:"RELEASE_STORE_FILE=" "%PROJECT_DIR%\local.properties" >nul 2>&1
if errorlevel 1 (
    echo [HATA] local.properties icinde RELEASE_STORE_FILE eksik.
    echo        Debug imzali release yayini engellendi.
    goto :END_FAIL
)
echo  Bu islem birka dakika surebilir.
call "%GRADLEW%" --stop >nul 2>&1
call "%GRADLEW%" assembleRelease --no-daemon
if errorlevel 1 (
    echo [HATA] Derleme/yayin basarisiz.
    goto :END_FAIL
)

REM ============================================================
echo [4/6] Teslimat dogrulaniyor...
REM ============================================================
set "APK_TARGET=%APK_DIR%\MakaySave_v%VERSION%.apk"
set "SHA_TARGET=%APK_DIR%\MakaySave_v%VERSION%.apk.sha256"
if not exist "%APK_TARGET%" (
    echo [HATA] Beklenen APK yok: %APK_TARGET%
    goto :END_FAIL
)
for %%A in ("%APK_TARGET%") do set "SIZE_KB=%%~zA"
echo  [OK] MakaySave_v%VERSION%.apk  (!SIZE_KB! bayt)
echo.

REM ============================================================
echo [5/6] Depoya yayinlaniyor (git commit + push)...
REM ============================================================
git add "VERSION.txt" >nul 2>&1
call "%~dp0tool\git_commit.cmd" -m "Yayin: MakaySave v%VERSION%" -- "VERSION.txt" >nul 2>&1
git push -u origin main >nul 2>&1
if errorlevel 1 (
    echo  [UYARI] Depoya itilemedi - manuel "git push -u origin main" yapin.
) else (
    echo  [OK] origin/main guncellendi.
)
echo.

REM ============================================================
echo [6/6] GitHub Release olusturuluyor (tag = %VERSION%)...
REM ============================================================
gh auth status >nul 2>&1
if errorlevel 1 (
    echo [HATA] GitHub oturumu yok. Once: gh auth login
    goto :END_FAIL
)
set "TAG=%VERSION%"
gh release view "%TAG%" --repo %REPO% >nul 2>&1
if errorlevel 1 (
    gh release create "%TAG%" "%APK_TARGET%" "%SHA_TARGET%" --repo %REPO% --title "MakaySave %VERSION%" --notes "MakaySave %VERSION% - sosyal medya kaydedici. APK imzali ve SHA-256 dogrulamali. Detaylar: CHANGELOG.md"
) else (
    gh release upload "%TAG%" "%APK_TARGET%" "%SHA_TARGET%" --repo %REPO% --clobber
)
if errorlevel 1 (
    echo [HATA] Release basarisiz. "gh auth status" ve yetkileri kontrol edin.
    goto :END_FAIL
)
echo  [OK] https://github.com/%REPO%/releases/tag/%TAG%
echo.

REM ============================================================
REM  Eski GitHub surumlerini temizle (yalnizca %TAG% kalir)
REM  MakayCleaner APK-Hazirla.bat ile ayni mantik:
REM   1) Tum tag adlarini topla
REM   2) Yeni surum disindaki release'leri sil (--cleanup-tag)
REM   3) Release'siz kalan tag'leri de sil
REM ============================================================
echo Eski GitHub surumleri siliniyor (yalnizca %TAG% kalir)...
set "TAGS_FILE=%TEMP%\makay-save-tags.txt"
set "ALL_TAGS=%TEMP%\makay-save-all-tags.txt"

gh api "repos/%REPO%/tags" --paginate --jq ".[].name" > "%ALL_TAGS%" 2>nul
gh release list --repo %REPO% --limit 200 --json tagName -q ".[].tagName" > "%TAGS_FILE%" 2>nul
if exist "%TAGS_FILE%" (
    for /f "usebackq delims=" %%T in ("%TAGS_FILE%") do (
        if /i not "%%T"=="%TAG%" (
            gh release delete "%%T" --repo %REPO% --yes --cleanup-tag >nul 2>&1
            if errorlevel 1 (
                echo  [UYARI] release silinemedi: %%T
            ) else (
                echo  - release silindi: %%T
            )
        )
    )
    del /q "%TAGS_FILE%" >nul 2>&1
)

if exist "%ALL_TAGS%" (
    for /f "usebackq delims=" %%T in ("%ALL_TAGS%") do (
        if /i not "%%T"=="%TAG%" (
            gh api -X DELETE "repos/%REPO%/git/refs/tags/%%T" >nul 2>&1
            if errorlevel 1 (
                echo  [UYARI] tag silinemedi: %%T
            ) else (
                echo  - tag silindi: %%T
            )
        )
    )
    del /q "%ALL_TAGS%" >nul 2>&1
)
echo.

if "%NOPAUSE%"=="0" start "" explorer "%APK_DIR%"
echo ================================================
echo  Tamamlandi - MakaySave v%VERSION%
echo  Kurulum : APK\MakaySave_v%VERSION%.apk
echo ================================================
if "%NOPAUSE%"=="0" (
    echo.
    pause
)
endlocal
exit /b 0

:END_FAIL
echo.
echo ================================================
echo  Islem basarisiz
echo ================================================
if not "%NOPAUSE%"=="1" pause
endlocal
exit /b 1
