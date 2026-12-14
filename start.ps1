# Starts the backend, waits until it answers, then runs the frontend dev server (Windows).
# Ctrl+C stops both. Backend output goes to logs\backend.log.
#
#   .\start.ps1        (or double-click / run start.cmd)
#
# Set ANTHROPIC_API_KEY first, or OPENAI_API_KEY with app.ai.provider: openai (and optionally AZURE_SPEECH_KEY / AZURE_SPEECH_REGION for voice), e.g.
#   $env:ANTHROPIC_API_KEY = "sk-ant-..."
#
# Dictation uses your own Whisper server by default (WHISPER_URL, default tcp://localhost:10300; the most accurate
# with technical terms, since it is given the interview's vocabulary). With SPEECH_TO_TEXT_PROVIDER=parakeet this
# script runs NVIDIA Parakeet in its own Docker container (stopped on exit, kept so its model is fetched once): NVIDIA's
# NIM with an NVIDIA GPU (nvidia-smi) and NGC_API_KEY (PARAKEET_GPU_IMAGE), else the CPU image (PARAKEET_IMAGE); set
# PARAKEET_URL instead to use a Parakeet server you run yourself.
$ErrorActionPreference = 'Stop'

$Root = $PSScriptRoot
$BackendUrl = 'http://localhost:8888/api/companies'
$WaitSeconds = 180
$LogDir = Join-Path $Root 'logs'
$Log = Join-Path $LogDir 'backend.log'
$ErrLog = Join-Path $LogDir 'backend.err.log'
$ParakeetContainer = 'mock-interviewer-parakeet'

function Test-Backend {
    try {
        Invoke-WebRequest -Uri $BackendUrl -UseBasicParsing -TimeoutSec 2 | Out-Null
        return $true
    } catch {
        # Any HTTP response (even an error status) means the server is up.
        return $null -ne $_.Exception.Response
    }
}

foreach ($cmd in 'java', 'mvn', 'npm') {
    if (-not (Get-Command $cmd -ErrorAction SilentlyContinue)) {
        Write-Error "'$cmd' is not installed or not on PATH."
    }
}
if (-not $env:ANTHROPIC_API_KEY -and -not $env:OPENAI_API_KEY) {
    Write-Warning "Neither ANTHROPIC_API_KEY nor OPENAI_API_KEY is set; the backend will not start without the selected provider's key."
}
if (Test-Backend) {
    Write-Error 'Something is already running on port 8888. Stop it first.'
}

New-Item -ItemType Directory -Force -Path $LogDir | Out-Null
$backend = $null
$parakeetStarted = $false
try {
    # NVIDIA Parakeet for dictation, in its own container, reused when its image hasn't changed. Never fatal: without
    # it Preferences says why dictation is unavailable, and typing still works.
    if ($env:SPEECH_TO_TEXT_PROVIDER -eq 'parakeet' -and -not $env:PARAKEET_URL) {
        $dockerUp = $false
        if (Get-Command docker -ErrorAction SilentlyContinue) {
            & docker info *> $null
            $dockerUp = $LASTEXITCODE -eq 0
        }
        if (-not $dockerUp) {
            Write-Warning "SPEECH_TO_TEXT_PROVIDER=parakeet runs NVIDIA Parakeet in Docker, but Docker isn't running. Start Docker, or leave SPEECH_TO_TEXT_PROVIDER unset for Whisper. The app still works by typing."
        } else {
            $gpu = $false
            if ((Get-Command nvidia-smi -ErrorAction SilentlyContinue) -and $env:NGC_API_KEY) {
                & nvidia-smi *> $null
                $gpu = $LASTEXITCODE -eq 0
            }
            if ($gpu) {
                $image = if ($env:PARAKEET_GPU_IMAGE) { $env:PARAKEET_GPU_IMAGE } else { 'nvcr.io/nim/nvidia/parakeet-0.6b-tdt:latest' }
                $port = 9000
                if (-not $env:PARAKEET_LANGUAGE) { $env:PARAKEET_LANGUAGE = 'en-US' }
                $tags = if ($env:PARAKEET_NIM_TAGS) { $env:PARAKEET_NIM_TAGS } else { 'type=multi' }
                $runArgs = @('--gpus', 'all', '--shm-size=8g', '-e', 'NGC_API_KEY', '-e', "NIM_TAGS_SELECTOR=$tags",
                    '-e', 'NIM_HTTP_API_PORT=9000', '-v', 'mock-interviewer-parakeet-cache:/opt/nim/.cache')
            } else {
                $image = if ($env:PARAKEET_IMAGE) { $env:PARAKEET_IMAGE } else { 'ghcr.io/achetronic/parakeet:latest' }
                $port = 5092
                $runArgs = @()
            }
            $env:PARAKEET_URL = "http://localhost:$port"
            $existing = & docker inspect -f '{{.Config.Image}}' $ParakeetContainer 2>$null
            if ($LASTEXITCODE -eq 0 -and $existing -eq $image) {
                Write-Host "Starting Parakeet for dictation ($image)..."
                & docker start $ParakeetContainer | Out-Null
            } else {
                & docker rm -f $ParakeetContainer *> $null
                Write-Host "Starting Parakeet for dictation ($image; the first run downloads it, which can take a few minutes)..."
                & docker run -d --name $ParakeetContainer -p "127.0.0.1:${port}:$port" @runArgs $image | Out-Null
            }
            if ($LASTEXITCODE -eq 0) { $parakeetStarted = $true }
            else { Write-Warning "Could not start Parakeet's container; dictation stays unavailable (see docker logs $ParakeetContainer)." }
        }
    }

    Write-Host 'Starting backend (log: logs\backend.log)...'
    # mvn is a .cmd script on Windows, so run it through cmd.exe.
    $backend = Start-Process -FilePath 'cmd.exe' -ArgumentList '/c', 'mvn -q spring-boot:run' `
        -WorkingDirectory (Join-Path $Root 'backend') -NoNewWindow -PassThru `
        -RedirectStandardOutput $Log -RedirectStandardError $ErrLog

    Write-Host -NoNewline 'Waiting for backend on http://localhost:8888 '
    $ready = $false
    for ($i = 0; $i -lt $WaitSeconds; $i++) {
        if (Test-Backend) { $ready = $true; break }
        if ($backend.HasExited) {
            Write-Host ''
            Write-Host 'The backend stopped while starting. Last lines of logs\backend.log:' -ForegroundColor Red
            Get-Content $Log -Tail 30 -ErrorAction SilentlyContinue
            Get-Content $ErrLog -Tail 30 -ErrorAction SilentlyContinue
            exit 1
        }
        Write-Host -NoNewline '.'
        Start-Sleep -Seconds 1
    }
    if (-not $ready) {
        Write-Host ''
        Write-Host "The backend did not start within $WaitSeconds s. See logs\backend.log." -ForegroundColor Red
        exit 1
    }
    Write-Host ' ready.'

    Set-Location (Join-Path $Root 'frontend')
    if (-not (Test-Path 'node_modules')) {
        Write-Host 'Installing frontend dependencies...'
        & npm install
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }
    # The cloud icons can't be in the repository (their licences allow diagrams, not redistribution), so fetch them
    # from the vendors once. Never fatal: without them only the whiteboard's AWS/Azure/GCP tabs are empty.
    $icons = 'public\whiteboard-icons\index.json'
    if (-not $env:SKIP_CLOUD_ICONS -and -not ((Test-Path $icons) -and (Get-Item $icons).Length -gt 0)) {
        $python = @('python3', 'python', 'py') | Where-Object { Get-Command $_ -ErrorAction SilentlyContinue } | Select-Object -First 1
        if ($python) {
            Write-Host 'Downloading the official cloud architecture icons for the whiteboard (once)...'
            & $python -I scripts\import-cloud-icons.py --download --if-missing
            if ($LASTEXITCODE -ne 0) {
                Write-Host "Could not download the cloud icons; the whiteboard's cloud tabs stay empty." -ForegroundColor Yellow
            }
        } else {
            Write-Host "Install Python to get the whiteboard's AWS/Azure/GCP icons (see public\whiteboard-icons\README.md)." -ForegroundColor Yellow
        }
    }
    Write-Host 'Starting frontend; open the Local URL Vite prints below (normally http://localhost:5173). Ctrl+C stops both.'
    & npm run dev
} finally {
    # Runs on normal exit and on Ctrl+C. /T also stops the JVM that Maven forks.
    if ($backend -and -not $backend.HasExited) {
        Write-Host ''
        Write-Host 'Stopping backend...'
        & taskkill.exe /PID $backend.Id /T /F | Out-Null
    }
    if ($parakeetStarted) {
        Write-Host "Stopping Parakeet (container $ParakeetContainer, kept for next time)..."
        & docker stop $ParakeetContainer *> $null
    }
    Set-Location $Root
}
