@echo off
setlocal
cd /d "%~dp0"
if exist "%~dp0.dev\jdk\bin\java.exe" set "JAVA_HOME=%~dp0.dev\jdk"
if "%~1"=="" (
    call gradlew.bat build
) else (
    call gradlew.bat %*
)
exit /b %ERRORLEVEL%
