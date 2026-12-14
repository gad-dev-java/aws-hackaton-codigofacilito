[CmdletBinding()]
param(
    [ValidateSet('Deployed','ChangeSet')][string]$Mode='Deployed',
    [ValidateSet('Disabled','EnableOnly')][string]$EventPhase='Disabled',
    [switch]$EventsDisabled,
    [Parameter(Mandatory)][string]$ArtifactDirectory,
    [Parameter(Mandatory)][ValidatePattern('^[a-f0-9]{40}$')][string]$ExpectedRevision,
    [Parameter(Mandatory)][string]$OutputPath,
    [string]$ChangeSetName,
    [string]$InputsPath=(Join-Path $PSScriptRoot '../.local/deployment-inputs.json'),
    [string]$ObservationsPath,
    [string]$OutputsPath=(Join-Path $PSScriptRoot '../.local/verification/deployment-outputs.json')
)
$ErrorActionPreference='Stop'
$info=& python (Join-Path $PSScriptRoot 'verify-release-artifact.py') --directory $ArtifactDirectory --expected-revision $ExpectedRevision
if($LASTEXITCODE -ne 0){throw 'Artefacto no verificado.'}
$verified=$info|ConvertFrom-Json
if(@($verified.featureSet) -notcontains '002'){throw 'Se requiere artefacto002 completo.'}
if($ObservationsPath){
    $observation=Get-Content -LiteralPath $ObservationsPath -Raw|ConvertFrom-Json
    $observation|Add-Member -NotePropertyName provenance -NotePropertyValue 'OFFLINE_OBSERVATIONS' -Force
    $observation|Add-Member -NotePropertyName expectedRevision -NotePropertyValue $ExpectedRevision -Force
    $observation|Add-Member -NotePropertyName mode -NotePropertyValue $Mode -Force
    $observation|Add-Member -NotePropertyName artifactVerified -NotePropertyValue $true -Force
}else{
    $inputs=Get-Content -LiteralPath $InputsPath -Raw|ConvertFrom-Json
    if($inputs.Region -cne 'us-east-2' -or $inputs.AwsProfile -cne 'hackaton-aws-codigo-facilito'){throw 'Región/perfil fuera del acuerdo.'}
    function Read-Cloud([string[]]$Arguments,[switch]$AllowAbsent){
        $raw=& aws @Arguments --profile $inputs.AwsProfile --region $inputs.Region --output json --no-cli-pager 2>&1
        if($LASTEXITCODE -ne 0){
            if($AllowAbsent -and ($raw -join ' ') -match 'ResourceNotFoundException'){return @{}}
            throw 'No se confirmó una consulta AWS del auditor.'
        }
        return (($raw -join [char]10)|ConvertFrom-Json)
    }
    $stack=Read-Cloud @('cloudformation','describe-stacks','--stack-name','pasoclaro-demo')
    $outputs=@{};foreach($entry in $stack.Stacks[0].Outputs){$outputs[$entry.OutputKey]=$entry.OutputValue}
    $physical=Read-Cloud @('cloudformation','describe-stack-resource','--stack-name','pasoclaro-demo','--logical-resource-id','PrivateBucket')
    $observation=[ordered]@{mode=$Mode;region=$inputs.Region;expectedRevision=$ExpectedRevision;outputs=$outputs;
        physicalBucket=$physical.StackResourceDetail.PhysicalResourceId;artifactVerified=$true;eventPhase=$EventPhase;documentEventsExpected=(!$EventsDisabled);provenance='AWS_OBSERVED'}
    if($Mode -eq 'ChangeSet'){
        if(!$ChangeSetName){throw 'Se requiere change set ya preparado, sin ejecutar.'}
        $observation.changeSet=Read-Cloud @('cloudformation','describe-change-set','--stack-name','pasoclaro-demo','--change-set-name',$ChangeSetName)
    }else{
        if(!$outputs.DocumentFunctionName){throw 'El stack no tiene worker002.'}
        $identity=Read-Cloud @('sts','get-caller-identity');$observation.accountId=$identity.Account
        $bucket=$outputs.PrivateBucketName
        $observation.publicAccess=Read-Cloud @('s3api','get-public-access-block','--bucket',$bucket)
        $observation.versioning=Read-Cloud @('s3api','get-bucket-versioning','--bucket',$bucket)
        $observation.encryption=Read-Cloud @('s3api','get-bucket-encryption','--bucket',$bucket)
        $policy=Read-Cloud @('s3api','get-bucket-policy','--bucket',$bucket);$observation.bucketPolicy=$policy.Policy|ConvertFrom-Json
        $observation.lifecycle=Read-Cloud @('s3api','get-bucket-lifecycle-configuration','--bucket',$bucket)
        $observation.notifications=Read-Cloud @('s3api','get-bucket-notification-configuration','--bucket',$bucket)
        $observation.cors=Read-Cloud @('s3api','get-bucket-cors','--bucket',$bucket)
        $observation.api=Read-Cloud @('lambda','get-function-configuration','--function-name',$outputs.ApiFunctionName)
        $observation.worker=Read-Cloud @('lambda','get-function-configuration','--function-name',$outputs.DocumentFunctionName)
        $observation.apiConcurrency=Read-Cloud @('lambda','get-function-concurrency','--function-name',$outputs.ApiFunctionName) -AllowAbsent
        $observation.workerConcurrency=Read-Cloud @('lambda','get-function-concurrency','--function-name',$outputs.DocumentFunctionName) -AllowAbsent
        $observation.accountQuota=Read-Cloud @('lambda','get-account-settings')
        $observation.logGroups=Read-Cloud @('logs','describe-log-groups','--log-group-name-prefix','/aws/lambda/pasoclaro-demo-')
        $observation.async=Read-Cloud @('lambda','get-function-event-invoke-config','--function-name',$outputs.DocumentFunctionName)
        $permission=Read-Cloud @('lambda','get-policy','--function-name',$outputs.DocumentFunctionName);$observation.workerPermission=$permission.Policy|ConvertFrom-Json
        foreach($kind in @('api','worker')){
            $function=$observation[$kind];$role=$function.Role.Split('/')[-1]
            $observation[$kind+'Provisioned']=Read-Cloud @('lambda','list-provisioned-concurrency-configs','--function-name',$function.FunctionName)
            $inline=Read-Cloud @('iam','list-role-policies','--role-name',$role)
            $statements=@()
            foreach($name in $inline.PolicyNames){
                $document=Read-Cloud @('iam','get-role-policy','--role-name',$role,'--policy-name',$name)
                $statements+=@($document.PolicyDocument.Statement)
            }
            $observation[$kind+'Policy']=@{Statement=$statements}
            $observation[$kind+'Managed']=Read-Cloud @('iam','list-attached-role-policies','--role-name',$role)
            $file=Join-Path $ArtifactDirectory ('pasoclaro-'+$(if($kind -eq 'api'){'api'}else{'worker'})+'-lambda.zip')
            $observation[$kind+'ExpectedSha256']=[Convert]::ToBase64String([Security.Cryptography.SHA256]::HashData([IO.File]::ReadAllBytes($file)))
        }
        $observation.table=Read-Cloud @('dynamodb','describe-table','--table-name',$outputs.SessionTableName)
        $observation.ttl=Read-Cloud @('dynamodb','describe-time-to-live','--table-name',$outputs.SessionTableName)
        $apiId=([uri]$outputs.ApiBaseUrl).Host.Split('.')[0]
        $observation.httpApi=Read-Cloud @('apigatewayv2','get-api','--api-id',$apiId)
        $observation.stage=Read-Cloud @('apigatewayv2','get-stage','--api-id',$apiId,'--stage-name','$default')
        $observation.budget=Read-Cloud @('budgets','describe-budget','--account-id',$identity.Account,'--budget-name','pasoclaro-demo-monthly')
        $observation.budgetNotices=Read-Cloud @('budgets','describe-notifications-for-budget','--account-id',$identity.Account,'--budget-name','pasoclaro-demo-monthly')
        $observation.amplify=Read-Cloud @('amplify','get-app','--app-id',$outputs.AmplifyAppId)
    }
}
$private=[IO.Path]::ChangeExtension([IO.Path]::GetFullPath($OutputPath),'.observations-private.json')
[IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($private))|Out-Null
[IO.File]::WriteAllText($private,($observation|ConvertTo-Json -Depth 50),[Text.UTF8Encoding]::new($false))
& node (Join-Path $PSScriptRoot 'document-deployment-audit.mjs') $private $OutputPath
if($LASTEXITCODE -ne 0){throw 'Auditoría002 con comprobaciones pendientes o fallidas.'}
