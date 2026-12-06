# Backs up the N.O.V.A. LearnAI database to Documents\CapiLearnAI backups with mysqldump.
# Called by the launcher before every start, and by "Backup database.bat".
# Keeps the 10 newest backups plus the newest one of each day for 30 days; older ones are deleted.
param(
    [int]$Port = 3307,
    [string]$Database = 'capilearnai',
    [string]$User = 'capilearn_user',
    [string]$Label = ''
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'db-tools.ps1')

$dump = Find-MySqlTool 'mysqldump'
if (-not $dump) {
    Write-Host 'mysqldump.exe was not found (it comes with MySQL Server, in its bin folder). No backup was made.' -ForegroundColor Yellow
    exit 3
}

New-Item -ItemType Directory -Force -Path $BackupRoot | Out-Null
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$name = if ($Label) { "capilearnai-$stamp-$Label.sql" } else { "capilearnai-$stamp.sql" }
$target = Join-Path $BackupRoot $name
$partial = "$target.partial"

$options = New-MySqlOptionFile $User (Get-DbPassword $User) $Port
try {
    $dumpArgs = @("--defaults-extra-file=$options", '--single-transaction', '--no-tablespaces',
                  '--default-character-set=utf8mb4', "--result-file=$partial")
    if ((Invoke-Native $dump @('--help')) -match 'set-gtid-purged') { $dumpArgs += '--set-gtid-purged=OFF' }
    $output = Invoke-Native $dump ($dumpArgs + $Database)
    $dumpExit = $LASTEXITCODE
} finally {
    # Always remove the file holding the password, whatever happened above.
    Remove-Item -Force $options -ErrorAction SilentlyContinue
}
if ($dumpExit -ne 0) {
    if (Test-Path $partial) { Remove-Item -Force $partial }
    Write-Host "The backup failed: $($output -join ' ')" -ForegroundColor Red
    exit 1
}
Move-Item -Force $partial $target
$sizeKb = [math]::Ceiling((Get-Item $target).Length / 1KB)
Write-Host "Backup saved: $target ($sizeKb KB)"

# ---- retention: 10 newest, plus the newest of each day for the last 30 days
$keep = @{}
$all = Get-Backups
$all | Select-Object -First 10 | ForEach-Object { $keep[$_.FullName] = $true }
$all | Where-Object { $_.LastWriteTime -gt (Get-Date).AddDays(-30) } |
    Group-Object { $_.LastWriteTime.ToString('yyyy-MM-dd') } |
    ForEach-Object { $keep[($_.Group | Select-Object -First 1).FullName] = $true }
$removed = 0
foreach ($file in $all) {
    if (-not $keep.ContainsKey($file.FullName)) { Remove-Item -Force $file.FullName; $removed++ }
}
if ($removed -gt 0) { Write-Host "Removed $removed older backup(s)." }
exit 0
