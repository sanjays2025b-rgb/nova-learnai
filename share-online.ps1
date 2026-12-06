# Puts the running N.O.V.A. LearnAI site on the internet through a Cloudflare quick tunnel, so students can open it
# from their own phones and PCs at an https:// address. No Cloudflare account, router change or domain needed.
# Keep this window open while students use the site: closing it stops sharing. The address is new each time.
param([int]$Port = 8080)

$ErrorActionPreference = 'Stop'
$Root  = Split-Path -Parent $MyInvocation.MyCommand.Path
$Store = Join-Path $env:LOCALAPPDATA 'CapiLearnAI'
$host.UI.RawUI.WindowTitle = 'N.O.V.A. LearnAI - shared online'

function Step($text) { Write-Host "`n== $text" -ForegroundColor Cyan }
function Fail($text) { Write-Host "`n$text" -ForegroundColor Red; Read-Host 'Press Enter to close'; exit 1 }
function Test-Url($url) {
    try { $r = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 5; return $r.StatusCode -lt 500 } catch { return $false }
}
# The tunnel writes its log while we read it, so open it allowing that.
function Read-Shared($path) {
    if (-not (Test-Path $path)) { return '' }
    try {
        $stream = [IO.File]::Open($path, 'Open', 'Read', 'ReadWrite')
        try { return (New-Object IO.StreamReader($stream)).ReadToEnd() } finally { $stream.Dispose() }
    } catch { return '' }
}
function Find-Cloudflared {
    $cmd = Get-Command cloudflared -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $candidates = @(Join-Path $env:LOCALAPPDATA 'Microsoft\WinGet\Links\cloudflared.exe')
    if ($env:ProgramFiles) { $candidates += Join-Path $env:ProgramFiles 'cloudflared\cloudflared.exe' }
    if (${env:ProgramFiles(x86)}) { $candidates += Join-Path ${env:ProgramFiles(x86)} 'cloudflared\cloudflared.exe' }
    $packages = Join-Path $env:LOCALAPPDATA 'Microsoft\WinGet\Packages'
    if (Test-Path $packages) {
        $candidates += Get-ChildItem $packages -Recurse -Filter cloudflared.exe -ErrorAction SilentlyContinue |
            Select-Object -ExpandProperty FullName
    }
    foreach ($c in $candidates) { if ($c -and (Test-Path $c)) { return $c } }
    return $null
}

# ---- 1. N.O.V.A. LearnAI running? -------------------------------------------------------------------
Step 'Checking N.O.V.A. LearnAI is running'
if (-not (Test-Url "http://localhost:$Port/api/health")) {
    Fail 'N.O.V.A. LearnAI is not running. Double-click "Start NOVA LearnAI.bat", wait until the site opens, then run this again.'
}
Write-Host 'It is running.'

# ---- 2. cloudflared ------------------------------------------------------------------------------
Step 'Checking Cloudflare Tunnel (cloudflared)'
$cloudflared = Find-Cloudflared
if (-not $cloudflared) {
    Write-Host 'cloudflared is not installed. It is the free Cloudflare program that gives this computer a public https address.'
    if (Get-Command winget -ErrorAction SilentlyContinue) {
        $answer = Read-Host 'Install it now with winget? (Y/N)'
        if ($answer -notmatch '^[Yy]') { Fail 'Not installed. To install it yourself, run: winget install --id Cloudflare.cloudflared -e' }
        winget install --id Cloudflare.cloudflared -e --accept-source-agreements --accept-package-agreements
        $cloudflared = Find-Cloudflared
        if (-not $cloudflared) { Fail 'Installed. Close this window and double-click "Share online.bat" again (a new window can see the new program).' }
    } else {
        Fail 'Install cloudflared from https://github.com/cloudflare/cloudflared/releases/latest (the Windows .msi), then run this again.'
    }
}
Write-Host "Using $cloudflared"
foreach ($name in 'config.yml', 'config.yaml') {
    $config = Join-Path $HOME ".cloudflared\$name"
    if (Test-Path $config) {
        Fail "Quick tunnels don't start while $config exists. Rename it (for example to $name.bak), then run this again."
    }
}

# ---- 3. Build the website so the backend can serve it on one address ------------------------------
Step 'Building the website (about half a minute)'
Push-Location (Join-Path $Root 'frontend')
try {
    if (-not (Test-Path node_modules)) { npm install; if ($LASTEXITCODE -ne 0) { Fail 'npm install failed (see above).' } }
    npm run build
    if ($LASTEXITCODE -ne 0) { Fail 'Building the website failed (see above).' }
} finally {
    Pop-Location
}
try { $page = (Invoke-WebRequest -Uri "http://localhost:$Port/" -UseBasicParsing -TimeoutSec 5).Content } catch { $page = '' }
if ($page -notmatch 'id="root"') {
    Fail 'The backend is not serving the website yet. Close the "N.O.V.A. LearnAI backend" and "N.O.V.A. LearnAI frontend" windows, double-click "Start NOVA LearnAI.bat", then run this again.'
}

# ---- 4. Open the tunnel ------------------------------------------------------------------------
Step 'Opening the public address'
New-Item -ItemType Directory -Force -Path $Store | Out-Null
$log = Join-Path $Store 'tunnel.log'
$out = Join-Path $Store 'tunnel-output.log'
foreach ($f in $log, $out) { if (Test-Path $f) { Remove-Item $f } }
$tunnel = Start-Process -FilePath $cloudflared -ArgumentList 'tunnel', '--no-autoupdate', '--url', "http://localhost:$Port" `
    -NoNewWindow -PassThru -RedirectStandardError $log -RedirectStandardOutput $out
try {
    $url = $null
    $connected = $false
    $deadline = (Get-Date).AddSeconds(90)
    while (-not ($url -and $connected)) {
        if ($tunnel.HasExited) {
            Write-Host (Read-Shared $log) -ForegroundColor DarkGray
            Fail 'The tunnel stopped (see its messages above). Check the internet connection and try again.'
        }
        if ((Get-Date) -gt $deadline) {
            Write-Host (Read-Shared $log) -ForegroundColor DarkGray
            Fail 'No public address after 90 seconds (see the messages above). Check the internet connection and try again.'
        }
        $text = Read-Shared $log
        if (-not $url) {
            # Error messages can mention Cloudflare's own api.trycloudflare.com; that is not our address.
            $url = [regex]::Matches($text, 'https://[a-z0-9-]+\.trycloudflare\.com') | ForEach-Object { $_.Value } |
                Where-Object { $_ -ne 'https://api.trycloudflare.com' } | Select-Object -First 1
        }
        if ($text -match 'Registered tunnel connection') { $connected = $true }
        Start-Sleep -Milliseconds 500
        Write-Host '.' -NoNewline
    }
    try { Set-Clipboard -Value $url; $copied = ' (copied)' } catch { $copied = '' }
    $codeFile = Join-Path $Store 'teacher-signup-code.txt'
    $teacherCode = if (Test-Path $codeFile) { (Get-Content $codeFile -Raw).Trim() } else { '' }

    Write-Host ''
    Write-Host ''
    Write-Host '  ==================================================================' -ForegroundColor Green
    Write-Host '   N.O.V.A. LearnAI is online. Send this address to your students:' -ForegroundColor Green
    Write-Host ''
    Write-Host "      $url$copied" -ForegroundColor White
    Write-Host ''
    if ($teacherCode) { Write-Host "   Teacher sign-up code (for new teachers only): $teacherCode" -ForegroundColor Yellow }
    Write-Host '   If it does not open at once, wait half a minute and refresh.'
    Write-Host '   KEEP THIS WINDOW OPEN. Closing it stops sharing.' -ForegroundColor Yellow
    Write-Host '   Next time you share, the address will be different.'
    Write-Host '  ==================================================================' -ForegroundColor Green
    Write-Host ''

    while (-not $tunnel.HasExited) {
        Start-Sleep -Seconds 5
        if (-not (Test-Url "http://localhost:$Port/api/health")) {
            Write-Host "$(Get-Date -Format t)  N.O.V.A. LearnAI itself is not answering: students will see errors until it is started again." -ForegroundColor Red
            Start-Sleep -Seconds 25
        }
    }
    Write-Host (Read-Shared $log) -ForegroundColor DarkGray
    Fail 'The tunnel stopped, so the site is no longer online. Run "Share online.bat" again to share it (the address will change).'
} finally {
    if ($tunnel -and -not $tunnel.HasExited) { Stop-Process -Id $tunnel.Id -Force -ErrorAction SilentlyContinue }
}
