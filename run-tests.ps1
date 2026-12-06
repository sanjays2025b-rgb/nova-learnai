# N.O.V.A. LearnAI quick checks: backend unit tests, frontend lint and frontend build. No database needed.
# The end-to-end suites in tests\ need a separate test database; see tests\README.md.
#
#   Run tests.bat                 run everything now
#   run-tests.ps1 -IfChanged      only if code changed since the last passing run (used by the launcher)
param([switch]$IfChanged)

$ErrorActionPreference = 'Stop'
$Root     = Split-Path -Parent $MyInvocation.MyCommand.Path
$Store    = Join-Path $env:LOCALAPPDATA 'CapiLearnAI'
$Stamp    = Join-Path $Store 'tests-passed.txt'
$MavenBin = Join-Path $HOME '.m2\wrapper\dists\apache-maven-3.9.16\0daed3be3ebd1c706f0e69e8b07c6b73f5cc4ea3dfce72a8d0ec2e849ca2ddb0\bin'
if (Test-Path $MavenBin) { $env:Path = "$MavenBin;$env:Path" }
New-Item -ItemType Directory -Force -Path $Store | Out-Null

# A fingerprint of the code: every source file's path, size and last-change time.
function Get-CodeFingerprint {
    $parts = @('be\src', 'frontend\src', 'tests', 'be\pom.xml', 'frontend\package.json', 'frontend\package-lock.json', 'frontend\vite.config.js') |
        ForEach-Object { Join-Path $Root $_ } | Where-Object { Test-Path $_ } |
        ForEach-Object { Get-ChildItem -Path $_ -Recurse -File -Force } |
        Where-Object { $_.FullName -notmatch '\\(output|__pycache__|node_modules|target)\\' } |
        Sort-Object FullName |
        ForEach-Object { '{0}|{1}|{2}' -f $_.FullName.Substring($Root.Length), $_.Length, $_.LastWriteTimeUtc.Ticks }
    $bytes = [Text.Encoding]::UTF8.GetBytes(($parts -join "`n"))
    $sha = [Security.Cryptography.SHA256]::Create()
    try { return ([BitConverter]::ToString($sha.ComputeHash($bytes))).Replace('-', '') } finally { $sha.Dispose() }
}

$fingerprint = Get-CodeFingerprint
if ($IfChanged -and (Test-Path $Stamp) -and ((Get-Content $Stamp -Raw).Trim() -eq $fingerprint)) {
    Write-Host 'No code changes since the last passing test run.'
    exit 0
}

$results = New-Object System.Collections.Generic.List[object]
function Invoke-Check($name, $dir, [scriptblock]$body) {
    Write-Host "`n== $name" -ForegroundColor Cyan
    $started = Get-Date
    Push-Location $dir
    try {
        & $body
        $ok = ($LASTEXITCODE -eq 0)
    } catch {
        Write-Host $_ -ForegroundColor Red
        $ok = $false
    } finally {
        Pop-Location
    }
    $results.Add([pscustomobject]@{ Check = $name; Result = $(if ($ok) { 'PASS' } else { 'FAIL' }); Seconds = [int]((Get-Date) - $started).TotalSeconds })
}

if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) { Write-Host "Maven was not found (looked in $MavenBin and PATH)." -ForegroundColor Red; exit 2 }
if (-not (Get-Command npm -ErrorAction SilentlyContinue)) { Write-Host 'Node.js/npm was not found.' -ForegroundColor Red; exit 2 }

$be = Join-Path $Root 'be'
$fe = Join-Path $Root 'frontend'
Invoke-Check 'Backend unit tests (mvn test)' $be { mvn -B -q test }
Invoke-Check 'Frontend lint' $fe { if (-not (Test-Path node_modules)) { npm install --no-audit --no-fund }; npm run lint }
Invoke-Check 'Frontend build' $fe { npm run build }

Write-Host ''
$results | Format-Table -AutoSize | Out-String | Write-Host
$failed = @($results | Where-Object { $_.Result -eq 'FAIL' })
if ($failed.Count -gt 0) {
    Write-Host "$($failed.Count) check(s) failed. Backend test details are in be\target\surefire-reports." -ForegroundColor Red
    exit 1
}
Set-Content -Path $Stamp -Value $fingerprint
Write-Host 'All checks passed.' -ForegroundColor Green
exit 0
