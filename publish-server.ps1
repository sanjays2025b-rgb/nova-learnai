# Publishes N.O.V.A. LearnAI to your free Oracle Cloud server ("Publish to server.bat").
# It checks and builds the app on this computer, uploads it over SSH, and installs or updates it on the server
# (deploy/server/deploy.sh). The first time it asks for the server's IP address and SSH key; the server then asks
# for your Groq API key and web address. Run it again whenever you change the app: students keep their data.
#
#   Publish to server.bat                         publish
#   publish-server.ps1 -ServerSettings            enter a different server IP address or key
#   publish-server.ps1 -Reconfigure               change the Groq key or the web address on the server
#   publish-server.ps1 -CopyData                  copy this laptop's courses, accounts and marks (only onto an empty server)
param([switch]$ServerSettings, [switch]$Reconfigure, [switch]$CopyData)

$ErrorActionPreference = 'Stop'
$Root       = Split-Path -Parent $MyInvocation.MyCommand.Path
$Store      = Join-Path $env:LOCALAPPDATA 'CapiLearnAI'
$ServerFile = Join-Path $Store 'server.json'
$KeyFile    = Join-Path $Store 'server-ssh.key'
$MavenBin   = Join-Path $HOME '.m2\wrapper\dists\apache-maven-3.9.16\0daed3be3ebd1c706f0e69e8b07c6b73f5cc4ea3dfce72a8d0ec2e849ca2ddb0\bin'
if (Test-Path $MavenBin) { $env:Path = "$MavenBin;$env:Path" }
$host.UI.RawUI.WindowTitle = 'N.O.V.A. LearnAI - publish to server'
New-Item -ItemType Directory -Force -Path $Store | Out-Null

function Step($text) { Write-Host "`n== $text" -ForegroundColor Cyan }
function Fail($text) { Write-Host "`n$text" -ForegroundColor Red; Read-Host 'Press Enter to close'; exit 1 }
function Need($exe, $hint) { if (-not (Get-Command $exe -ErrorAction SilentlyContinue)) { Fail "$exe was not found. $hint" } }

# ---- 0. Tools -------------------------------------------------------------------------------------------
Need 'ssh.exe' 'Turn on Windows "OpenSSH Client": Settings > System > Optional features > Add a feature.'
Need 'scp.exe' 'Turn on Windows "OpenSSH Client": Settings > System > Optional features > Add a feature.'
Need 'tar.exe' 'It comes with Windows 10 and 11; update Windows.'
Need 'mvn'     'Start N.O.V.A. LearnAI once with "Start NOVA LearnAI.bat" (it checks Java and Maven).'
Need 'npm'     'Install Node.js from https://nodejs.org (LTS).'

# ---- 1. Which server ------------------------------------------------------------------------------------
if ($ServerSettings -or -not (Test-Path $ServerFile) -or -not (Test-Path $KeyFile)) {
    Step 'Your Oracle server'
    Write-Host 'Find these on cloud.oracle.com > Compute > Instances > your instance:'
    do {
        $ip = (Read-Host '  Public IP address (for example 152.67.10.20)').Trim()
    } until ($ip -match '^\d{1,3}(\.\d{1,3}){3}$')
    $user = (Read-Host '  User name (press Enter for ubuntu)').Trim()
    if (-not $user) { $user = 'ubuntu' }
    Write-Host '  Now choose the PRIVATE key file you saved when you created the instance (ssh-key-....key).'
    Add-Type -AssemblyName System.Windows.Forms
    $dialog = New-Object System.Windows.Forms.OpenFileDialog
    $dialog.Title = 'Choose the private SSH key of your Oracle server (ssh-key-....key, not the .pub file)'
    $dialog.Filter = 'Private key (*.key;*.pem;*)|*.key;*.pem;*.*'
    $dialog.InitialDirectory = Join-Path $env:USERPROFILE 'Downloads'
    if ($dialog.ShowDialog() -ne [System.Windows.Forms.DialogResult]::OK) { Fail 'No key was chosen.' }
    if ($dialog.FileName -like '*.pub') { Fail 'That is the public key (.pub). Choose the private key file instead.' }
    # The saved copy is read-only for this account, so remove it before saving a new one.
    if (Test-Path $KeyFile) { Remove-Item -Force $KeyFile }
    Copy-Item -Force $dialog.FileName $KeyFile
    # OpenSSH refuses a key that other Windows accounts can read: keep it readable by this account only.
    icacls $KeyFile /inheritance:r | Out-Null
    icacls $KeyFile /grant:r "${env:USERNAME}:(R)" | Out-Null
    @{ host = $ip; user = $user } | ConvertTo-Json | Set-Content -Path $ServerFile -Encoding UTF8
    Write-Host "  Saved (the key is kept in $Store)."
}
$server = Get-Content $ServerFile -Raw | ConvertFrom-Json
$target = "$($server.user)@$($server.host)"
$sshOptions = @('-i', $KeyFile, '-o', 'StrictHostKeyChecking=accept-new', '-o', 'ServerAliveInterval=30', '-o', 'ConnectTimeout=20')

Step "Connecting to $target"
& ssh.exe @sshOptions -o BatchMode=yes $target 'echo connected' | Out-Host
if ($LASTEXITCODE -ne 0) {
    Fail ("Could not connect. Check the IP address and that you chose the right key, then run:`n" +
          "  publish-server.ps1 -ServerSettings`n" +
          "If the server was just created, wait two minutes and try again.")
}
& ssh.exe @sshOptions -o BatchMode=yes $target 'test -f /etc/nova/nova.env' | Out-Null
$firstTime = $LASTEXITCODE -ne 0

# ---- 2. Check and build on this computer ------------------------------------------------------------------
Step 'Checking the code (backend tests, frontend lint and build)'
& powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $Root 'run-tests.ps1') -IfChanged
if ($LASTEXITCODE -ne 0) { Fail 'The checks failed, so nothing was published. Fix the problem first (see above).' }

Step 'Building the app'
Push-Location (Join-Path $Root 'be')
try {
    mvn -q -B -DskipTests package
    if ($LASTEXITCODE -ne 0) { Fail 'Building the backend failed (see above).' }
} finally { Pop-Location }
$jar = Get-ChildItem (Join-Path $Root 'be\target') -Filter '*.jar' | Where-Object { $_.Name -notmatch 'original|plain' } |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $jar) { Fail 'The backend .jar was not found in be\target.' }
Push-Location (Join-Path $Root 'frontend')
try {
    if (-not (Test-Path node_modules)) { npm install; if ($LASTEXITCODE -ne 0) { Fail 'npm install failed (see above).' } }
    npm run build
    if ($LASTEXITCODE -ne 0) { Fail 'Building the website failed (see above).' }
} finally { Pop-Location }

$stage = Join-Path $env:TEMP ('nova-release-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Force -Path $stage | Out-Null
$archive = "$stage.tgz"
try {
    Copy-Item $jar.FullName (Join-Path $stage 'app.jar')
    Copy-Item -Recurse (Join-Path $Root 'frontend\dist') (Join-Path $stage 'site')
    Copy-Item (Join-Path $Root 'deploy\Dockerfile'), (Join-Path $Root 'deploy\docker-compose.yml') $stage
    Copy-Item -Recurse (Join-Path $Root 'deploy\server') (Join-Path $stage 'server')
    Set-Content -Path (Join-Path $stage 'VERSION') -Value ("published " + (Get-Date -Format 'yyyy-MM-dd HH:mm'))
    tar.exe -czf $archive -C $stage .
    if ($LASTEXITCODE -ne 0) { Fail 'Packing the release failed.' }
    $sizeMb = [math]::Round((Get-Item $archive).Length / 1MB, 1)

    # ---- 3. Optionally bring this laptop's data -----------------------------------------------------------
    $import = $null
    if ($firstTime -and -not $CopyData) {
        Write-Host ''
        $answer = Read-Host 'Copy the courses, accounts and marks from this laptop to the new server? (Y/N)'
        $CopyData = $answer -match '^[Yy]'
    }
    if ($CopyData) {
        Step 'Making a copy of this laptop''s database'
        & powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $Root 'backup-db.ps1') -Label 'for-server'
        if ($LASTEXITCODE -ne 0) { Fail 'Could not copy the database (see above). Is MySQL running?' }
        $backups = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'CapiLearnAI backups'
        $import = Get-ChildItem $backups -Filter '*-for-server.sql' | Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if (-not $import) { Fail 'The database copy was not found.' }
    }

    # ---- 4. Upload and install ----------------------------------------------------------------------------
    Step "Uploading ($sizeMb MB)"
    & scp.exe @sshOptions $archive "${target}:nova-release.tgz"
    if ($LASTEXITCODE -ne 0) { Fail 'Uploading failed. Check your internet connection and try again.' }
    if ($import) {
        & scp.exe @sshOptions $import.FullName "${target}:nova-import.sql"
        if ($LASTEXITCODE -ne 0) { Fail 'Uploading the database copy failed.' }
    }

    Step ($(if ($firstTime) { 'Installing on the server (the first time takes 5 to 10 minutes)' } else { 'Updating the server' }))
    $flag = $(if ($Reconfigure) { ' --reconfigure' } else { '' })
    $remote = @(
        'set -e',
        'sudo rm -rf /opt/nova/next',
        'sudo mkdir -p /opt/nova/next',
        'sudo tar -xzf ~/nova-release.tgz -C /opt/nova/next',
        'rm -f ~/nova-release.tgz',
        'sudo sed -i s/\\r$// /opt/nova/next/server/*.sh',
        'if [ -f ~/nova-import.sql ]; then sudo install -m 600 ~/nova-import.sql /opt/nova/import.sql; rm -f ~/nova-import.sql; fi',
        'sudo rm -rf /opt/nova/app.old',
        'if [ -d /opt/nova/app ]; then sudo mv /opt/nova/app /opt/nova/app.old; fi',
        'sudo mv /opt/nova/next /opt/nova/app',
        "sudo bash /opt/nova/app/server/deploy.sh$flag"
    ) -join '; '
    # -t: the server may ask questions (Groq key, web address) the first time.
    & ssh.exe @sshOptions -t $target $remote
    if ($LASTEXITCODE -ne 0) { Fail 'The server reported a problem (see above). Fix it and run "Publish to server.bat" again.' }
} finally {
    Remove-Item -Recurse -Force $stage -ErrorAction SilentlyContinue
    Remove-Item -Force $archive -ErrorAction SilentlyContinue
}

Write-Host "`nDone. Your students can use the address shown above from any phone or computer." -ForegroundColor Green
Write-Host 'To publish changes later, double-click "Publish to server.bat" again.'
Read-Host 'Press Enter to close'
