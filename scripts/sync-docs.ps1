# Copies the Obsidian docs folder into the repo and regenerates AGENTS.md.
# Source of truth: the Obsidian vault. Never edit docs/ or AGENTS.md in the repo by hand.
param(
    [string]$Source = 'C:\Projeler\MUSTAFA\Projeler\Mühürdar\docs'
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$target = Join-Path $repoRoot 'docs'

if (-not (Test-Path $Source)) { throw "Source folder not found: $Source" }

if (Test-Path $target) { Remove-Item -Recurse -Force $target }
Copy-Item -Recurse $Source $target

# Extract the fenced block under "## Dosya içeriği" in agents.md into AGENTS.md
$agentsNote = Get-Content -Raw -Encoding UTF8 (Join-Path $Source 'agents.md')
$pattern = '(?s)## Dosya içeriği\s*```markdown\r?\n(.*)\r?\n```\s*$'
$match = [regex]::Match($agentsNote, $pattern)
if (-not $match.Success) { throw 'AGENTS.md block not found in agents.md' }

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText((Join-Path $repoRoot 'AGENTS.md'), $match.Groups[1].Value + "`n", $utf8NoBom)

Write-Host "Synced docs to $target and regenerated AGENTS.md"
