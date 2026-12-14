param(
    [Parameter(Mandatory)][string]$StageDirectory,
    [Parameter(Mandatory)][string]$InputsPath,
    [Parameter(Mandatory)][string]$OutputsPath,
    [Parameter(Mandatory)][string]$OutputPath
)
$ErrorActionPreference='Stop'
$inputs=Get-Content -LiteralPath $InputsPath -Raw|ConvertFrom-Json
$outputs=Get-Content -LiteralPath $OutputsPath -Raw|ConvertFrom-Json
if($inputs.Region -cne 'us-east-2' -or $inputs.AwsProfile -cne 'hackaton-aws-codigo-facilito'){throw 'Perfil/región no revisados.'}
$web=Join-Path $StageDirectory 'web'
if([IO.File]::ReadAllText((Join-Path $web 'assets/source-revision.txt')).Trim() -cne $outputs.PublishedRevision){throw 'Web de otra revisión.'}
& (Join-Path $PSScriptRoot 'write-frontend-config.ps1') -ApiBaseUrl $outputs.ApiBaseUrl -UploadPostUrl $outputs.UploadPostUrl -OutputPath (Join-Path $web 'config.js')
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zipPath=Join-Path $StageDirectory ('configured-web-'+[guid]::NewGuid().ToString('N')+'.zip')
[IO.Compression.ZipFile]::CreateFromDirectory($web,$zipPath)
$raw=& aws amplify create-deployment --app-id $outputs.AmplifyAppId --branch-name main --region $inputs.Region --profile $inputs.AwsProfile --output json --no-cli-pager 2>&1
if($LASTEXITCODE -ne 0){throw 'No se creó la publicación web.'}
$job=($raw -join [char]10)|ConvertFrom-Json;$uri=[uri]$job.zipUploadUrl
if($uri.Scheme -ne 'https' -or $uri.UserInfo -or !$uri.Host.EndsWith('.amazonaws.com')){throw 'Destino web inesperado.'}
$record=@{jobId=$job.jobId;appId=$outputs.AmplifyAppId;sourceRevision=$outputs.PublishedRevision;
    frontendZipSha256=(Get-FileHash -LiteralPath $zipPath -Algorithm SHA256).Hash.ToLowerInvariant()}
[IO.File]::WriteAllText([IO.Path]::GetFullPath($OutputPath),($record|ConvertTo-Json),[Text.UTF8Encoding]::new($false))
Invoke-WebRequest -Uri $uri -Method Put -InFile $zipPath -ContentType application/zip -TimeoutSec 90|Out-Null
& aws amplify start-deployment --app-id $outputs.AmplifyAppId --branch-name main --job-id $job.jobId --region $inputs.Region --profile $inputs.AwsProfile --output json --no-cli-pager 2>&1|Out-Null
if($LASTEXITCODE -ne 0){throw 'Inicio web incierto. Consultar job antes de reintentar.'}
Write-Output 'Publicación web iniciada; verificar job y revisión pública.'
