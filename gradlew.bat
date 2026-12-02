@echo off
setlocal
set "KOTOBA_PROJECT=%~dp0"
if not exist "%KOTOBA_PROJECT%gradle\wrapper\gradle-wrapper.jar" (
  echo Run SETUP-WINDOWS.cmd first to download and verify the official Gradle wrapper.
  exit /b 1
)
if defined JAVA_HOME (
  set "KOTOBA_JAVA=%JAVA_HOME%\bin\java.exe"
) else (
  set "KOTOBA_JAVA=java.exe"
)
"%KOTOBA_JAVA%" -classpath "%KOTOBA_PROJECT%gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain %*
exit /b %ERRORLEVEL%
