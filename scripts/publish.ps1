param([Parameter(Mandatory=$true)][string]$Repository)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
Set-Location $projectRoot
if ($Repository -notmatch '^[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_.-]{1,100}$') { throw 'Use a GitHub owner/repository name.' }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw 'Install the official GitHub CLI and sign in with gh auth login, then retry.' }
if (-not (Get-Command node -ErrorAction SilentlyContinue)) { throw 'Install Node.js 22 or newer for publishing.' }
& gh auth status 2>$null
if ($LASTEXITCODE -ne 0) { throw 'Sign in to your GitHub account using gh auth login, then retry.' }
$env:KOTOBA_UPDATE_REPOSITORY = $Repository
& powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'windows.ps1') -Task Verify -NoOpen
if ($LASTEXITCODE -ne 0) { throw 'Build checks failed. Nothing was uploaded.' }
$version = Get-Content -LiteralPath 'version.properties' -Raw | ConvertFrom-StringData
$tag = 'v' + $version.versionName
& node --test 'tests/*.test.mjs'
if ($LASTEXITCODE -ne 0) { throw 'Learning tests failed. Nothing was uploaded.' }
& node 'scripts/create-update.mjs' $Repository 'app/build/outputs/apk/distribution/app-distribution.apk' 'dist'
if ($LASTEXITCODE -ne 0) { throw 'Update packaging failed.' }
# The APK is signed locally; the private signing key never leaves this computer.
& gh release create $tag 'dist/kotoba.apk' 'dist/update.json' 'dist/SHA256SUMS' --repo $Repository --title ('Kotoba ' + $version.versionName) --notes-file 'release-notes.txt' --latest
if ($LASTEXITCODE -ne 0) { throw 'GitHub publication failed. Check the release and connection before retrying.' }
Write-Host ('Published: https://github.com/' + $Repository + '/releases/tag/' + $tag)
