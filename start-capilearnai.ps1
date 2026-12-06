# N.O.V.A. LearnAI launcher: starts MySQL-backed backend, frontend and (if installed) Ollama in their own windows.
# Settings below are not secrets. The MySQL password is asked for once and stored encrypted
# (Windows DPAPI, readable only by your Windows account) in %LOCALAPPDATA%\CapiLearnAI.
param([switch]$ForgetPassword, [switch]$NewTeacherCode)

$ErrorActionPreference = 'Stop'
$DbPort   = 3307
$DbName   = 'capilearnai'
$DbUser   = 'capilearn_user'
# AI model. Leave empty to use the default (qwen3). For faster answers, pull a smaller model
# (for example: ollama pull qwen3:4b) and put its name here, e.g. 'qwen3:4b'.
$OllamaModel = ''
# How many AI jobs (notes, quizzes, chat) run at once. 2 suits most laptops; use 1 if the AI runs out of
# memory, 3-4 on a strong graphics card. Teacher portal > AI check shows how fast each model is.
$AiJobs = 2
$Root     = Split-Path -Parent $MyInvocation.MyCommand.Path
$Store    = Join-Path $env:LOCALAPPDATA 'CapiLearnAI'
$PassFile = Join-Path $Store 'db-password.txt'
$JwtFile  = Join-Path $Store 'jwt-secret.txt'
# New teacher accounts need this code (so students can't make themselves teachers once the site is shared online).
# Made on first start; start with -NewTeacherCode to make a new one.
$CodeFile = Join-Path $Store 'teacher-signup-code.txt'
$MavenBin = Join-Path $HOME '.m2\wrapper\dists\apache-maven-3.9.16\0daed3be3ebd1c706f0e69e8b07c6b73f5cc4ea3dfce72a8d0ec2e849ca2ddb0\bin'

function Step($text) { Write-Host "`n== $text" -ForegroundColor Cyan }
function Fail($text) { Write-Host "`n$text" -ForegroundColor Red; Read-Host 'Press Enter to close'; exit 1 }
function Test-Url($url) {
    try { $r = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3; return $r.StatusCode -lt 500 } catch { return $false }
}

New-Item -ItemType Directory -Force -Path $Store | Out-Null
if ($ForgetPassword -and (Test-Path $PassFile)) { Remove-Item $PassFile; Write-Host 'Saved password removed.' }

# ---- 1. Retire obsolete files (moved, not deleted) -------------------------------------
$obsolete = @(
    # renamed to "Start NOVA LearnAI.bat"
    'Start CapiLearnAI.bat',
    # replaced by ChatStream.java (Server-Sent Events or NDJSON)
    'be\src\main\java\com\capilearnai\assistant\SseWriter.java',
    # replaced by Flyway (db\migration) and LegacySchemaUpgrader
    'be\src\main\java\com\capilearnai\config\SchemaInitializer.java',
    'be\src\test\java\com\capilearnai\config\SchemaInitializerTest.java',
    'be\src\main\resources\db\schema.sql',
    'be\src\main\java\com\capilearnai\assistant\llm\LlmClient.java',
    'be\src\main\java\com\capilearnai\assistant\llm\LlmUnavailableException.java',
    'be\src\main\java\com\capilearnai\assistant\llm\OllamaClient.java',
    'be\src\main\java\com\capilearnai\catalog\Course.java',
    'be\src\main\java\com\capilearnai\catalog\CourseRepository.java',
    'be\src\main\java\com\capilearnai\catalog\LearningContent.java',
    'be\src\main\java\com\capilearnai\catalog\LearningContentRepository.java',
    'be\src\main\java\com\capilearnai\catalog\Quiz.java',
    'be\src\main\java\com\capilearnai\catalog\QuizRepository.java',
    'be\src\main\java\com\capilearnai\catalog\AnswerOption.java',
    'be\src\main\java\com\capilearnai\catalog\CourseModule.java',
    'be\src\main\java\com\capilearnai\catalog\CourseModuleRepository.java',
    'be\src\main\java\com\capilearnai\catalog\Question.java',
    'be\src\main\java\com\capilearnai\catalog\QuestionRepository.java',
    'be\src\main\java\com\capilearnai\catalog\Topic.java',
    'be\src\main\java\com\capilearnai\catalog\TopicRepository.java',
    'be\src\main\java\com\capilearnai\learning\domain\Audience.java',
    'be\src\main\java\com\capilearnai\learning\domain\ContentTier.java',
    'be\src\main\java\com\capilearnai\learning\domain\TierPolicy.java',
    'be\src\main\java\com\capilearnai\learning\persistence\ContentCompletion.java',
    'be\src\main\java\com\capilearnai\learning\persistence\ContentCompletionRepository.java',
    'be\src\main\java\com\capilearnai\learning\web\CourseController.java',
    'be\src\main\java\com\capilearnai\learning\web\QuizController.java',
    'be\src\main\resources\db\data.sql',
    'be\src\test\java\com\capilearnai\learning\domain\TierPolicyTest.java',
    'be\src\test\java\com\capilearnai\learning\web\QuizControllerTest.java',
    'be\tools\course_content.py',
    'be\tools\generate_seed.py',
    'frontend\src\pages\Dashboard.jsx'
)
$moved = 0
foreach ($rel in $obsolete) {
    $src = Join-Path $Root $rel
    if (Test-Path $src) {
        $dst = Join-Path (Join-Path $Root '_v1_removed') $rel
        New-Item -ItemType Directory -Force -Path (Split-Path -Parent $dst) | Out-Null
        Move-Item -Force $src $dst
        $moved++
    }
}
foreach ($dir in @('be\src\main\java\com\capilearnai\catalog', 'be\tools', 'be\src\main\java\com\capilearnai\assistant\llm')) {
    $p = Join-Path $Root $dir
    if ((Test-Path $p) -and -not (Get-ChildItem $p -Recurse -File)) { Remove-Item -Recurse $p }
}
if ($moved -gt 0) { Step "Moved $moved obsolete files to _v1_removed (safe to delete later)" }

# ---- 2. Tools -----------------------------------------------------------------------------
Step 'Checking Java, Maven and Node'
if (Test-Path $MavenBin) { $env:Path = "$MavenBin;$env:Path" }
if (-not (Get-Command java -ErrorAction SilentlyContinue)) { Fail 'Java was not found. Install JDK 21 and try again.' }
if (-not (Get-Command mvn -ErrorAction SilentlyContinue))  { Fail "Maven was not found (looked in $MavenBin and PATH)." }
if (-not (Get-Command npm -ErrorAction SilentlyContinue))  { Fail 'Node.js/npm was not found. Install Node 20+ and try again.' }

# ---- 2a. Restart: close a N.O.V.A. LearnAI that is already running ------------------------------
Step 'Stopping an earlier N.O.V.A. LearnAI, if one is running'
# Only the windows this launcher opened: their command line sets the title 'N.O.V.A. LearnAI backend' or 'N.O.V.A. LearnAI frontend'.
$old = @(Get-CimInstance Win32_Process -Filter "Name='powershell.exe'" | Where-Object {
    $_.ProcessId -ne $PID -and $_.CommandLine -match "WindowTitle='(CapiLearnAI|N\.O\.V\.A\. LearnAI) (backend|frontend)'"
})
foreach ($p in $old) { cmd.exe /c "taskkill /PID $($p.ProcessId) /T /F >nul 2>&1" }
if ($old.Count -gt 0) {
    Write-Host "Stopped $($old.Count) old N.O.V.A. LearnAI window(s)."
    $deadline = (Get-Date).AddSeconds(20)
    while ((Test-Url 'http://localhost:8080/api/health') -and (Get-Date) -lt $deadline) { Start-Sleep -Seconds 1 }
} else {
    Write-Host 'Nothing to stop.'
}

# ---- 2b. Automatic checks when the code changed ------------------------------------------
Step 'Checking the code (runs only when it changed since the last passing run)'
& powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $Root 'run-tests.ps1') -IfChanged
if ($LASTEXITCODE -ne 0) {
    Write-Host "`nSome checks failed (see above). Running the app may show the same problems." -ForegroundColor Yellow
    $answer = Read-Host 'Start N.O.V.A. LearnAI anyway? (y/N)'
    if ($answer -notmatch '^(y|yes)$') { exit 1 }
}

# ---- 3. Secrets (asked once, stored encrypted for this Windows user only) ------------------
if (Test-Path $PassFile) {
    $secure = Get-Content $PassFile | ConvertTo-SecureString
} else {
    $secure = Read-Host "MySQL password for $DbUser" -AsSecureString
    $secure | ConvertFrom-SecureString | Set-Content $PassFile
    Write-Host "Saved (encrypted) in $Store. To change it, double-click 'Reset saved password.bat'."
}
$bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try { $plain = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }

if (-not (Test-Path $JwtFile)) {
    $bytes = New-Object byte[] 48
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    [Convert]::ToBase64String($bytes) | ConvertTo-SecureString -AsPlainText -Force | ConvertFrom-SecureString | Set-Content $JwtFile
}
$jb = [Runtime.InteropServices.Marshal]::SecureStringToBSTR((Get-Content $JwtFile | ConvertTo-SecureString))
try { $jwt = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($jb) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($jb) }

# Child windows inherit these for this session only.
$env:DB_URL      = "jdbc:mysql://localhost:$DbPort/$DbName" + '?createDatabaseIfNotExist=true&useUnicode=true&characterEncoding=utf8&connectionTimeZone=UTC'
$env:DB_USERNAME = $DbUser
$env:DB_PASSWORD = $plain
$env:JWT_SECRET  = $jwt
if ($OllamaModel) { $env:OLLAMA_MODEL = $OllamaModel }
$env:AI_PARALLEL_JOBS = "$AiJobs"
if ($NewTeacherCode -or -not (Test-Path $CodeFile)) {
    $alphabet = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'
    $bytes = New-Object byte[] 8
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    $chars = $bytes | ForEach-Object { $alphabet[$_ % $alphabet.Length] }
    Set-Content -Path $CodeFile -Value ((-join $chars[0..3]) + '-' + (-join $chars[4..7]))
}
$TeacherCode = (Get-Content $CodeFile -Raw).Trim()
$env:TEACHER_SIGNUP_CODE = $TeacherCode

# ---- 3b. MySQL reachable? ---------------------------------------------------------------------
Step "Checking MySQL on port $DbPort"
$tcp = New-Object Net.Sockets.TcpClient
try { $tcp.Connect('localhost', $DbPort); Write-Host 'MySQL is running.' }
catch { Fail "MySQL is not running on port $DbPort. Start it (Win+R, services.msc, right-click the MySQL service, Start; or Start in the XAMPP Control Panel), then run this again." }
finally { $tcp.Close() }

# ---- 3c. Backup before starting (schema upgrades run when the backend starts) -------------------
Step 'Backing up the database'
& (Join-Path $Root 'backup-db.ps1') -Port $DbPort -Database $DbName -User $DbUser
if ($LASTEXITCODE -ne 0) { Write-Host 'No backup was made this time (see above). The app will still start.' -ForegroundColor Yellow }

# ---- 4. Ollama ------------------------------------------------------------------------------
Step 'AI (Ollama)'
if (Test-Url 'http://localhost:11434/api/tags') {
    Write-Host 'Ollama is already running.'
    Write-Host "  (If AI jobs queue up: quit Ollama from the taskbar tray and start N.O.V.A. LearnAI again, so Ollama starts with $AiJobs parallel slots.)"
} elseif (Get-Command ollama -ErrorAction SilentlyContinue) {
    # Let Ollama answer $AiJobs requests side by side and keep the model loaded between students.
    $env:OLLAMA_NUM_PARALLEL = "$AiJobs"
    $env:OLLAMA_KEEP_ALIVE   = '30m'
    Start-Process ollama -ArgumentList 'serve' -WindowStyle Minimized
    Write-Host "Started Ollama (minimised window, $AiJobs jobs at once)."
} else {
    Write-Host 'Ollama not found: the app works, but AI quizzes and personalised notes will say the AI is offline.' -ForegroundColor Yellow
}

# ---- 5. Backend -------------------------------------------------------------------------------
Step 'Starting the backend (first start compiles; about a minute)'
if (Test-Url 'http://localhost:8080/api/health') { Fail 'Another program is using port 8080. Close it and start again.' }
$be = Join-Path $Root 'be'
$failFlag = Join-Path $Store 'backend-failed.flag'
if (Test-Path $failFlag) { Remove-Item $failFlag }
$beCmd = "`$host.UI.RawUI.WindowTitle='N.O.V.A. LearnAI backend'; mvn clean spring-boot:run; if (`$LASTEXITCODE -ne 0) { New-Item -ItemType File -Force -Path '$failFlag' | Out-Null }"
Start-Process powershell -WorkingDirectory $be -ArgumentList '-NoExit', '-Command', $beCmd
$env:DB_PASSWORD = $null
$deadline = (Get-Date).AddMinutes(5)
$hint = 'Read the error in the "N.O.V.A. LearnAI backend" window. If it says "Access denied for user", the saved MySQL password is wrong: double-click "Reset saved password.bat", then start again.'
while (-not (Test-Url 'http://localhost:8080/api/health')) {
    if (Test-Path $failFlag) { Fail "The backend stopped with an error. $hint" }
    if ((Get-Date) -gt $deadline) { Fail "The backend did not start within 5 minutes. $hint" }
    Start-Sleep -Seconds 3
    Write-Host '.' -NoNewline
}
Write-Host "`nBackend is up on http://localhost:8080" -ForegroundColor Green

# ---- 6. Frontend -----------------------------------------------------------------------------
Step 'Starting the frontend'
$fe = Join-Path $Root 'frontend'
$cmd = "`$host.UI.RawUI.WindowTitle='N.O.V.A. LearnAI frontend'; if (-not (Test-Path node_modules)) { npm install }; npm run dev"
Start-Process powershell -WorkingDirectory $fe -ArgumentList '-NoExit', '-Command', $cmd
$deadline = (Get-Date).AddMinutes(5)
while (-not (Test-Url 'http://localhost:5173')) {
    if ((Get-Date) -gt $deadline) { Fail 'The frontend did not start within 5 minutes. Read the error in the "N.O.V.A. LearnAI frontend" window.' }
    Start-Sleep -Seconds 2
    Write-Host '.' -NoNewline
}
Start-Process 'http://localhost:5173'
Write-Host "`nN.O.V.A. LearnAI is running: http://localhost:5173" -ForegroundColor Green
Write-Host "Teacher sign-up code (needed to create teacher accounts): $TeacherCode" -ForegroundColor Yellow
Write-Host 'To let students in from their own phones and PCs, double-click "Share online.bat".'
Write-Host 'To stop it, close the "N.O.V.A. LearnAI backend" and "N.O.V.A. LearnAI frontend" windows. Starting again restarts it.'
Start-Sleep -Seconds 15
