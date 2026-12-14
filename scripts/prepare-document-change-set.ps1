param(
    [Parameter(Mandatory)][string]$StageDirectory,
    [Parameter(Mandatory)][string]$InputsPath,
    [Parameter(Mandatory)][string]$SourceRevision,
    [Parameter(Mandatory)][ValidateSet('false','true')][string]$EnableDocumentEvents,
    [Parameter(Mandatory)][string]$OutputPath
)
$ErrorActionPreference='Stop'
$inputs=Get-Content -LiteralPath $InputsPath -Raw|ConvertFrom-Json
if($inputs.Region -cne 'us-east-2' -or $inputs.AwsProfile -cne 'hackaton-aws-codigo-facilito'){throw 'Perfil/región no revisados.'}
$parametersPath=Join-Path $StageDirectory ('parameters-'+$EnableDocumentEvents+'.json')
& (Join-Path $PSScriptRoot 'resolve-deployment-parameters.ps1') -InputPath $InputsPath -SourceRevision $SourceRevision -EnableDocumentEvents $EnableDocumentEvents -OutputPath $parametersPath
if($LASTEXITCODE -ne 0){throw 'No se resolvieron parámetros.'}
$parameters=Get-Content -LiteralPath $parametersPath -Raw|ConvertFrom-Json
$overrides=@($parameters|ForEach-Object {$_.ParameterKey+'='+$_.ParameterValue})
$env:SAM_CLI_TELEMETRY='0'
$log=& sam deploy --template-file (Join-Path $StageDirectory 'infra/template.yaml') --stack-name pasoclaro-demo --region $inputs.Region --profile $inputs.AwsProfile --capabilities CAPABILITY_IAM --resolve-s3 --no-execute-changeset --no-confirm-changeset --no-fail-on-empty-changeset --parameter-overrides @overrides 2>&1
if($LASTEXITCODE -ne 0){throw 'SAM no pudo preparar el change set; no se imprime el log privado.'}
$text=$log -join [char]10
$matched=[regex]::Matches($text,'arn:aws:cloudformation:us-east-2:[0-9]{12}:changeSet/[A-Za-z0-9-]+/[a-f0-9-]+')
if($matched.Count -eq 0){throw 'No se obtuvo un change set nuevo; comprobar idempotencia antes de continuar.'}
$arn=$matched[$matched.Count-1].Value
[IO.File]::WriteAllText([IO.Path]::GetFullPath($OutputPath),(@{changeSetArn=$arn;sourceRevision=$SourceRevision;events=$EnableDocumentEvents}|ConvertTo-Json),[Text.UTF8Encoding]::new($false))
Write-Output 'Change set preparado sin ejecutar.'
