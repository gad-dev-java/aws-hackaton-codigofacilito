param(
    [string]$InputPath=(Join-Path $PSScriptRoot '../.local/deployment-inputs.json'),
    [string]$OutputPath=(Join-Path $PSScriptRoot '../.local/sam-parameters.json'),
    [string]$SourceRevision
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
$parameters=@(
    @{ParameterKey='SourceRevision';ParameterValue=$revision},
    @{ParameterKey='BudgetEmail';ParameterValue=$inputs.BudgetEmail},
    @{ParameterKey='SessionTableName';ParameterValue='pasoclaro-sessions'},
    @{ParameterKey='UseReservedConcurrency';ParameterValue=$inputs.UseReservedConcurrency}
)
[IO.File]::WriteAllText([IO.Path]::GetFullPath($OutputPath),($parameters|ConvertTo-Json),[Text.UTF8Encoding]::new($false))
Write-Output 'Parámetros privados resueltos; el correo no se imprime ni se versiona.'
