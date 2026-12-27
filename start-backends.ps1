# ManiVault: starts the whole project (Kafka, MySQL check, four backends, the frontends).
#   Customer service   http://localhost:8080
#   Calculator         http://localhost:8082
#   Product service    http://localhost:8083
#   FD service         http://localhost:8081   (the portal and FD pages expect this port)
#   ManiVault portal   http://localhost:4200  (all screens: FD, reports, operations, calculator)
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$logs = Join-Path $root 'logs'; New-Item -ItemType Directory -Force -Path $logs | Out-Null
$grp = Join-Path $root 'Group6_FD_ProductPricing_Integrated\Group6_FD_ProductPricing_Integrated'
$cust = Join-Path $root 'banking-tech-lab-customer-module_Sharanya_final\backend'
$portal = Join-Path $root 'banking-tech-lab-customer-module_Sharanya_final\frontend'
$fd = Join-Path $root 'FD-Module-main\backend\fdservice'
$fdPages = Join-Path $root 'FD-Module-main\frontend'
$calcWeb = Join-Path $grp 'banking-frontend'

# 1. Shared secret: the plain value for the product and calculator services, its Base64 form for the
#    customer and FD services (their JWT code reads a Base64 secret as the same key bytes).
$secrets = Join-Path $grp 'local-config\dev-secrets.properties'
$raw = (Select-String -Path $secrets -Pattern '^calculator.jwt.secret=').Line.Split('=', 2)[1]
$b64 = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($raw))

# Gmail sender for the customer service's OTP emails (Gmail App Password, kept in the same untracked file).
$smtpUser = Select-String -Path $secrets -Pattern '^smtp.username='
$smtpPass = Select-String -Path $secrets -Pattern '^smtp.password='
if ($smtpUser -and $smtpPass) {
  $env:SMTP_USERNAME = $smtpUser.Line.Split('=', 2)[1]; $env:APP_MAIL_FROM = $env:SMTP_USERNAME
  $env:SMTP_PASSWORD = $smtpPass.Line.Split('=', 2)[1]
} else { 'no smtp.username/smtp.password in local-config: OTP emails cannot be sent' }

# 2. MySQL (started by hand on this laptop, not a Windows service).
$mysqld = 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysqld.exe'
if (-not (Get-Process mysqld -ErrorAction SilentlyContinue)) {
  Start-Process -FilePath $mysqld -ArgumentList '--no-defaults', '--datadir="C:\ProgramData\MySQL\MySQL Server 8.4\data"', '--port=3306', '--console' -WindowStyle Minimized -RedirectStandardOutput (Join-Path $logs 'mysql.log') -RedirectStandardError (Join-Path $logs 'mysql.err.log')
  Start-Sleep -Seconds 20
}

# 3. Kafka (Docker): start the broker container if it is stopped.
$docker = "$env:ProgramFiles\Docker\Docker\resources\bin\docker.exe"
if (Test-Path $docker) {
  $state = (& $docker inspect -f '{{.State.Running}}' mv-kafka 2>$null)
  if ($state -ne 'true') { & $docker start mv-kafka 2>$null | Out-Null; 'kafka container started' } else { 'kafka already running' }
}

function Start-Svc($name, $file, $argList, $wd) {
  $p = @{ FilePath = $file; WorkingDirectory = $wd; WindowStyle = 'Minimized'; RedirectStandardOutput = (Join-Path $logs "$name.log"); RedirectStandardError = (Join-Path $logs "$name.err.log") }
  if ($argList) { $p.ArgumentList = $argList }
  Start-Process @p | Out-Null
  "started $name"
}

# 4. Backends. Environment variables carry the settings (they override each service's own config file).
$env:DB_USERNAME = 'root'; $env:DB_PASSWORD = 'root'; $env:INITIAL_ADMIN_PASSWORD = 'Admin@12345'
$env:APP_MAIL_MODE = 'smtp';$env:INTERNAL_API_KEY = 'dev-internal-key'; $env:KAFKA_BOOTSTRAP_SERVERS = 'localhost:9092'
$env:JWT_SECRET = $raw
Start-Svc 'product' (Join-Path $grp 'start-product-service.cmd') $null $grp
Start-Svc 'calculator' (Join-Path $grp 'start-calculator-service.cmd') $null $grp
$env:JWT_SECRET = $b64
Start-Svc 'customer' (Join-Path $cust 'mvnw.cmd') @('spring-boot:run') $cust
$env:JWT_SECRET = $b64; $env:SPRING_DATASOURCE_PASSWORD = 'root'; $env:SERVER_PORT = '8081'
Start-Svc 'fd' (Join-Path $fd 'mvnw.cmd') @('spring-boot:run') $fd
Remove-Item Env:SERVER_PORT, Env:SPRING_DATASOURCE_PASSWORD -ErrorAction SilentlyContinue

# 5. Frontend: one Angular app, the portal.
Start-Svc 'portal' 'npx.cmd' @('ng','serve','--port','4200') $portal

'Everything requested. Give the backends about a minute, then open http://localhost:4200'
