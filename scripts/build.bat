@echo off
rem SchemFoundry build: environment check, compile, unit tests, multi-version compile verification, package.
setlocal
cd /d "%~dp0.."

echo == Checking environment
where java >nul 2>nul
if errorlevel 1 if not defined JAVA_HOME (
  echo ERROR: no Java found. Install JDK 21 and JDK 25 ^(Gradle toolchains detect both^).
  exit /b 2
)

set "GRADLE_ARGS=--no-daemon --stacktrace"
rem Override a broken org.gradle.java.home in %%USERPROFILE%%\.gradle\gradle.properties when JAVA_HOME is valid.
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "GRADLE_ARGS=%GRADLE_ARGS% -Dorg.gradle.java.home=%JAVA_HOME%"

echo == Compiling, testing, verifying API compatibility and packaging
call gradlew.bat %GRADLE_ARGS% clean build
if errorlevel 1 (
  echo BUILD FAILED
  exit /b 1
)

echo == Artifacts
dir /b plugin\build\libs\SchemFoundry-*.jar
dir /b api\build\libs\api-*.jar
echo Test reports: plugin\build\reports\tests\test\index.html
exit /b 0
