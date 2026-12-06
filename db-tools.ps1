# Shared helpers for backup-db.ps1 and restore-db.ps1 (dot-sourced). Settings match start-capilearnai.ps1.

$Store      = Join-Path $env:LOCALAPPDATA 'CapiLearnAI'
$PassFile   = Join-Path $Store 'db-password.txt'
$BackupRoot = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'CapiLearnAI backups'

function Find-MySqlTool([string]$name) {
    $cmd = Get-Command "$name.exe" -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $roots = @("$env:ProgramFiles\MySQL", "${env:ProgramFiles(x86)}\MySQL", 'C:\xampp\mysql', "$env:ProgramFiles\MariaDB*")
    $found = foreach ($r in $roots) {
        if (Test-Path $r) { Get-ChildItem -Path $r -Recurse -Filter "$name.exe" -ErrorAction SilentlyContinue }
    }
    # Prefer MySQL Server's own copy over the one bundled with Workbench; newest version first.
    $best = $found | Sort-Object @{ Expression = { $_.FullName -like '*MySQL Server*' }; Descending = $true }, @{ Expression = 'FullName'; Descending = $true } |
        Select-Object -First 1
    if ($best) { return $best.FullName }
    return $null
}

# The MySQL password saved (encrypted) by the launcher, or asked for now if there is none.
function Get-DbPassword([string]$user) {
    if (Test-Path $PassFile) {
        $secure = Get-Content $PassFile | ConvertTo-SecureString
    } else {
        $secure = Read-Host "MySQL password for $user" -AsSecureString
    }
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
}

# A temporary MySQL option file, so the password is never on a command line. Delete it with Remove-Item when done.
function New-MySqlOptionFile([string]$user, [string]$password, [int]$port) {
    New-Item -ItemType Directory -Force -Path $Store | Out-Null
    $path = Join-Path $Store ('mysql-' + [guid]::NewGuid().ToString('N') + '.cnf')
    $escaped = $password.Replace('\', '\\').Replace('"', '\"')
    $text = "[client]`r`nuser=$user`r`npassword=`"$escaped`"`r`nhost=localhost`r`nport=$port`r`nprotocol=TCP`r`n"
    [IO.File]::WriteAllText($path, $text, (New-Object Text.UTF8Encoding($false)))
    return $path
}

# Runs a MySQL program and returns its output lines (stdout and stderr). Errors are reported through
# $LASTEXITCODE; Windows PowerShell would otherwise turn every stderr line into a script-stopping error.
function Invoke-Native([string]$exe, [string[]]$arguments) {
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $lines = & $exe @arguments 2>&1 | ForEach-Object { "$_" }
    } finally {
        $ErrorActionPreference = $previous
    }
    return @($lines)
}

function Get-Backups {
    if (-not (Test-Path $BackupRoot)) { return @() }
    return @(Get-ChildItem -Path $BackupRoot -Filter 'capilearnai-*.sql' -File | Sort-Object LastWriteTime -Descending)
}
