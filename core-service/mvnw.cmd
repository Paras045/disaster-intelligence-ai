@echo off
setlocal EnableExtensions

set "SCRIPT_DIR=%~dp0"
set "PROPERTIES_FILE=%SCRIPT_DIR%.mvn\wrapper\maven-wrapper.properties"
set "DISTRIBUTION_URL="
for /f "usebackq tokens=1,* delims==" %%A in ("%PROPERTIES_FILE%") do if "%%A"=="distributionUrl" set "DISTRIBUTION_URL=%%B"

if not defined DISTRIBUTION_URL (
    echo Missing distributionUrl in %PROPERTIES_FILE% 1>&2
    exit /b 1
)

for %%A in ("%DISTRIBUTION_URL%") do set "ARCHIVE_NAME=%%~nxA"
set "DISTRIBUTION_NAME=%ARCHIVE_NAME:-bin.zip=%"

if defined MAVEN_HOME if exist "%MAVEN_HOME%\bin\mvn.cmd" goto runMaven

if not defined MAVEN_USER_HOME set "MAVEN_USER_HOME=%USERPROFILE%\.m2"
set "WRAPPER_CACHE_ROOT=%MAVEN_USER_HOME%\wrapper\dists\%DISTRIBUTION_NAME%"
set "MAVEN_HOME=%WRAPPER_CACHE_ROOT%\%DISTRIBUTION_NAME%"

if not exist "%MAVEN_HOME%\bin\mvn.cmd" (
    set "WRAPPER_DISTRIBUTION_URL=%DISTRIBUTION_URL%"
    powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference = 'Stop'; $ProgressPreference = 'SilentlyContinue'; $root = $env:WRAPPER_CACHE_ROOT; New-Item -ItemType Directory -Force -Path $root | Out-Null; $archive = Join-Path $env:TEMP ([guid]::NewGuid().ToString() + '.zip'); try { Invoke-WebRequest -UseBasicParsing -Uri $env:WRAPPER_DISTRIBUTION_URL -OutFile $archive; Expand-Archive -LiteralPath $archive -DestinationPath $root -Force } finally { if (Test-Path -LiteralPath $archive) { Remove-Item -LiteralPath $archive -Force } }"
    if errorlevel 1 exit /b 1
)

:runMaven
if not exist "%MAVEN_HOME%\bin\mvn.cmd" (
    echo Maven executable was not found under %MAVEN_HOME% 1>&2
    exit /b 1
)
call "%MAVEN_HOME%\bin\mvn.cmd" %*
exit /b %ERRORLEVEL%
