param([Parameter(Mandatory)][string]$ArtifactDirectory,
    [ValidateSet('Deployed','ChangeSet')][string]$Mode='Deployed',
    [ValidateSet("Disabled","EnableOnly")][string]$EventPhase="Disabled",[switch]$EventsDisabled,
    [string]$InputsPath=(Join-Path $PSScriptRoot "../.local/deployment-inputs.json"),[string]$ExpectedRevision,[string]$OutputPath,[string]$ChangeSetName,[string]$ObservationsPath)
$releaseManifest=Join-Path $ArtifactDirectory 'release-manifest.json'
if(Test-Path -LiteralPath $releaseManifest){
    $manifest=Get-Content -LiteralPath $releaseManifest -Raw|ConvertFrom-Json
    if(@($manifest.featureSet) -contains '002'){
        if(!$ExpectedRevision){$ExpectedRevision=$manifest.sourceRevision}
        if(!$OutputPath){$OutputPath=Join-Path $PSScriptRoot '../.local/verification/002-infrastructure.json'}
        & (Join-Path $PSScriptRoot 'verify-document-infrastructure.ps1') -Mode $Mode -InputsPath $InputsPath -EventPhase $EventPhase -EventsDisabled:$EventsDisabled -ArtifactDirectory $ArtifactDirectory -ExpectedRevision $ExpectedRevision -OutputPath $OutputPath -ChangeSetName $ChangeSetName -ObservationsPath $ObservationsPath
        return
    }
}
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$private=Join-Path $root '.local/verification'
$inputs=Get-Content (Join-Path $root '.local/deployment-inputs.json') -Raw|ConvertFrom-Json
$outputs=Get-Content (Join-Path $private 'deployment-outputs.json') -Raw|ConvertFrom-Json
$artifactInfo=& python (Join-Path $PSScriptRoot 'verify-release-artifact.py') --directory $ArtifactDirectory --expected-revision $outputs.PublishedRevision
if($LASTEXITCODE -ne 0){throw 'El artefacto no corresponde a la revisión desplegada.'}
$bundle=$artifactInfo|ConvertFrom-Json
function Read-Aws([string]$Name,[string[]]$Arguments) {
    $raw=& aws @Arguments --profile $inputs.AwsProfile --region $inputs.Region --output json --no-cli-pager
    if($LASTEXITCODE -ne 0){throw ('AWS audit failed: '+$Name)}
    [IO.File]::WriteAllText((Join-Path $private ('aws-'+$Name+'.json')),($raw -join "`n"))
    return ($raw|ConvertFrom-Json)
}
$checks=[ordered]@{}
$block=Read-Aws 'public-access' @('s3api','get-public-access-block','--bucket',$outputs.PrivateBucketName)
$checks.publicAccessBlocked=@($block.PublicAccessBlockConfiguration.PSObject.Properties.Value|Where-Object {$_ -ne $true}).Count -eq 0
$version=Read-Aws 'bucket-versioning' @('s3api','get-bucket-versioning','--bucket',$outputs.PrivateBucketName)
$checks.versioning=$version.Status -eq 'Enabled'
$bundleHead=Read-Aws 'template-bundle-head' @('s3api','head-object','--bucket',$outputs.PrivateBucketName,'--key',($bundle.prefix+'schema.json'))
$checks.templateBundleMatchesArtifact=$bundleHead.Metadata.sha256 -eq $bundle.bundleHash -and $bundleHead.VersionId -and $bundleHead.VersionId -ne 'null'
$anonymous=Invoke-WebRequest -Uri ('https://'+$outputs.PrivateBucketName+'.s3.'+$inputs.Region+'.amazonaws.com/'+$bundle.prefix+'form.pdf') -Method Head -SkipHttpErrorCheck -TimeoutSec 20
$checks.anonymousS3Denied=$anonymous.StatusCode -eq 403
$encryption=Read-Aws 'bucket-encryption' @('s3api','get-bucket-encryption','--bucket',$outputs.PrivateBucketName)
$checks.encryption=$encryption.ServerSideEncryptionConfiguration.Rules[0].ApplyServerSideEncryptionByDefault.SSEAlgorithm -eq 'AES256'
$policy=Read-Aws 'bucket-policy' @('s3api','get-bucket-policy','--bucket',$outputs.PrivateBucketName)
$policyDocument=$policy.Policy|ConvertFrom-Json
$checks.tlsOnly=@($policyDocument.Statement|Where-Object {$_.Effect -eq 'Deny' -and $_.Condition.Bool.'aws:SecureTransport' -eq 'false'}).Count -gt 0
$lifecycle=Read-Aws 'lifecycle' @('s3api','get-bucket-lifecycle-configuration','--bucket',$outputs.PrivateBucketName)
$checks.lifecycle=@($lifecycle.Rules|Where-Object {$_.Status -eq 'Enabled' -and ($_.Prefix -eq 'exports/' -or $_.Filter.Prefix -eq 'exports/') -and $_.Expiration.Days -eq 1 -and $_.NoncurrentVersionExpiration.NoncurrentDays -eq 1}).Count -eq 1
$ttl=Read-Aws 'ttl' @('dynamodb','describe-time-to-live','--table-name',$outputs.SessionTableName)
$checks.ttl=$ttl.TimeToLiveDescription.TimeToLiveStatus -eq 'ENABLED' -and $ttl.TimeToLiveDescription.AttributeName -eq 'expiresAt'
$table=Read-Aws 'table' @('dynamodb','describe-table','--table-name',$outputs.SessionTableName)
$checks.tableOnDemand=$table.Table.BillingModeSummary.BillingMode -eq 'PAY_PER_REQUEST' -and @($table.Table.GlobalSecondaryIndexes|Where-Object {$null -ne $_}).Count -eq 0
$config=Read-Aws 'lambda-config' @('lambda','get-function-configuration','--function-name',$outputs.ApiFunctionName)
$zip=Join-Path $ArtifactDirectory 'pasoclaro-api-lambda.zip'
$localHash=[Convert]::ToBase64String([Security.Cryptography.SHA256]::HashData([IO.File]::ReadAllBytes($zip)))
$checks.exactCiZip=$config.CodeSha256 -eq $localHash
$checks.runtime=$config.Runtime -eq 'java21' -and $config.MemorySize -eq 1024 -and $config.Timeout -eq 25
$checks.releaseSha=$config.Environment.Variables.PASOCLARO_RELEASE_SHA -eq $outputs.PublishedRevision
$concurrency=Read-Aws 'concurrency' @('lambda','get-function-concurrency','--function-name',$outputs.ApiFunctionName)
$checks.sharedConcurrency=$null -eq $concurrency.ReservedConcurrentExecutions
$stack=Read-Aws 'resources' @('cloudformation','list-stack-resources','--stack-name','pasoclaro-demo')
$role=($stack.StackResourceSummaries|Where-Object LogicalResourceId -eq 'ApiRole').PhysicalResourceId
$iam=Read-Aws 'iam' @('iam','get-role-policy','--role-name',$role,'--policy-name','SessionAndPdf')
$allows=@($iam.PolicyDocument.Statement|Where-Object Effect -eq 'Allow')
$checks.noWildcardAllowActions=@($allows.Action|Where-Object {$_ -match '\*'}).Count -eq 0
$checks.only001Services=@($allows.Action|Where-Object {$_ -notmatch '^(dynamodb|s3|logs):'}).Count -eq 0
$account=$config.Role.Split(':')[4]
$expectedResources=@(('arn:aws:dynamodb:'+$inputs.Region+':'+$account+':table/'+$outputs.SessionTableName),
    ('arn:aws:s3:::'+$outputs.PrivateBucketName+'/templates/taller-demo/v1/*'),
    ('arn:aws:s3:::'+$outputs.PrivateBucketName+'/exports/*'),('arn:aws:s3:::'+$outputs.PrivateBucketName),
    ('arn:aws:logs:'+$inputs.Region+':'+$account+':log-group:/aws/lambda/pasoclaro-demo-api:*'))
$checks.scopedIamResources=@($allows.Resource|Where-Object {$_ -notin $expectedResources}).Count -eq 0
$apiId=([uri]$outputs.ApiBaseUrl).Host.Split('.')[0]
$api=Read-Aws 'http-api' @('apigatewayv2','get-api','--api-id',$apiId)
$checks.exactCorsOrigin=@($api.CorsConfiguration.AllowOrigins).Count -eq 1 -and $api.CorsConfiguration.AllowOrigins[0] -eq $outputs.FrontendUrl
$stage=Read-Aws 'http-stage' @('apigatewayv2','get-stage','--api-id',$apiId,'--stage-name','$default')
$checks.throttle=$stage.DefaultRouteSettings.ThrottlingRateLimit -eq 5 -and $stage.DefaultRouteSettings.ThrottlingBurstLimit -eq 10
$checks.gatewayLogFields=$stage.AccessLogSettings.Format -eq '{"requestId":"$context.requestId","status":"$context.status","latency":"$context.responseLatency"}'
$identity=Read-Aws 'identity-private' @('sts','get-caller-identity')
$budget=Read-Aws 'budget' @('budgets','describe-budget','--account-id',$identity.Account,'--budget-name','pasoclaro-demo-monthly')
$checks.accountBudget=[decimal]$budget.Budget.BudgetLimit.Amount -eq 10 -and $budget.Budget.TimeUnit -eq 'MONTHLY' -and @($budget.Budget.CostFilters.PSObject.Properties|Where-Object {$null -ne $_}).Count -eq 0
$notices=Read-Aws 'budget-notifications' @('budgets','describe-notifications-for-budget','--account-id',$identity.Account,'--budget-name','pasoclaro-demo-monthly')
$checks.threeAlerts=(@($notices.Notifications.Threshold|Sort-Object) -join ',') -eq '50,80,100'
$logs=Read-Aws 'lambda-logs' @('logs','filter-log-events','--log-group-name','/aws/lambda/pasoclaro-demo-api')
$text=$logs.events.message -join "`n"
$access=Get-Content (Join-Path $private 'public-session-access.json') -Raw|ConvertFrom-Json
$keyPath=Join-Path $private 'revoked-key-private.json'
[IO.File]::WriteAllText($keyPath,(@{PK=@{S=('SESSION#'+$access.sessionId)};SK=@{S='META'}}|ConvertTo-Json -Depth 4))
$marker=Read-Aws 'revoked-marker-private' @('dynamodb','get-item','--table-name',$outputs.SessionTableName,'--key',('file://'+$keyPath),'--consistent-read')
$markerKeys=@('PK','SK','sessionId','tokenHash','accessState','expiresAt','revokedAt','cleanupState')
$checks.minimalRevocationMarker=$marker.Item.accessState.S -eq 'REVOKED' -and @($marker.Item.PSObject.Properties.Name).Count -eq 8 -and @($marker.Item.PSObject.Properties.Name|Where-Object {$_ -notin $markerKeys}).Count -eq 0
$versions=Read-Aws 'revoked-export-versions' @('s3api','list-object-versions','--bucket',$outputs.PrivateBucketName,'--prefix',('exports/'+$access.sessionId+'/'))
$checks.revokedVersionsRemoved=@($versions.Versions|Where-Object {$null -ne $_}).Count -eq 0 -and @($versions.DeleteMarkers|Where-Object {$null -ne $_}).Count -eq 0
$group=Read-Aws 'log-retention' @('logs','describe-log-groups','--log-group-name-prefix','/aws/lambda/pasoclaro-demo-api')
$checks.sevenDayLogs=$group.logGroups[0].retentionInDays -eq 7
$checks.noSensitiveLogContent=!$text.Contains($access.token) -and !$text.Contains('Nora Demo AWS') -and !$text.Contains('Nora Corregida Demo') -and !$text.Contains('Calle Nube 123') -and $text -notmatch 'Authorization: Bearer'
$cold=@($logs.events|Where-Object {$_.message -match 'Init Duration:'}|ForEach-Object {if($_.message -match 'Init Duration: ([0-9.]+) ms'){[double]$Matches[1]}})
$summary=[ordered]@{observedAt=[datetime]::UtcNow.ToString('o');checks=$checks;coldInitMilliseconds=$cold;sourceRevision=$outputs.PublishedRevision;result=if(@($checks.Values|Where-Object {$_ -ne $true}).Count -eq 0){'PASS'}else{'FAIL'}}
[IO.File]::WriteAllText((Join-Path $private 'aws-audit-summary.json'),($summary|ConvertTo-Json -Depth 8))
$summary|ConvertTo-Json -Depth 8
if($summary.result -ne 'PASS'){throw 'AWS audit has failed checks.'}
