param(
    [ValidateSet('Setup','Build','Test','Verify')][string]$Task = 'Build',
    [switch]$NoOpen
)
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$projectRoot = Split-Path $PSScriptRoot -Parent
Set-Location $projectRoot
$toolsRoot = Join-Path (Split-Path $projectRoot -Parent) '.tools'

try {
    # Prefer the tested JDK range. Changes affect this process only.
    $candidates = @(@(
        $env:JAVA_HOME,
        (Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'),
        (Join-Path $env:LOCALAPPDATA 'Programs\Android Studio\jbr')
    ) | Where-Object { $_ -and (Test-Path (Join-Path $_ 'bin\java.exe')) })
    $downloadedJdks = Join-Path $env:USERPROFILE '.jdks'
    if (Test-Path $downloadedJdks) {
        $candidates += @(Get-ChildItem $downloadedJdks -Directory | Select-Object -ExpandProperty FullName)
    }
    $projectJdks = Join-Path $toolsRoot 'jdk'
    if (Test-Path -LiteralPath $projectJdks) {
        $candidates += @(Get-ChildItem -LiteralPath $projectJdks -Directory | Select-Object -ExpandProperty FullName)
    }
    $chosenJdk = $null
    foreach ($candidate in $candidates) {
        $release = Join-Path $candidate 'release'
        if ((Test-Path $release) -and ((Get-Content $release -Raw) -match 'JAVA_VERSION="(\d+)')) {
            $major = [int]$Matches[1]
            if ($major -ge 17 -and $major -le 23) { $chosenJdk = $candidate; break }
        }
    }
    if (-not $chosenJdk) {
        throw 'JDK 17-23 was not found. Install Android Studio, or set JAVA_HOME to a JDK 17/21 installation. Then retry.'
    }
    $env:JAVA_HOME = $chosenJdk
    $javaExe = Join-Path $chosenJdk 'bin\java.exe'
    Write-Host "Java: $chosenJdk"

    $sdkCandidates = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $env:LOCALAPPDATA 'Android\Sdk'), (Join-Path $toolsRoot 'android-sdk'))
    $sdkRoot = $sdkCandidates | Where-Object { $_ -and (Test-Path (Join-Path $_ 'platforms\android-35\android.jar')) -and (Test-Path (Join-Path $_ 'build-tools\35.0.0\aapt2.exe')) } | Select-Object -First 1
    if (-not $sdkRoot) {
        throw 'Install Android SDK Platform 35 and Android SDK Build-Tools 35.0.0 in Android Studio > SDK Manager. For a custom SDK path, set ANDROID_HOME. Then retry.'
    }
    $env:ANDROID_HOME = $sdkRoot
    $sdkProperty = $sdkRoot.Replace('\','/').Replace(':','\:')
    $sdkProperty = -join ($sdkProperty.ToCharArray() | ForEach-Object { if ([int]$_ -gt 127) { '\u{0:x4}' -f [int]$_ } else { [string]$_ } })
    [IO.File]::WriteAllText((Join-Path $projectRoot 'local.properties'), "sdk.dir=$sdkProperty`n", (New-Object Text.UTF8Encoding($false)))
    Write-Host "Android SDK: $sdkRoot"

    # Official wrapper JAR; the pinned SHA-256 is published on gradle.org/release-checksums/.
    $wrapperJar = Join-Path $projectRoot 'gradle\wrapper\gradle-wrapper.jar'
    $wrapperHash = '2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046'
    if (-not (Test-Path $wrapperJar)) {
        [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
        $tempJar = "$wrapperJar.download"
        try {
            Write-Host 'Downloading the official Gradle wrapper...'
            Invoke-WebRequest -UseBasicParsing -Uri 'https://raw.githubusercontent.com/gradle/gradle/v8.11.1/gradle/wrapper/gradle-wrapper.jar' -OutFile $tempJar
            if ((Get-FileHash $tempJar -Algorithm SHA256).Hash.ToLowerInvariant() -ne $wrapperHash) {
                throw 'Gradle wrapper checksum mismatch. The download will not be executed.'
            }
            Move-Item $tempJar $wrapperJar -Force
        } finally { if (Test-Path $tempJar) { Remove-Item $tempJar -Force } }
    }
    if ((Get-FileHash $wrapperJar -Algorithm SHA256).Hash.ToLowerInvariant() -ne $wrapperHash) {
        throw 'The Gradle wrapper checksum is invalid. Delete gradle\wrapper\gradle-wrapper.jar and retry setup.'
    }
    if ($Task -eq 'Setup') {
        Write-Host 'Setup complete. Open this folder in Android Studio. Set Gradle JDK to the JDK printed above.'
        exit 0
    }
    $gradleTask = if ($Task -eq 'Test') { @(':app:connectedDebugAndroidTest') } elseif ($Task -eq 'Verify') {
        @(':app:assembleDistribution', ':app:lintDistribution', ':app:testDistributionUnitTest', ':app:assembleDebugAndroidTest')
    } else { @(':app:assembleDistribution') }
    $nodeExe = if ($env:KOTOBA_NODE) { $env:KOTOBA_NODE } else { (Get-Command node -ErrorAction SilentlyContinue).Source }
    if (-not $nodeExe) { throw 'Install Node.js 24 LTS, or set KOTOBA_NODE to node.exe. Codex runtime preparation requires Node.' }
    & $nodeExe (Join-Path $PSScriptRoot 'prepare-codex.mjs')
    if ($LASTEXITCODE -ne 0) { throw 'Codex runtime checksum or preparation failed' }
    Write-Host "Running $gradleTask. The first build downloads Gradle and Android dependencies."
    & $javaExe '-classpath' $wrapperJar 'org.gradle.wrapper.GradleWrapperMain' '--console=plain' '--stacktrace' @gradleTask
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed with exit code $LASTEXITCODE. Keep the error text for troubleshooting." }
    if ($Task -eq 'Build') {
        $apkPath = Join-Path $projectRoot 'app\build\outputs\apk\distribution\app-distribution.apk'
        if (-not (Test-Path $apkPath)) { throw 'Gradle completed without the expected APK.' }
        Write-Host ''
        Write-Host "APK created: $apkPath"
        Write-Host 'This distribution build keeps the package and signing key of the original installed app.'
        if (-not $NoOpen) { Start-Process explorer.exe -ArgumentList "/select,`"$apkPath`"" }
    }
} catch {
    Write-Host ''
    Write-Host $_.Exception.Message -ForegroundColor Red
    exit 1
}
