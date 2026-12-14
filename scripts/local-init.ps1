[CmdletBinding()]
param([uri]$Endpoint = 'http://localhost:8000',
    [ValidatePattern('^pasoclaro-(sessions|e2e-[A-Za-z0-9-]+)$')][string]$TableName='pasoclaro-sessions')

$ErrorActionPreference = 'Stop'
if ($Endpoint.Scheme -ne 'http' -or
    $Endpoint.Host -notin @('localhost', '127.0.0.1') -or
    $Endpoint.Port -ne 8000 -or $Endpoint.UserInfo -or
    $Endpoint.Query -or $Endpoint.Fragment -or $Endpoint.AbsolutePath -ne '/') {
    throw 'El inicializador admite exclusivamente http://localhost:8000 o http://127.0.0.1:8000.'
}
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$localRoot = Join-Path $projectRoot '.local'
New-Item -ItemType Directory -Path (Join-Path $localRoot 'objects'), (Join-Path $localRoot 'verification') -Force | Out-Null

$savedKey = $env:AWS_ACCESS_KEY_ID
$savedSecret = $env:AWS_SECRET_ACCESS_KEY
$savedSession = $env:AWS_SESSION_TOKEN
$savedRegion = $env:AWS_DEFAULT_REGION
$savedPager = $env:AWS_PAGER
try {
    $env:AWS_ACCESS_KEY_ID = 'local'
    $env:AWS_SECRET_ACCESS_KEY = 'local'
    $env:AWS_SESSION_TOKEN = $null
    $env:AWS_DEFAULT_REGION = 'us-east-1'
    $env:AWS_PAGER = ''
    $endpointText = $Endpoint.GetLeftPart([UriPartial]::Authority)
    $tablesJson = & aws dynamodb list-tables --endpoint-url $endpointText --region us-east-1 --output json
    if ($LASTEXITCODE -ne 0) { throw 'DynamoDB Local no responde; inicia el servicio Docker.' }
    $tables = $tablesJson | ConvertFrom-Json
    if ($TableName -notin $tables.TableNames) {
        & aws dynamodb create-table --endpoint-url $endpointText --region us-east-1 --table-name $TableName --attribute-definitions AttributeName=PK,AttributeType=S AttributeName=SK,AttributeType=S --key-schema AttributeName=PK,KeyType=HASH AttributeName=SK,KeyType=RANGE --billing-mode PAY_PER_REQUEST --output json | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'No se pudo crear la tabla local.' }
    }
    $ttlJson = & aws dynamodb describe-time-to-live --endpoint-url $endpointText --region us-east-1 --table-name $TableName --output json
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo consultar TTL local.' }
    $ttl = $ttlJson | ConvertFrom-Json
    if ($ttl.TimeToLiveDescription.TimeToLiveStatus -notin @('ENABLED', 'ENABLING')) {
        & aws dynamodb update-time-to-live --endpoint-url $endpointText --region us-east-1 --table-name $TableName --time-to-live-specification Enabled=true,AttributeName=expiresAt --output json | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'No se pudo configurar el atributo TTL local.' }
    }
    $controlFile = Join-Path $localRoot 'control-seed.json'
    $controlJson = '{"PK":{"S":"CONTROL#DEMO"},"SK":{"S":"LIMITS"},"enabled":{"BOOL":true},"sessionsCreated":{"N":"0"}}'
    [IO.File]::WriteAllText($controlFile, $controlJson, [Text.UTF8Encoding]::new($false))
    $seedResult = & aws dynamodb put-item --endpoint-url $endpointText --region us-east-1 --table-name $TableName --item "file://$controlFile" --condition-expression 'attribute_not_exists(PK)' 2>&1
    if ($LASTEXITCODE -ne 0 -and "$seedResult" -notmatch 'ConditionalCheckFailedException') {
        throw 'No se pudo inicializar el control local.'
    }
    $controlKeyFile=Join-Path $localRoot 'control-key.json'
    $controlValuesFile=Join-Path $localRoot 'control-update-values.json'
    [IO.File]::WriteAllText($controlKeyFile,'{"PK":{"S":"CONTROL#DEMO"},"SK":{"S":"LIMITS"}}',[Text.UTF8Encoding]::new($false))
    [IO.File]::WriteAllText($controlValuesFile,'{":zero":{"N":"0"}}',[Text.UTF8Encoding]::new($false))
    & aws dynamodb update-item --endpoint-url $endpointText --region us-east-1 --table-name $TableName --key "file://$controlKeyFile" --update-expression 'SET analysisAttempts=if_not_exists(analysisAttempts,:zero),bedrockInvocations=if_not_exists(bedrockInvocations,:zero)' --expression-attribute-values "file://$controlValuesFile" --condition-expression 'attribute_exists(PK)' --output json | Out-Null
    if($LASTEXITCODE -ne 0){throw 'No se pudieron ampliar contadores locales.'}
    foreach($slotNumber in @(1,2)) {
        $slotFile=Join-Path $localRoot ('worker-slot-'+$slotNumber+'.json')
        $slotItem=@{PK=@{S='CONTROL#WORKER'};SK=@{S=('SLOT#'+$slotNumber)}}
        [IO.File]::WriteAllText($slotFile,($slotItem|ConvertTo-Json -Compress),[Text.UTF8Encoding]::new($false))
        $slotResult=& aws dynamodb put-item --endpoint-url $endpointText --region us-east-1 --table-name $TableName --item "file://$slotFile" --condition-expression 'attribute_not_exists(PK)' --output json 2>&1
        if($LASTEXITCODE -ne 0 -and "$slotResult" -notmatch 'ConditionalCheckFailedException'){throw 'No se pudo preparar el slot local.'}
    }
    $templateRoot = Join-Path $projectRoot 'templates/taller-demo/v1'
    if (Test-Path -LiteralPath $templateRoot) {
        $manifestScript = Join-Path $projectRoot 'scripts/finalize-template-manifest.mjs'
        if (Test-Path -LiteralPath $manifestScript) {
            & node $manifestScript --check
            if ($LASTEXITCODE -ne 0) { throw 'El manifiesto de plantilla no es válido.' }
        }
        $destination = Join-Path $localRoot 'objects/templates/taller-demo/v1'
        New-Item -ItemType Directory -Path $destination -Force | Out-Null
        # Match LocalPrivateObjectStore's version layout; do not overwrite a version already referenced.
        foreach ($assetName in @('guide.json')) {
            $assetFolder = Join-Path $destination $assetName
            New-Item -ItemType Directory -Path $assetFolder -Force | Out-Null
            $sourceAsset = Join-Path $templateRoot $assetName
            $headFile = Join-Path $assetFolder 'head'
            $currentAsset = $null
            if (Test-Path -LiteralPath $headFile) {
                $headVersion = [IO.File]::ReadAllText($headFile)
                if ($headVersion -match '^[0-9a-f-]{36}$') { $currentAsset = Join-Path $assetFolder ($headVersion + '.bin') }
            }
            if (!$currentAsset -or !(Test-Path -LiteralPath $currentAsset) -or
                (Get-FileHash -LiteralPath $sourceAsset -Algorithm SHA256).Hash -ne (Get-FileHash -LiteralPath $currentAsset -Algorithm SHA256).Hash) {
                $newVersion = [guid]::NewGuid().ToString()
                Copy-Item -LiteralPath $sourceAsset -Destination (Join-Path $assetFolder ($newVersion + '.bin'))
                [IO.File]::WriteAllText($headFile,$newVersion,[Text.UTF8Encoding]::new($false))
            }
        }
    }
    Write-Output 'DynamoDB Local listo; tabla/control conservados y objetos privados en .local/objects.'
} finally {
    $env:AWS_ACCESS_KEY_ID = $savedKey
    $env:AWS_SECRET_ACCESS_KEY = $savedSecret
    $env:AWS_SESSION_TOKEN = $savedSession
    $env:AWS_DEFAULT_REGION = $savedRegion
    $env:AWS_PAGER = $savedPager
}
exit 0
