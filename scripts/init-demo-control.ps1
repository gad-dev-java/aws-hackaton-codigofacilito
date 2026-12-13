param([Parameter(Mandatory)][string]$AwsProfile,[string]$Region='us-east-2',[string]$TableName='pasoclaro-sessions')
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$seed=Join-Path $root '.local/control-cloud-seed.json'
$json='{"PK":{"S":"CONTROL#DEMO"},"SK":{"S":"LIMITS"},"enabled":{"BOOL":true},"sessionsCreated":{"N":"0"}}'
[IO.File]::WriteAllText($seed,$json,[Text.UTF8Encoding]::new($false))
$result=& aws dynamodb put-item --table-name $TableName --item "file://$seed" --condition-expression 'attribute_not_exists(PK)' --profile $AwsProfile --region $Region --output json 2>&1
if ($LASTEXITCODE -ne 0 -and "$result" -notmatch 'ConditionalCheckFailedException') {throw 'No se pudo inicializar el control global.'}
Write-Output 'Control global inicializado o conservado; el contador no se reinicia.'
exit 0
