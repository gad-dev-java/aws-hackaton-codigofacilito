[CmdletBinding()]
param([uri]$Endpoint = 'http://localhost:8000')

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
    if ('pasoclaro-sessions' -notin $tables.TableNames) {
        & aws dynamodb create-table --endpoint-url $endpointText --region us-east-1 --table-name pasoclaro-sessions --attribute-definitions AttributeName=PK,AttributeType=S AttributeName=SK,AttributeType=S --key-schema AttributeName=PK,KeyType=HASH AttributeName=SK,KeyType=RANGE --billing-mode PAY_PER_REQUEST --output json | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'No se pudo crear la tabla local.' }
    }
    $ttlJson = & aws dynamodb describe-time-to-live --endpoint-url $endpointText --region us-east-1 --table-name pasoclaro-sessions --output json
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo consultar TTL local.' }
    $ttl = $ttlJson | ConvertFrom-Json
    if ($ttl.TimeToLiveDescription.TimeToLiveStatus -notin @('ENABLED', 'ENABLING')) {
        & aws dynamodb update-time-to-live --endpoint-url $endpointText --region us-east-1 --table-name pasoclaro-sessions --time-to-live-specification Enabled=true,AttributeName=expiresAt --output json | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'No se pudo configurar el atributo TTL local.' }
    }
    $controlFile = Join-Path $localRoot 'control-seed.json'
    $controlJson = '{"PK":{"S":"CONTROL#DEMO"},"SK":{"S":"LIMITS"},"enabled":{"BOOL":true},"sessionsCreated":{"N":"0"}}'
    [IO.File]::WriteAllText($controlFile, $controlJson, [Text.UTF8Encoding]::new($false))
    $seedResult = & aws dynamodb put-item --endpoint-url $endpointText --region us-east-1 --table-name pasoclaro-sessions --item "file://$controlFile" --condition-expression 'attribute_not_exists(PK)' 2>&1
    if ($LASTEXITCODE -ne 0 -and "$seedResult" -notmatch 'ConditionalCheckFailedException') {
        throw 'No se pudo inicializar el control local.'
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
        Copy-Item -LiteralPath (Join-Path $templateRoot 'schema.json') -Destination $destination -ErrorAction Stop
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
