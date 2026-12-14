[CmdletBinding()]
param(
    [string]$AwsProfile='hackaton-aws-codigo-facilito',
    [ValidateSet('us-east-2')][string]$Region='us-east-2',
    [string]$StackName='pasoclaro-demo',
    [Parameter(Mandatory)][string]$OutputPath,
    [string]$ObservationsPath,
    [string]$WorkerRuntimeDirectory,
    [string]$ToolClassesDirectory,
    [switch]$RunServiceProbe
)
$ErrorActionPreference='Stop'
if($AwsProfile -cne 'hackaton-aws-codigo-facilito'){throw 'Perfil fuera del acuerdo revisado.'}
function Read-Cloud([string[]]$Arguments){
    $raw=& aws @Arguments --profile $AwsProfile --region $Region --output json --no-cli-pager 2>&1
    if($LASTEXITCODE -ne 0){throw 'Consulta AWS no confirmada. Renueva acceso o revisa permisos; no se muestran respuestas privadas.'}
    return (($raw -join [char]10)|ConvertFrom-Json)
}
if($ObservationsPath){
    if($RunServiceProbe){throw 'La observación offline no autoriza llamadas de servicio.'}
    $o=Get-Content -LiteralPath $ObservationsPath -Raw|ConvertFrom-Json
}else{
    $identity=Read-Cloud @('sts','get-caller-identity')
    $stack=Read-Cloud @('cloudformation','describe-stacks','--stack-name',$StackName)
    $physical=Read-Cloud @('cloudformation','describe-stack-resource','--stack-name',$StackName,'--logical-resource-id','PrivateBucket')
    $outputs=@{};foreach($entry in $stack.Stacks[0].Outputs){$outputs[$entry.OutputKey]=$entry.OutputValue}
    if(!$outputs.SessionTableName -or !$outputs.PrivateBucketName){throw 'Stack sin recursos001 identificados.'}
    $model=Read-Cloud @('bedrock','get-foundation-model','--model-identifier','amazon.nova-lite-v1:0')
    $quota=Read-Cloud @('lambda','get-account-settings')
    $bedrockQuotas=Read-Cloud @('service-quotas','list-service-quotas','--service-code','bedrock')
    $budget=Read-Cloud @('budgets','describe-budget','--account-id',$identity.Account,'--budget-name',($StackName+'-monthly'))
    $notices=Read-Cloud @('budgets','describe-notifications-for-budget','--account-id',$identity.Account,'--budget-name',($StackName+'-monthly'))
    $control=Read-Cloud @('dynamodb','get-item','--table-name',$outputs.SessionTableName,'--key','{"PK":{"S":"CONTROL#DEMO"},"SK":{"S":"LIMITS"}}','--consistent-read')
    $o=[pscustomobject]@{outputs=$outputs;physical=$physical;model=$model;quota=$quota;bedrockQuotas=$bedrockQuotas;budget=$budget;notices=$notices;control=$control}
}
function Counter($item,[string]$name){$property=$item.PSObject.Properties[$name];if($null -eq $property){return 0};return [long]$property.Value.N}
$item=$o.control.Item
$usedBedrock=Counter $item 'bedrockInvocations';$usedAnalysis=Counter $item 'analysisAttempts';$usedSessions=Counter $item 'sessionsCreated'
$checks=[ordered]@{
    fixedRegion=$Region -ceq 'us-east-2'
    bucketIdentity=$o.physical.StackResourceDetail.PhysicalResourceId -ceq $o.outputs.PrivateBucketName
    modelIdentity=$o.model.modelDetails.modelId -ceq 'amazon.nova-lite-v1:0'
    modelActive=$o.model.modelDetails.modelLifecycle.status -ceq 'ACTIVE'
    regionalOnDemand=@($o.model.modelDetails.inferenceTypesSupported) -contains 'ON_DEMAND'
    sharedLambdaQuota=[long]$o.quota.AccountLimit.ConcurrentExecutions -ge 10
    withinAccountBudget=$null -ne $o.budget.Budget.CalculatedSpend.ActualSpend.Amount -and [decimal]$o.budget.Budget.CalculatedSpend.ActualSpend.Amount -lt 10
    accountBudget=[decimal]$o.budget.Budget.BudgetLimit.Amount -eq 10 -and $o.budget.Budget.BudgetLimit.Unit -eq 'USD' -and $o.budget.Budget.TimeUnit -eq 'MONTHLY' -and @($o.budget.Budget.CostFilters.PSObject.Properties|Where-Object {$null -ne $_}).Count -eq 0
    budgetAlerts=(@($o.notices.Notifications.Threshold|Sort-Object) -join ',') -eq '50,80,100'
    controlEnabled=$item.enabled.BOOL -eq $true
    sessionCapacity=(100-$usedSessions) -ge 25
    analysisCapacity=(300-$usedAnalysis) -ge 60
    generationCapacity=(20-$usedBedrock) -ge 4
}
$report=[ordered]@{observedAt=[datetime]::UtcNow.ToString('o');region=$Region;modelId='amazon.nova-lite-v1:0';
    checks=$checks;observedAccountSpend=$o.budget.Budget.CalculatedSpend.ActualSpend.Amount;sessionsRemaining=(100-$usedSessions);analysisRemaining=(300-$usedAnalysis);bedrockRemaining=(20-$usedBedrock);
    modelQuotas=@($o.bedrockQuotas.Quotas|Where-Object {$_.QuotaName -match '(?i)Nova.*Lite'}|ForEach-Object {@{name=$_.QuotaName;value=$_.Value}});
    provenance=if($ObservationsPath){'OFFLINE_OBSERVATIONS'}else{'AWS_METADATA_ONLY'};
    result=if(@($checks.Values|Where-Object {$_ -ne $true}).Count -eq 0){'PASS'}else{'BLOCKED'}}
if($RunServiceProbe -and $report.result -eq 'PASS'){
    if(!$WorkerRuntimeDirectory -or !$ToolClassesDirectory){throw 'La prueba exige runtime y CLI de artefacto verificado.'}
    $probePath=[IO.Path]::ChangeExtension([IO.Path]::GetFullPath($OutputPath),'.services-private.json')
    $classpath=$ToolClassesDirectory+[IO.Path]::PathSeparator+$WorkerRuntimeDirectory+[IO.Path]::PathSeparator+(Join-Path $WorkerRuntimeDirectory 'lib/*')
    $savedProfile=$env:AWS_PROFILE;$savedRegion=$env:AWS_REGION
    try{
        $env:AWS_PROFILE=$AwsProfile;$env:AWS_REGION=$Region
        if(!$env:JAVA_HOME){throw 'Configura JAVA_HOME con JDK21.'}
        $java=Join-Path $env:JAVA_HOME 'bin/java'
        $awsExecutable=(Get-Command aws -CommandType Application).Source
        & $java -cp $classpath PrepareDemoGuide --mode probe --aws-executable $awsExecutable --table $o.outputs.SessionTableName --bucket $o.outputs.PrivateBucketName --output $probePath
        if($LASTEXITCODE -ne 0){$report.result='BLOCKED';$report.serviceProbe='BLOCKED'}
        else{
            $probe=Get-Content -LiteralPath $probePath -Raw|ConvertFrom-Json
            if($probe.result -ne 'PASS' -or $probe.region -ne $Region -or $probe.modelId -ne $report.modelId){throw 'La prueba no corresponde al modelo/región.'}
            $report.serviceProbe='PASS';$report.provenance='AWS_SERVICES_VERIFIED';$report.contextHash=$probe.contextHash
            $report.usage=$probe.usage;$report.bedrockRemainingAfterProbe=(19-$usedBedrock)
        }
    }finally{$env:AWS_PROFILE=$savedProfile;$env:AWS_REGION=$savedRegion}
}
$path=[IO.Path]::GetFullPath($OutputPath);[IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($path))|Out-Null
[IO.File]::WriteAllText($path,($report|ConvertTo-Json -Depth 12),[Text.UTF8Encoding]::new($false))
Write-Output ('Preflight '+$report.result+'; procedencia '+$report.provenance)
if($report.result -ne 'PASS'){throw 'Preflight bloqueado; no se modificaron modelo/región ni contadores.'}
