param([Parameter(Mandatory)][string]$AwsProfile,[string]$Region='us-east-2',[string]$TableName='pasoclaro-sessions',[string]$WorkDirectory,[switch]$RequireExisting)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$private=if($WorkDirectory){[IO.Path]::GetFullPath($WorkDirectory)}else{Join-Path $root '.local'}
[IO.Directory]::CreateDirectory($private)|Out-Null
$seed=Join-Path $private 'control-cloud-seed.json'
$json='{"PK":{"S":"CONTROL#DEMO"},"SK":{"S":"LIMITS"},"enabled":{"BOOL":true},"sessionsCreated":{"N":"0"}}'
[IO.File]::WriteAllText($seed,$json,[Text.UTF8Encoding]::new($false))
if(!$RequireExisting){
$result=& aws dynamodb put-item --table-name $TableName --item "file://$seed" --condition-expression 'attribute_not_exists(PK)' --profile $AwsProfile --region $Region --output json 2>&1
if ($LASTEXITCODE -ne 0 -and "$result" -notmatch 'ConditionalCheckFailedException') {throw 'No se pudo inicializar el control global.'}
}
$keyFile=Join-Path $private 'control-cloud-key.json'
$valueFile=Join-Path $private 'control-cloud-values.json'
[IO.File]::WriteAllText($keyFile,'{"PK":{"S":"CONTROL#DEMO"},"SK":{"S":"LIMITS"}}',[Text.UTF8Encoding]::new($false))
[IO.File]::WriteAllText($valueFile,'{":zero":{"N":"0"}}',[Text.UTF8Encoding]::new($false))
& aws dynamodb update-item --table-name $TableName --key "file://$keyFile" --update-expression 'SET analysisAttempts=if_not_exists(analysisAttempts,:zero),bedrockInvocations=if_not_exists(bedrockInvocations,:zero)' --expression-attribute-values "file://$valueFile" --condition-expression 'attribute_exists(PK)' --profile $AwsProfile --region $Region --output json | Out-Null
if($LASTEXITCODE -ne 0){throw 'No se pudieron ampliar contadores.'}
foreach($slotNumber in @(1,2)) {
    $slotFile=Join-Path $private ('worker-slot-cloud-'+$slotNumber+'.json')
    $slotItem=@{PK=@{S='CONTROL#WORKER'};SK=@{S=('SLOT#'+$slotNumber)}}
    [IO.File]::WriteAllText($slotFile,($slotItem|ConvertTo-Json -Compress),[Text.UTF8Encoding]::new($false))
    $slotResult=& aws dynamodb put-item --table-name $TableName --item "file://$slotFile" --condition-expression 'attribute_not_exists(PK)' --profile $AwsProfile --region $Region --output json 2>&1
    if($LASTEXITCODE -ne 0 -and "$slotResult" -notmatch 'ConditionalCheckFailedException'){throw 'No se pudo preparar el slot.'}
}
Write-Output 'Control global inicializado o conservado; el contador no se reinicia.'
exit 0
