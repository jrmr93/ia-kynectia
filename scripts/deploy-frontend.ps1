$ErrorActionPreference = "Stop"

$remoteHost = "root@192.168.20.8"
$repoRoot = Split-Path -Parent $PSScriptRoot
$frontendDir = Join-Path $repoRoot "frontend"
$archive = Join-Path $env:TEMP "kynectia-frontend-deploy.tar.gz"

Write-Host "[1/3] Compilando Panel Web Admin (Vite)..." -ForegroundColor Cyan
Push-Location $frontendDir
try {
    npm run build
    if ($LASTEXITCODE -ne 0) { throw "Fallo npm run build en frontend." }

    Write-Host "[2/3] Empaquetando frontend/dist..." -ForegroundColor Cyan
    if (Test-Path $archive) { Remove-Item -Force $archive }
    tar -czf $archive -C dist .
    if ($LASTEXITCODE -ne 0) { throw "Fallo empaquetado tar." }
} finally {
    Pop-Location
}

Write-Host "[3/3] Subiendo a Proxmox ($remoteHost)..." -ForegroundColor Cyan
scp -o BatchMode=yes -o StrictHostKeyChecking=no $archive "${remoteHost}:/tmp/kynectia-frontend-deploy.tar.gz"
if ($LASTEXITCODE -ne 0) { throw "Fallo scp hacia $remoteHost." }

Write-Host "Publicando en Apache2 (/opt/kynectia/frontend)..." -ForegroundColor Cyan
ssh -o BatchMode=yes -o StrictHostKeyChecking=no $remoteHost "rm -rf /opt/kynectia/frontend/* && tar -xzf /tmp/kynectia-frontend-deploy.tar.gz -C /opt/kynectia/frontend && chown -R www-data:www-data /opt/kynectia/frontend && touch /opt/kynectia/frontend/index.html && rm -f /tmp/kynectia-frontend-deploy.tar.gz && curl -I -s http://127.0.0.1/ | head -n 1"
if ($LASTEXITCODE -ne 0) { throw "Fallo despliegue web en $remoteHost." }

Remove-Item -Force -ErrorAction SilentlyContinue $archive
Write-Host "[OK] Panel Web Admin publicado en http://192.168.20.8" -ForegroundColor Green
