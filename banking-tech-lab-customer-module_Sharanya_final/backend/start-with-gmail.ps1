$ErrorActionPreference = 'Stop'

function Read-SecretText([string]$Prompt) {
    $secureValue = Read-Host $Prompt -AsSecureString
    try {
        return [System.Net.NetworkCredential]::new('', $secureValue).Password
    } finally {
        $secureValue.Dispose()
    }
}

# The Gmail host, port and sender come from application.properties. The App Password is never stored in the
# project: it is read from SMTP_PASSWORD, or prompted for here (input hidden). Other inherited overrides are cleared.
Remove-Item Env:SMTP_HOST, Env:SMTP_PORT, Env:SMTP_AUTH, Env:SMTP_STARTTLS, Env:SMTP_USERNAME, Env:SMTP_FROM -ErrorAction SilentlyContinue
if ([string]::IsNullOrWhiteSpace($env:SMTP_PASSWORD)) {
    $env:SMTP_PASSWORD = Read-SecretText 'Gmail App Password for the sender account (input hidden)'
}

$dbUser = $env:DB_USERNAME
if ([string]::IsNullOrWhiteSpace($dbUser)) {
    $dbUser = (Read-Host 'MySQL username [root]').Trim()
}
$env:DB_HOST = 'localhost'
$env:DB_USERNAME = if ([string]::IsNullOrWhiteSpace($dbUser)) { 'root' } else { $dbUser }
if ([string]::IsNullOrWhiteSpace($env:DB_PASSWORD)) {
    $env:DB_PASSWORD = Read-SecretText 'MySQL password (input hidden)'
}

# Keep a stable, random local signing key outside the repository so server
# restarts do not invalidate every browser token and no key is committed.
$secretDirectory = Join-Path $env:LOCALAPPDATA 'BankingTechnologyLab'
$secretPath = Join-Path $secretDirectory 'jwt-secret.txt'
if (-not (Test-Path -LiteralPath $secretPath)) {
    New-Item -ItemType Directory -Path $secretDirectory -Force | Out-Null
    $jwtBytes = [byte[]]::new(32)
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($jwtBytes) } finally { $rng.Dispose() }
    [System.IO.File]::WriteAllText($secretPath, [Convert]::ToBase64String($jwtBytes))
}
$env:JWT_SECRET = (Get-Content -LiteralPath $secretPath -Raw).Trim()

# Stop only this project's Spring Boot server. Leave any unrelated process on
# port 8080 untouched.
$listeners = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
foreach ($ownerId in ($listeners | Select-Object -ExpandProperty OwningProcess -Unique)) {
    $server = Get-CimInstance Win32_Process -Filter "ProcessId = $ownerId"
    if ($server.CommandLine -notmatch 'com\.example\.demo\.DemoApplication') {
        throw "Port 8080 is held by an unrecognized process (PID $ownerId); it was left running."
    }
    $launcher = Get-CimInstance Win32_Process -Filter "ProcessId = $($server.ParentProcessId)"
    if ($launcher.CommandLine -notlike '*spring-boot:run*') {
        throw 'The current Spring Boot launcher was not recognized; it was left running.'
    }
    Stop-Process -Id $server.ProcessId -Force
    Stop-Process -Id $launcher.ProcessId -Force
}

Set-Location $PSScriptRoot
$javaRoot = Join-Path (Split-Path -Parent $PSScriptRoot) '.tools\temurin21'
$javaHome = Get-ChildItem -LiteralPath $javaRoot -Directory | Select-Object -First 1 -ExpandProperty FullName
if ([string]::IsNullOrWhiteSpace($javaHome) -or -not (Test-Path (Join-Path $javaHome 'bin\java.exe'))) {
    throw 'The bundled Java 21 runtime was not found under .tools\temurin21.'
}
$env:JAVA_HOME = $javaHome
$env:Path = (Join-Path $javaHome 'bin') + ';' + $env:Path
Write-Host "Using bundled Java: $javaHome"
Write-Host 'Starting the backend with Gmail SMTP. Secret values will not be printed.'
& .\mvnw.cmd spring-boot:run
