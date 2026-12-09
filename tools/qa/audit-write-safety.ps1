<#
  audit-write-safety.ps1
  ────────────────────────────────────────────────────────────────────────
  快照脚本发请求前必须知道：哪些写端点在「空 body {}」下会不会真的落库。
  判定依据 = 处理器方法参数类型（ReqVO）里有没有 @NotNull/@NotBlank/@NotEmpty。
    有  → 空 body 必然 400/10001，不会改动数据 → 可以安全探测
    没有 → 空 body 可能直接写库（静默丢数据）→ 标记 UNSAFE，探测时要特殊处理

  用法:
    powershell -NoProfile -ExecutionPolicy Bypass -File audit-write-safety.ps1 -Out write-safety.json
#>
param(
  [string]$RepoRoot = "F:\SystemFiles\Desktop\claudeAIGC\smartqa-service",
  [string]$EndpointsJson = "F:\SystemFiles\Desktop\claudeAIGC\smartqa-service\tools\qa\endpoints.json",
  [string]$Out = ""
)

$ErrorActionPreference = "Stop"

$eps = Get-Content $EndpointsJson -Raw | ConvertFrom-Json

# ── 全仓 VO 源码索引：简单类名 -> 文件路径 ───────────────────────────
$voIndex = @{}
$allJava = Get-ChildItem "$RepoRoot\*\src\main\java" -Recurse -Filter "*.java" -ErrorAction SilentlyContinue
foreach ($j in $allJava) {
  if (-not $voIndex.ContainsKey($j.BaseName)) { $voIndex[$j.BaseName] = $j.FullName }
}

# ── 写操作判定（按路径最后一段 / handler 名） ────────────────────────
$writeVerbRegex = '(?i)(create|update|delete|remove|save|set-default|setDefault|patch|move|rename|toggle|copy|install|register|invite|join|leave|review|pause|resume|run|cancel|action|upload|merge|purge|re-vectorize|migrate|download|reconnect|remark|feedback|read|enabled|credential|selection|upgrade|grant)'

$rows = New-Object System.Collections.Generic.List[object]

foreach ($e in $eps) {
  $isWrite = $false
  if ($e.method -in @('POST','PUT','PATCH','DELETE')) {
    if ($e.path -match $writeVerbRegex) { $isWrite = $true }
    # POST 默认按写处理（保守）：除明确只读的语义词
    elseif ($e.method -eq 'POST' -and $e.path -notmatch '(?i)(/list$|/detail$|/query$|/search$|/options$|/check$|/test$|/status$|/preview$|/progress$|/inventory$|/tree$|/content$|/catalog$|/history$|/last-turn$|/validate-trigger$|/suggested-questions$|/placeholders$|/type-presets$|/tools$|/types$|/categories$|/selection$|/list-all$|/queue/list$|/task/list$|/info$|/films$|/book-info$|/city-list$|/language-info$|/voices$|/roles$|/template$|/templates$|/prompt$|/projection$|/chats$)') {
      $isWrite = $true
    }
  }

  # ── 找处理器签名 ────────────────────────────────────────────────
  $sig = ""
  $paramTypes = @()
  $hasRequestBody = $false
  $hasValid = $false
  if ($e.file -and (Test-Path $e.file)) {
    $lines = (Get-Content $e.file -Raw) -split "`r?`n"
    for ($i = 0; $i -lt $lines.Count; $i++) {
      if ($lines[$i] -notmatch '@(Get|Post|Put|Delete|Patch|Request)Mapping') { continue }
      $chunk = ($lines[$i..([Math]::Min($i + 4, $lines.Count - 1))] -join ' ')
      $sub = ""
      if ($chunk -match '@(?:Get|Post|Put|Delete|Patch|Request)Mapping\s*\(\s*(?:value\s*=\s*)?(?:\{\s*)?"([^"]*)"') { $sub = $Matches[1] }
      if ($sub -ne '' -and -not $e.path.EndsWith($sub)) { continue }
      # 找方法签名（往下 14 行）
      for ($j = $i + 1; $j -lt [Math]::Min($i + 16, $lines.Count); $j++) {
        if ($lines[$j] -match '(?:public|protected|private)\s+[\w<>\[\],\.\s\?]+\s+(\w+)\s*\(') {
          if ($Matches[1] -ne $e.handler) { continue }
          $sig = ($lines[$j..([Math]::Min($j + 3, $lines.Count - 1))] -join ' ')
          break
        }
      }
      if ($sig) { break }
    }
  }
  if ($sig) {
    if ($sig -match '@RequestBody') { $hasRequestBody = $true }
    if ($sig -match '@Valid\b') { $hasValid = $true }
    foreach ($pm in [regex]::Matches($sig, '(\w+)\s+(\w+)\s*[,)]')) {
      $paramTypes += $pm.Groups[1].Value
    }
  }

  # ── 逐个 VO 查必填注解 ──────────────────────────────────────────
  $requiredFields = @()
  $voFiles = @()
  foreach ($pt in $paramTypes) {
    if (-not $voIndex.ContainsKey($pt)) { continue }
    $vf = $voIndex[$pt]
    $voFiles += $pt
    $vt = Get-Content $vf -Raw
    if ($vt -match '@(NotNull|NotBlank|NotEmpty)') {
      foreach ($fm in [regex]::Matches($vt, '@(NotNull|NotBlank|NotEmpty)[^\n]*\n\s*(?:@[^\n]*\n\s*)*private\s+[\w<>\[\],\.\s\?]+\s+(\w+)')) {
        $requiredFields += "$pt.$($fm.Groups[2].Value)"
      }
      if (-not $requiredFields) { $requiredFields += "$pt.(has-required-annotation)" }
    }
  }

  $rows.Add([pscustomobject]@{
    method          = $e.method
    path            = $e.path
    controller      = $e.controller
    handler         = $e.handler
    isWrite         = $isWrite
    hasRequestBody  = $hasRequestBody
    hasValid        = $hasValid
    paramTypes      = ($paramTypes -join ',')
    voFiles         = ($voFiles -join ',')
    requiredFields  = ($requiredFields -join ',')
    safeWithEmptyBody = (-not $isWrite) -or ($requiredFields.Count -gt 0)
    signature       = ($sig -replace '\s+', ' ').Trim()
  })
}

$json = $rows | Sort-Object path, method | ConvertTo-Json -Depth 5
if ($Out) { $json | Out-File -FilePath $Out -Encoding utf8; "wrote $($rows.Count) rows -> $Out" } else { $json }
