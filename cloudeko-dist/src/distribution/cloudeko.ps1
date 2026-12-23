# Runs bin\cloudeko.exe with the project, the data folder, the runtime folder, and the service sockets filled in. When
# no supervisor runs for the data folder, it first starts cloudeko-supervisor, which starts cloudeko-kms and
# cloudeko-artifacts, and prints on the standard error how long the three sockets took to open. validate and
# update list read only the project, the state, and the update feed, so they start no services.
#
# When this folder has cloudeko.yaml, it is a bundle: the project is this folder and the data folder is its data\.
# Otherwise the project is the folder of --project, or the current folder, and the data folder is its .cloudeko\.
# The sockets are in the runtime folder, %LOCALAPPDATA%\cloudeko\<ID>\, or %TEMP%\cloudeko\<ID>\ when a socket path
# in the first would be too long, where <ID> is the first 8 hex digits of the SHA-256 of the data folder's path.
# The supervisor keeps running after the command, with its workloads, until .\cloudeko.ps1 shutdown. When
# .\cloudeko.ps1 dev ends, by Ctrl+C or the end of its input, bin\cloudeko.exe stops and removes every workload
# process, and the launcher then stops the supervisor. The state, the data, and the downloads stay.
#
# When apply --bundle stages the binaries of the new bundle in bin.next, the launcher stops the supervisor with every
# workload, moves bin.next to bin, starts the supervisor again, and runs the apply without --bundle. It also moves a
# bin.next that is left to bin each time it starts the supervisor, never while a binary of bin runs.
$ErrorActionPreference = 'Stop'

$distribution = $PSScriptRoot
$waitSeconds = 30
$cloudeko = Join-Path $distribution 'bin\cloudeko.exe'

function Fail([string] $message) {
  [Console]::Error.WriteLine($message)
  exit 1
}

foreach ($argument in $args) {
  if ($argument -match '^--(data|runtime|supervisor-socket|artifacts-socket|kms-socket|distribution)(=.*)?$') {
    Fail "The launcher sets --$($Matches[1]). Run bin\cloudeko.exe to set it yourself."
  }
}
if ($args.Count -eq 0 -or ($args -contains '-h') -or ($args -contains '--help')) {
  & $cloudeko @args
  exit $LASTEXITCODE
}

$project = $null
$bundle = $null
$rest = @()
for ($index = 0; $index -lt $args.Count; $index++) {
  $argument = [string] $args[$index]
  if ($argument -eq '--project') {
    if ($index + 1 -ge $args.Count) { Fail '--project has no folder.' }
    $index++
    $project = [string] $args[$index]
  } elseif ($argument.StartsWith('--project=')) {
    $project = $argument.Substring('--project='.Length)
  } elseif ($argument -eq '--bundle') {
    if ($index + 1 -ge $args.Count) { Fail '--bundle has no folder.' }
    $index++
    $bundle = [string] $args[$index]
  } elseif ($argument.StartsWith('--bundle=')) {
    $bundle = $argument.Substring('--bundle='.Length)
  } else {
    $rest += $argument
  }
}

if (Test-Path -LiteralPath (Join-Path $distribution 'cloudeko.yaml') -PathType Leaf) {
  if ($null -ne $project) { Fail "$distribution is a bundle, which runs its own cloudeko.yaml, so --project is not allowed." }
  $project = $distribution
  $data = Join-Path $distribution 'data'
} else {
  if ($null -eq $project) { $project = '.' }
  if (-not (Test-Path -LiteralPath $project -PathType Container)) { Fail "The project folder $project does not exist." }
  $project = (Resolve-Path -LiteralPath $project).Path
  if (-not (Test-Path -LiteralPath (Join-Path $project 'cloudeko.yaml') -PathType Leaf)) {
    Fail "$project has no cloudeko.yaml. Give the project with --project, or run cloudeko in its folder."
  }
  $data = Join-Path $project '.cloudeko'
}

$socketLimit = 106
$digest = [Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($data))
$id = -join ($digest[0..3] | ForEach-Object { $_.ToString('x2') })
$runtime = Join-Path $env:LOCALAPPDATA "cloudeko\$id"
if ([Text.Encoding]::UTF8.GetByteCount((Join-Path $runtime 'supervisor.sock')) -gt $socketLimit) {
  $runtime = Join-Path $env:TEMP "cloudeko\$id"
}
$pidFile = Join-Path $data 'supervisor.pid'
$supervisorSocket = Join-Path $runtime 'supervisor.sock'
$kmsSocket = Join-Path $runtime 'kms.sock'
$artifactsSocket = Join-Path $runtime 'artifacts.sock'
$staged = Join-Path $distribution 'bin.next'
$options = @('--project', $project, '--data', $data, '--runtime', $runtime, '--supervisor-socket', $supervisorSocket,
  '--artifacts-socket', $artifactsSocket, '--kms-socket', $kmsSocket, '--distribution', $distribution)

function Get-Supervisor {
  if (-not (Test-Path -LiteralPath $pidFile -PathType Leaf)) { return $null }
  $process = Get-Process -Id ([int] (Get-Content -LiteralPath $pidFile)) -ErrorAction SilentlyContinue
  if ($null -ne $process -and $process.ProcessName -eq 'cloudeko-supervisor') { return $process }
  return $null
}

function Stop-Supervisor([System.Diagnostics.Process] $supervisor) {
  Stop-Process -Id $supervisor.Id
  if (-not $supervisor.WaitForExit(60000)) { Fail "The supervisor $($supervisor.Id) of $data did not stop within 60 s." }
  Remove-Item -LiteralPath $pidFile
}

if ($rest.Count -eq 1 -and $rest[0] -eq 'shutdown') {
  $supervisor = Get-Supervisor
  if ($null -eq $supervisor) {
    Remove-Item -LiteralPath $pidFile -ErrorAction SilentlyContinue
    Write-Output "No supervisor runs for $data."
    exit 0
  }
  Stop-Supervisor $supervisor
  Write-Output "Stopped the supervisor of $data."
  exit 0
}

foreach ($socket in @($supervisorSocket, $kmsSocket, $artifactsSocket)) {
  $length = [Text.Encoding]::UTF8.GetByteCount($socket)
  if ($length -gt $socketLimit) {
    Fail "The socket path $socket is $length bytes long, and a Unix domain socket path can be at most $socketLimit bytes."
  }
}

function Start-Supervisor {
  foreach ($folder in @($distribution, $runtime)) {
    if ($folder.Contains("'")) { Fail "The folder $folder has a ' in its path, which services.yaml cannot contain." }
  }
  if (Test-Path -LiteralPath $staged -PathType Container) {
    $old = Join-Path $distribution 'bin.old'
    Remove-Item -LiteralPath $old -Recurse -Force -ErrorAction SilentlyContinue
    Move-Item -LiteralPath (Join-Path $distribution 'bin') -Destination $old
    Move-Item -LiteralPath $staged -Destination (Join-Path $distribution 'bin')
    Remove-Item -LiteralPath $old -Recurse -Force
  }
  [Console]::Error.Write("Starting the services of $data...")
  $watch = [Diagnostics.Stopwatch]::StartNew()
  New-Item -ItemType Directory -Force -Path $data, $runtime | Out-Null
  (Get-Content -LiteralPath (Join-Path $distribution 'services.yaml') -Raw).Replace("'bin/", "'$distribution\bin\").Replace(
    "cloudeko-kms'", "cloudeko-kms.exe'").Replace("cloudeko-artifacts'", "cloudeko-artifacts.exe'").Replace(
    "'runtime/", "'$runtime\") |
    Set-Content -LiteralPath (Join-Path $data 'services.yaml') -NoNewline
  Remove-Item -LiteralPath $kmsSocket, $artifactsSocket -ErrorAction SilentlyContinue
  $supervisor = Start-Process -FilePath (Join-Path $distribution 'bin\cloudeko-supervisor.exe') -PassThru -WindowStyle Hidden `
    -ArgumentList "`"$(Join-Path $data 'services.yaml')`"", "`"$(Join-Path $data 'supervisor')`"", "`"$supervisorSocket`"" `
    -RedirectStandardOutput (Join-Path $data 'supervisor.log') -RedirectStandardError (Join-Path $data 'supervisor.err.log')
  Set-Content -LiteralPath $pidFile -Value $supervisor.Id
  foreach ($socket in @($supervisorSocket, $kmsSocket, $artifactsSocket)) {
    $deadline = (Get-Date).AddSeconds($waitSeconds)
    while (-not (Test-Path -LiteralPath $socket)) {
      if ($supervisor.HasExited) { Fail "`nThe supervisor exited before $socket opened. Its output is in $data\supervisor.log." }
      if ((Get-Date) -gt $deadline) {
        Fail "`n$socket did not open within ${waitSeconds} s. The supervisor still runs: see $data\supervisor.log, and stop it with .\cloudeko.ps1 shutdown."
      }
      Start-Sleep -Milliseconds 100
    }
  }
  [Console]::Error.WriteLine(" ready in $($watch.Elapsed.TotalSeconds.ToString('0.0', [Globalization.CultureInfo]::InvariantCulture))s")
}

$isReadOnly = $rest.Count -gt 0 -and ($rest[0] -eq 'validate' -or ($rest[0] -eq 'update' -and $rest.Count -gt 1 -and $rest[1] -eq 'list'))
if (-not $isReadOnly -and $null -eq (Get-Supervisor)) { Start-Supervisor }

if ($rest.Count -gt 0 -and $rest[0] -eq 'dev') {
  $status = 1
  try {
    & $cloudeko @options @rest
    $status = $LASTEXITCODE
  } finally {
    $supervisor = Get-Supervisor
    if ($null -ne $supervisor) {
      Stop-Supervisor $supervisor
      Write-Output "Stopped every workload and the supervisor of $data."
    }
  }
  exit $status
}

if ($null -ne $bundle) {
  & $cloudeko @options @rest --bundle $bundle
  if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
  if (-not (Test-Path -LiteralPath $staged -PathType Container)) { exit 0 }
  $supervisor = Get-Supervisor
  if ($null -ne $supervisor) { Stop-Supervisor $supervisor }
  Write-Output "Stopped every workload and the supervisor of $data, to run the binaries of $bundle."
  Start-Supervisor
}

& $cloudeko @options @rest
exit $LASTEXITCODE
