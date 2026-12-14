param(
    [string]$InputPath=(Join-Path $PSScriptRoot '../.local/deployment-inputs.json'),
    [string]$OutputPath=(Join-Path $PSScriptRoot '../.local/sam-parameters.json'),
    [string]$SourceRevision,
    [ValidateSet('false','true')][string]$EnableDocumentEvents='false',
    [string]$StackName='pasoclaro-demo',
    [string]$StackDescriptionPath,
    [string]$BucketResourcePath
)
$ErrorActionPreference='Stop'
$inputs=Get-Content -LiteralPath $InputPath -Raw | ConvertFrom-Json
if (!$inputs.AwsProfile -or $inputs.Region -ne 'us-east-2' -or $inputs.BudgetEmail -notmatch '^[^ @]+@[^ @]+\.[^ @]+$') {
    throw 'Faltan perfil, región permitida o correo de alertas en la configuración privada.'
}
$revision=$SourceRevision
if (!$revision) {
    $revision=(& git -C (Split-Path $PSScriptRoot -Parent) rev-parse HEAD).Trim()
    if ($LASTEXITCODE -ne 0) {throw 'No se pudo determinar la revisión.'}
}
if ($revision -notmatch '^[0-9a-f]{40}$') {throw 'La revisión no es válida.'}
if ($inputs.UseReservedConcurrency -ne 'false') {
    throw 'Esta demo tiene autorizada concurrencia compartida; UseReservedConcurrency debe ser false.'
}
if (!!$StackDescriptionPath -ne !!$BucketResourcePath) {throw 'Proporciona ambos documentos de stack o ninguno.'}
if ($StackDescriptionPath) {
    $stackDocument=Get-Content -LiteralPath $StackDescriptionPath -Raw | ConvertFrom-Json
    $bucketDocument=Get-Content -LiteralPath $BucketResourcePath -Raw | ConvertFrom-Json
} else {
    $rawStack=& aws cloudformation describe-stacks --stack-name $StackName --profile $inputs.AwsProfile --region $inputs.Region --output json
    if ($LASTEXITCODE -ne 0) {throw 'No se pudo consultar el stack existente.'}
    $stackDocument=$rawStack | ConvertFrom-Json
    $rawBucket=& aws cloudformation describe-stack-resource --stack-name $StackName --logical-resource-id PrivateBucket --profile $inputs.AwsProfile --region $inputs.Region --output json
    if ($LASTEXITCODE -ne 0) {throw 'No se pudo comprobar la identidad del bucket existente.'}
    $bucketDocument=$rawBucket | ConvertFrom-Json
}
$stacks=@($stackDocument.Stacks | Where-Object StackName -eq $StackName)
if ($stacks.Count -ne 1) {throw 'La descripción no identifica un solo stack esperado.'}
$bucketOutputs=@($stacks[0].Outputs | Where-Object OutputKey -eq 'PrivateBucketName')
$resource=$bucketDocument.StackResourceDetail
if ($bucketOutputs.Count -ne 1 -or !$resource -or $resource.StackName -ne $StackName -or
    $resource.LogicalResourceId -ne 'PrivateBucket' -or $resource.ResourceType -ne 'AWS::S3::Bucket' -or
    $bucketOutputs[0].OutputValue -cne $resource.PhysicalResourceId -or
    $resource.PhysicalResourceId -notmatch '^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]$') {
    throw 'El Output y el recurso físico PrivateBucket no coinciden; no se preparará el despliegue.'
}
$existingBucketName=$resource.PhysicalResourceId
$parameters=@(
    @{ParameterKey='SourceRevision';ParameterValue=$revision},
    @{ParameterKey='ExistingPrivateBucketName';ParameterValue=$existingBucketName},
    @{ParameterKey='BudgetEmail';ParameterValue=$inputs.BudgetEmail},
    @{ParameterKey='SessionTableName';ParameterValue='pasoclaro-sessions'},
    @{ParameterKey='UseReservedConcurrency';ParameterValue=$inputs.UseReservedConcurrency},
    @{ParameterKey='EnableDocumentEvents';ParameterValue=$EnableDocumentEvents}
)
[IO.File]::WriteAllText([IO.Path]::GetFullPath($OutputPath),($parameters|ConvertTo-Json),[Text.UTF8Encoding]::new($false))
Write-Output 'Parámetros resueltos y bucket existente contrastado; correo e identidad no se imprimen ni se versionan.'
