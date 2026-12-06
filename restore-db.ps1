# Restores the N.O.V.A. LearnAI database from a backup made by backup-db.ps1 ("Restore database.bat").
# Stop N.O.V.A. LearnAI first. The current data is backed up before it is replaced.
param(
    [int]$Port = 3307,
    [string]$Database = 'capilearnai',
    [string]$User = 'capilearn_user'
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'db-tools.ps1')

function Stop-WithMessage($text, $color = 'Red') { Write-Host "`n$text" -ForegroundColor $color; exit 1 }

try {
    $r = Invoke-WebRequest -Uri 'http://localhost:8080/api/health' -UseBasicParsing -TimeoutSec 3
    if ($r.StatusCode -lt 500) { Stop-WithMessage 'N.O.V.A. LearnAI is running. Close the "N.O.V.A. LearnAI backend" window first, then try again.' }
} catch { }

$mysql = Find-MySqlTool 'mysql'
if (-not $mysql) { Stop-WithMessage 'mysql.exe was not found (it comes with MySQL Server, in its bin folder).' }

$backups = Get-Backups
if ($backups.Count -eq 0) { Stop-WithMessage "There are no backups in $BackupRoot yet." 'Yellow' }

Write-Host "Backups in $BackupRoot (newest first):`n"
for ($i = 0; $i -lt [math]::Min($backups.Count, 30); $i++) {
    $b = $backups[$i]
    Write-Host ('  {0,2}.  {1:ddd dd MMM yyyy  HH:mm}   {2,8:N0} KB   {3}' -f ($i + 1), $b.LastWriteTime, [math]::Ceiling($b.Length / 1KB), $b.Name)
}
$choice = Read-Host "`nNumber of the backup to restore (Enter to cancel)"
if (-not $choice) { Write-Host 'Cancelled. Nothing was changed.'; exit 0 }
$index = 0
if (-not [int]::TryParse($choice, [ref]$index) -or $index -lt 1 -or $index -gt [math]::Min($backups.Count, 30)) { Stop-WithMessage 'That is not one of the numbers above. Nothing was changed.' }
$chosen = $backups[$index - 1]

Write-Host ("`nThis replaces ALL current N.O.V.A. LearnAI data (accounts, courses, marks, chats) with the backup from {0:dd MMM yyyy HH:mm}." -f $chosen.LastWriteTime) -ForegroundColor Yellow
Write-Host 'Your current data is backed up first, so you can undo this by restoring that backup.'
if ((Read-Host 'Type RESTORE to continue') -cne 'RESTORE') { Write-Host 'Cancelled. Nothing was changed.'; exit 0 }

Write-Host "`nBacking up the current data first..."
& (Join-Path $PSScriptRoot 'backup-db.ps1') -Port $Port -Database $Database -User $User -Label 'before-restore'
if ($LASTEXITCODE -ne 0) { Stop-WithMessage 'Could not back up the current data, so nothing was restored.' }

$options = New-MySqlOptionFile $User (Get-DbPassword $User) $Port
$problem = $null
try {
    # Empty the database (tables that are not in the backup must not survive), then load the backup.
    $tables = Invoke-Native $mysql @("--defaults-extra-file=$options", '-N', '-e',
        "SELECT table_name FROM information_schema.tables WHERE table_schema = '$Database'")
    if ($LASTEXITCODE -ne 0) {
        $problem = "Could not read the current tables: $($tables -join ' '). Nothing was changed."
    } else {
        $tables = @($tables | Where-Object { $_ })
        if ($tables.Count -gt 0) {
            $drop = 'SET FOREIGN_KEY_CHECKS=0; DROP TABLE IF EXISTS ' + (($tables | ForEach-Object { '`' + $_ + '`' }) -join ', ') + '; SET FOREIGN_KEY_CHECKS=1;'
            $output = Invoke-Native $mysql @("--defaults-extra-file=$options", $Database, '-e', $drop)
            if ($LASTEXITCODE -ne 0) { $problem = "Could not clear the current tables: $($output -join ' '). Restore the 'before-restore' backup to be safe." }
        }
        if (-not $problem) {
            $source = $chosen.FullName.Replace('\', '/')
            $output = Invoke-Native $mysql @("--defaults-extra-file=$options", '--default-character-set=utf8mb4', $Database, '-e', "source $source")
            if ($LASTEXITCODE -ne 0) { $problem = "Loading the backup failed: $($output -join ' '). Restore the 'before-restore' backup to get your data back." }
        }
    }
} finally {
    # Always remove the file holding the password, whatever happened above.
    Remove-Item -Force $options -ErrorAction SilentlyContinue
}
if ($problem) { Stop-WithMessage $problem }
Write-Host "`nRestored $($chosen.Name). Start N.O.V.A. LearnAI again." -ForegroundColor Green
exit 0
