$ErrorActionPreference = "Stop"

$remoteHost = "root@192.168.20.8"
$repoRoot = Split-Path -Parent $PSScriptRoot
$backendDir = Join-Path $repoRoot "backend"
$archive = Join-Path $env:TEMP "kynectia-backend-deploy.tar.gz"

Write-Host "[1/3] Compilando Backend TypeScript..." -ForegroundColor Cyan
Push-Location $backendDir
try {
    npm run build
    if ($LASTEXITCODE -ne 0) { throw "Fallo npm run build en backend." }

    Write-Host "[2/3] Empaquetando dist, package.json, package-lock.json y migrations..." -ForegroundColor Cyan
    if (Test-Path $archive) { Remove-Item -Force $archive }
    tar -czf $archive dist package.json package-lock.json migrations
    if ($LASTEXITCODE -ne 0) { throw "Fallo empaquetado tar." }
} finally {
    Pop-Location
}

Write-Host "[3/3] Subiendo a Proxmox ($remoteHost)..." -ForegroundColor Cyan
scp -o BatchMode=yes -o StrictHostKeyChecking=no $archive "${remoteHost}:/tmp/kynectia-backend-deploy.tar.gz"
if ($LASTEXITCODE -ne 0) { throw "Fallo scp hacia $remoteHost." }

Write-Host "Desplegando y reiniciando kynectia-backend.service..." -ForegroundColor Cyan
ssh -o BatchMode=yes -o StrictHostKeyChecking=no $remoteHost "cd /opt/kynectia/backend && tar -xzf /tmp/kynectia-backend-deploy.tar.gz && rm -f /tmp/kynectia-backend-deploy.tar.gz && npm ci --omit=dev --no-audit --no-fund && systemctl restart kynectia-backend && sleep 1 && curl -s http://127.0.0.1:4000/api/health"
if ($LASTEXITCODE -ne 0) { throw "Fallo despliegue remoto en $remoteHost." }

Remove-Item -Force -ErrorAction SilentlyContinue $archive
Write-Host "`n[OK] Backend desplegado y activo en http://192.168.20.8:4000" -ForegroundColor Green
