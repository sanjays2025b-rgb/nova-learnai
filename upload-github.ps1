# Uploads this project to your GitHub account, the first time and after every change.
# First run: installs Git and the GitHub CLI if needed (asks first), signs you in to GitHub in your browser,
# creates the repository and uploads everything. Later runs: saves your changes as a new version and uploads it.
# Before uploading it checks that no passwords, keys or database copies are included, and stops if it finds any.
param(
    [string]$RepoName = 'nova-learnai',
    [string]$Message = ''
)

$ErrorActionPreference = 'Continue'   # git and gh write normal progress to stderr; exit codes are checked instead.
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $Root
$host.UI.RawUI.WindowTitle = 'N.O.V.A. LearnAI - upload to GitHub'

function Step($text) { Write-Host "`n== $text" -ForegroundColor Cyan }
function Fail($text) { Write-Host "`n$text" -ForegroundColor Red; Read-Host 'Press Enter to close'; exit 1 }
function Ask($question) { return (Read-Host "$question (Y/N)") -match '^[Yy]' }

function Update-Path {
    $env:Path = [Environment]::GetEnvironmentVariable('Path', 'Machine') + ';' + [Environment]::GetEnvironmentVariable('Path', 'User')
    foreach ($dir in @("$env:ProgramFiles\Git\cmd", "$env:ProgramFiles\GitHub CLI", "$env:LOCALAPPDATA\Microsoft\WinGet\Links")) {
        if ((Test-Path $dir) -and ($env:Path -notlike "*$dir*")) { $env:Path += ";$dir" }
    }
}

function Ensure-Tool($command, $wingetId, $name) {
    Update-Path
    if (Get-Command $command -ErrorAction SilentlyContinue) { return }
    Write-Host "$name is not installed. It is free and needed to upload to GitHub."
    if (-not (Get-Command winget -ErrorAction SilentlyContinue)) {
        Fail "winget was not found. Install $name yourself (search for it on the web), then run this again."
    }
    if (-not (Ask "Install $name now with winget?")) { Fail "Not installed. To install it yourself, run: winget install --id $wingetId -e" }
    winget install --id $wingetId -e --accept-source-agreements --accept-package-agreements
    Update-Path
    if (-not (Get-Command $command -ErrorAction SilentlyContinue)) {
        Fail "$name was installed but Windows has not picked it up yet. Close this window and run it again."
    }
}

Step 'Checking tools'
Ensure-Tool git 'Git.Git' 'Git'
Ensure-Tool gh 'GitHub.cli' 'GitHub CLI'
Write-Host 'Git and GitHub CLI are ready.'

Step 'Signing in to GitHub'
gh auth status --hostname github.com *> $null
if ($LASTEXITCODE -ne 0) {
    Write-Host 'Your browser will open. Copy the one-time code shown below into the GitHub page, then approve.'
    gh auth login --hostname github.com --git-protocol https --web
    if ($LASTEXITCODE -ne 0) { Fail 'Sign-in did not finish. Run this again to retry.' }
}
gh auth setup-git --hostname github.com *> $null
$login = (gh api user --jq .login 2>$null)
$userId = (gh api user --jq .id 2>$null)
if (-not $login) { Fail 'Could not read your GitHub account. Check your internet connection and run this again.' }
Write-Host "Signed in as $login."

Step 'Preparing the project'
if (-not (Test-Path (Join-Path $Root '.git'))) {
    git init -b main | Out-Null
    if ($LASTEXITCODE -ne 0) { Fail 'git init failed.' }
}
# Name each version after the GitHub account. The no-reply address keeps your real email private.
if (-not (git config user.name)) { git config user.name $login }
if (-not (git config user.email)) { git config user.email "$userId+$login@users.noreply.github.com" }

git add -A
if ($LASTEXITCODE -ne 0) { Fail 'Could not prepare the files (git add failed).' }

# Safety check: never upload secrets or database copies.
$files = @(git diff --cached --name-only)
$badNames = $files | Where-Object {
    $_ -match '(^|/)\.env$' -or $_ -match '\.(pem|key|p12|pfx|sql\.gz|dump)$' -or $_ -match '(^|/)id_(rsa|ed25519)' -or
    $_ -match 'teacher-signup-code' -or $_ -match 'server\.json$' -or $_ -match '(^|/)import\.sql$'
}
$badContent = @(git grep --cached -I -l -E 'gsk_[A-Za-z0-9]{20,}|sk-[A-Za-z0-9_-]{20,}|ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|BEGIN [A-Z ]*PRIVATE KEY' 2>$null)
$problems = @($badNames) + $badContent | Where-Object { $_ } | Sort-Object -Unique
if ($problems.Count -gt 0) {
    git reset -q
    Write-Host 'These files look like they contain a password, key or database copy:' -ForegroundColor Yellow
    $problems | ForEach-Object { Write-Host "  $_" -ForegroundColor Yellow }
    Fail 'Nothing was uploaded. Move these files out of the project folder (or add them to .gitignore) and run this again.'
}
$tooBig = $files | Where-Object { (Test-Path $_) -and (Get-Item $_).Length -gt 50MB }
if ($tooBig) {
    git reset -q
    Fail ("These files are too big for GitHub (over 50 MB):`n  " + ($tooBig -join "`n  "))
}

$hasCommits = $true
git rev-parse --verify HEAD *> $null
if ($LASTEXITCODE -ne 0) { $hasCommits = $false }

if ($files.Count -gt 0) {
    Write-Host "$($files.Count) file(s) to upload."
    if (-not $hasCommits) {
        Write-Host 'First upload. Folders such as node_modules, build output and _v1_removed are left out (see .gitignore).'
        if (-not (Ask 'Upload these files?')) { git reset -q; Fail 'Cancelled. Nothing was uploaded.' }
    }
    if (-not $Message) {
        if ($hasCommits) { $Message = Read-Host 'Describe this change in a few words (Enter for "Update")' }
        if (-not $Message) { $Message = if ($hasCommits) { 'Update' } else { 'First version of N.O.V.A. LearnAI' } }
    }
    git commit -q -m $Message
    if ($LASTEXITCODE -ne 0) { Fail 'Saving the version failed (git commit).' }
} else {
    Write-Host 'No changes since the last upload.'
}

Step 'Uploading'
$remote = (git remote get-url origin 2>$null)
if (-not $remote) {
    gh repo view "$login/$RepoName" --json url *> $null
    if ($LASTEXITCODE -eq 0) {
        if (-not (Ask "You already have a repository called $RepoName. Upload into it?")) {
            Fail 'Cancelled. Run again with a different name, e.g.: .\upload-github.ps1 -RepoName my-lms'
        }
        git remote add origin "https://github.com/$login/$RepoName.git"
    } else {
        $visibility = '--public'
        if (-not (Ask 'Make the repository public, so anyone (e.g. on LinkedIn) can see the code?')) { $visibility = '--private' }
        gh repo create $RepoName $visibility --source . --remote origin `
            --description 'N.O.V.A. LearnAI: adaptive learning platform with an AI tutor and voice assistant (Spring Boot, MySQL, React)'
        if ($LASTEXITCODE -ne 0) { Fail 'Creating the repository on GitHub failed.' }
    }
}
git push -u origin main
if ($LASTEXITCODE -ne 0) { Fail 'Upload failed. If GitHub has changes you made on the website, run: git pull --rebase, then run this again.' }

$url = "https://github.com/$login/$RepoName"
Write-Host "`nDone. Your project is at: $url" -ForegroundColor Green
if (Ask 'Open it in your browser now?') { Start-Process $url }
