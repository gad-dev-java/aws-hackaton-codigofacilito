param(
    [Parameter(Mandatory)][ValidatePattern('^v[0-9]+\.[0-9]+\.[0-9]+$')][string]$Tag,
    [Parameter(Mandatory)][string]$ArtifactDirectory
)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$inputs=Get-Content (Join-Path $root '.local/deployment-inputs.json') -Raw | ConvertFrom-Json
$artifact=[IO.Path]::GetFullPath($ArtifactDirectory)
$revision=[IO.File]::ReadAllText((Join-Path $artifact 'source-revision.txt')).Trim()
$tagCommit=(& git -C $root rev-parse ($Tag+'^{commit}')).Trim()
if ($LASTEXITCODE -ne 0 -or $tagCommit -ne $revision) {throw 'El artefacto no corresponde al commit etiquetado.'}
$stage=Join-Path $root ('.local/deploy/'+$Tag+'-'+[guid]::NewGuid().ToString())
$infra=Join-Path $stage 'infra'
$api=Join-Path $stage 'backend/api/target'
$web=Join-Path $stage 'web'
$assets=Join-Path $stage 'assets'
New-Item -ItemType Directory -Path $infra,$api,$web -Force | Out-Null
$verificationJson=& python (Join-Path $PSScriptRoot 'verify-release-artifact.py') --directory $artifact --expected-revision $revision --extract-assets $assets
if($LASTEXITCODE -ne 0){throw 'No se publican artefactos incompletos, alterados o con plantillas distintas.'}
$verified=$verificationJson|ConvertFrom-Json
Write-Output ('Artefacto y recursos Java/Angular verificados: '+$verified.resources+'; formato '+$verified.format)
Copy-Item -LiteralPath (Join-Path $artifact 'template.yaml') -Destination (Join-Path $infra 'template.yaml')
Copy-Item -LiteralPath (Join-Path $artifact 'pasoclaro-api-lambda.zip') -Destination (Join-Path $api 'pasoclaro-api-lambda.zip')
$parameterPath=Join-Path $stage 'parameters.json'
& (Join-Path $PSScriptRoot 'resolve-deployment-parameters.ps1') -SourceRevision $revision -OutputPath $parameterPath
$parameters=Get-Content $parameterPath -Raw | ConvertFrom-Json
$overrides=@($parameters|ForEach-Object {$_.ParameterKey+'='+$_.ParameterValue})
# An existing deployment keeps serving its old immutable assets while the new bundle is uploaded.
$previousJson=& aws cloudformation describe-stacks --stack-name pasoclaro-demo --region $inputs.Region --profile $inputs.AwsProfile --output json 2>&1
if($LASTEXITCODE -eq 0) {
    $previous=($previousJson -join [char]10)|ConvertFrom-Json
    $previousBucket=($previous.Stacks[0].Outputs|Where-Object OutputKey -eq 'PrivateBucketName').OutputValue
    if(!$previousBucket){throw 'El stack existente no identifica el bucket privado.'}
    & (Join-Path $PSScriptRoot 'publish-demo-assets.ps1') -BucketName $previousBucket -AwsProfile $inputs.AwsProfile -Region $inputs.Region -AssetDirectory $assets -Format $verified.format
} elseif("$previousJson" -notmatch 'does not exist') {throw 'No se pudo comprobar el despliegue existente.'}
$env:SAM_CLI_TELEMETRY='0'
& sam deploy --template-file (Join-Path $infra 'template.yaml') --stack-name pasoclaro-demo --region $inputs.Region --profile $inputs.AwsProfile --capabilities CAPABILITY_IAM --resolve-s3 --no-confirm-changeset --no-fail-on-empty-changeset --parameter-overrides @overrides *> (Join-Path $stage 'sam-deploy.log')
if ($LASTEXITCODE -ne 0) {throw "Falló SAM; revisar el log privado en $stage"}
Write-Output 'SAM desplegado. Obteniendo Outputs y publicando recursos verificados.'
$stackJson=& aws cloudformation describe-stacks --stack-name pasoclaro-demo --region $inputs.Region --profile $inputs.AwsProfile --output json
if ($LASTEXITCODE -ne 0) {throw 'No se pudieron obtener Outputs.'}
$stack=($stackJson|ConvertFrom-Json).Stacks[0]
$outputs=@{}
foreach ($item in $stack.Outputs) {$outputs[$item.OutputKey]=$item.OutputValue}
if ($outputs.PublishedRevision -ne $revision) {throw 'El stack no identifica el commit esperado.'}
[IO.File]::WriteAllText((Join-Path $root '.local/verification/deployment-outputs.json'),($outputs|ConvertTo-Json),[Text.UTF8Encoding]::new($false))
& (Join-Path $PSScriptRoot 'publish-demo-assets.ps1') -BucketName $outputs.PrivateBucketName -AwsProfile $inputs.AwsProfile -Region $inputs.Region -AssetDirectory $assets -Format $verified.format
& (Join-Path $PSScriptRoot 'init-demo-control.ps1') -TableName $outputs.SessionTableName -AwsProfile $inputs.AwsProfile -Region $inputs.Region
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::OpenRead((Join-Path $artifact 'frontend.zip'))
try {
    foreach ($entry in $zip.Entries) {
        $target=[IO.Path]::GetFullPath((Join-Path $web $entry.FullName))
        if (!$target.StartsWith($web+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)) {throw 'Ruta ZIP fuera del staging.'}
    }
} finally {$zip.Dispose()}
Expand-Archive -LiteralPath (Join-Path $artifact 'frontend.zip') -DestinationPath $web
& (Join-Path $PSScriptRoot 'write-frontend-config.ps1') -ApiBaseUrl $outputs.ApiBaseUrl -OutputPath (Join-Path $web 'config.js')
$webZip=Join-Path $stage 'frontend-configured.zip'
[IO.Compression.ZipFile]::CreateFromDirectory($web,$webZip)
$deploymentJson=& aws amplify create-deployment --app-id $outputs.AmplifyAppId --branch-name main --region $inputs.Region --profile $inputs.AwsProfile --output json
if ($LASTEXITCODE -ne 0) {throw 'No se pudo preparar la publicación web.'}
$deployment=$deploymentJson|ConvertFrom-Json
$upload=[uri]$deployment.zipUploadUrl
if ($upload.Scheme -ne 'https' -or !$upload.Host.EndsWith('.amazonaws.com')) {throw 'Destino de publicación no esperado.'}
Invoke-WebRequest -Uri $upload -Method Put -InFile $webZip -ContentType application/zip | Out-Null
& aws amplify start-deployment --app-id $outputs.AmplifyAppId --branch-name main --job-id $deployment.jobId --region $inputs.Region --profile $inputs.AwsProfile --output json *> (Join-Path $stage 'amplify-start.json')
if ($LASTEXITCODE -ne 0) {throw 'No se pudo iniciar el despliegue web.'}
$record=@{tag=$Tag;sourceRevision=$revision;jobId=$deployment.jobId;appId=$outputs.AmplifyAppId;
    frontendSha256=(Get-FileHash $webZip -Algorithm SHA256).Hash.ToLowerInvariant();frontendUrl=$outputs.FrontendUrl;apiBaseUrl=$outputs.ApiBaseUrl;
    templateBundleHash=$verified.bundleHash;templatePrefix=$verified.prefix;templateFormat=$verified.format}
[IO.File]::WriteAllText((Join-Path $root '.local/verification/release-deployment.json'),($record|ConvertTo-Json),[Text.UTF8Encoding]::new($false))
Write-Output 'Publicación web iniciada; comprobar el estado del job antes de declarar disponible la URL.'
