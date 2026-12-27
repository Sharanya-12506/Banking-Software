# Opens an SSH tunnel to the live ManiVault MySQL on the Azure VM and keeps it open until you press Ctrl+C.
# While it runs, connect any MySQL client to 127.0.0.1:3307 as root (password: MYSQL_ROOT_PASSWORD in deploy/.env).
# Port 3307 is used because this laptop's own MySQL already uses 3306.
param([int]$LocalPort = 3307)

Write-Host "Live database tunnel open on 127.0.0.1:$LocalPort  (Ctrl+C to close)"
Write-Host "  mysql -h 127.0.0.1 -P $LocalPort -u root -p"
ssh -N -o ExitOnForwardFailure=yes -o ServerAliveInterval=30 -L "${LocalPort}:127.0.0.1:3306" azureuser@4.247.136.240
