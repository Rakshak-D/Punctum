# Build via GitHub Actions. This script only creates a new private repository when you run it.
# It never modifies existing repositories or asks for GitHub API tokens.
param([string]$RepoName = ('activity-tape-build-' + (Get-Date -Format 'yyyyMMdd-HHmmss')))
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
function Check-Exit([string]$Step) { if ($LASTEXITCODE -ne 0) { throw "$Step failed (exit $LASTEXITCODE). See README.md for recovery." } }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw 'Install GitHub CLI: https://cli.github.com/' }
if (-not (Get-Command git -ErrorAction SilentlyContinue)) { throw 'Install Git for Windows.' }
if (Test-Path '.git') { throw 'This folder already contains a Git repository. Use a fresh extraction, or use the existing repository Actions page.' }
if ($RepoName -notmatch '^[A-Za-z0-9][A-Za-z0-9_.-]{0,99}$') { throw 'Invalid repository name.' }
gh auth status
Check-Exit 'GitHub authentication'
$owner = (gh api user --jq '.login').Trim()
Check-Exit 'Get GitHub login'
$uid = (gh api user --jq '.id').Trim()
Check-Exit 'Get GitHub ID'
if (-not $owner -or -not $uid) { throw 'Could not determine GitHub account.' }
$fullName = "$owner/$RepoName"
Write-Host "Creating new private repository: $fullName"
Write-Host 'This starts one GitHub-hosted Actions build, which uses your account Actions allowance.'
Write-Host 'Cancel now with Ctrl+C if you do not want to create the repository.'
$choice = Read-Host 'Type YES to create the private repository and build'
if ($choice -cne 'YES') { Write-Host 'Cancelled. No repository created.'; exit 0 }
git init -b main
Check-Exit 'Initialize repository'
git add -- .
Check-Exit 'Stage source files'
git -c "user.name=$owner" -c "user.email=$uid+$owner@users.noreply.github.com" commit -m 'Build Activity Tape Android widget'
Check-Exit 'Commit source'
$sha = (git rev-parse HEAD).Trim()
Check-Exit 'Read commit SHA'
gh repo create $fullName --private --source . --remote origin --push
Check-Exit 'Create and push private repository'
Write-Host "Build: https://github.com/$fullName/actions"
$runId = $null
for ($i=0; $i -lt 30; $i++) {
    Start-Sleep -Seconds 4
    $raw = gh run list --repo $fullName --workflow build.yml --branch main --limit 10 --json databaseId,headSha 2>$null
    if ($LASTEXITCODE -eq 0 -and $raw) {
        $runs = @($raw | ConvertFrom-Json)
        $run = $runs | Where-Object { $_.headSha -eq $sha } | Select-Object -First 1
        if ($run) { $runId = $run.databaseId; break }
    }
}
if (-not $runId) { throw "Build run not found. Open https://github.com/$fullName/actions and start Build Android widget manually." }
gh run watch $runId --repo $fullName --exit-status --interval 10
Check-Exit 'Android build'
$out = Join-Path $PSScriptRoot 'APK'
New-Item -ItemType Directory -Path $out -Force | Out-Null
gh run download $runId --repo $fullName --name Activity-Tape-APK --dir $out
Check-Exit 'Download APK'
$apk = Join-Path $out 'Activity-Tape.apk'
$checksum = Join-Path $out 'Activity-Tape.apk.sha256'
$expected = ((Get-Content -LiteralPath $checksum -Raw).Trim() -split '\s+')[0].ToLowerInvariant()
$actual = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
if ($expected -ne $actual) { throw 'APK checksum mismatch; do not install.' }
Write-Host "APK ready: $apk"
Write-Host 'SHA-256 checked. Transfer this APK to your phone and install it.'
