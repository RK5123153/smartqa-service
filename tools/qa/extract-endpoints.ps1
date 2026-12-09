<#
  extract-endpoints.ps1
  ────────────────────────────────────────────────────────────────────────
  从源码扫描全部 Controller，抽出「HTTP 方法 + 完整路径」。
  这是快照脚本的端点清单来源（权威 = 源码，不是文档）。

  用法:
    powershell -NoProfile -ExecutionPolicy Bypass -File extract-endpoints.ps1
    powershell -NoProfile -ExecutionPolicy Bypass -File extract-endpoints.ps1 -Out endpoints.json
#>
param(
  [string]$RepoRoot = "F:\SystemFiles\Desktop\claudeAIGC\smartqa-service",
  [string]$Out       = ""
)

$ErrorActionPreference = "Stop"

$files = Get-ChildItem "$RepoRoot\*\src\main\java" -Recurse -Filter "*Controller.java" -ErrorAction SilentlyContinue
if (-not $files) { throw "no *Controller.java found under $RepoRoot" }

$results = New-Object System.Collections.Generic.List[object]

foreach ($f in $files) {
  $text  = Get-Content $f.FullName -Raw
  $lines = $text -split "`r?`n"

  # 模块名 = smartqa-<module>
  $module = ""
  if ($f.FullName -match 'smartqa-([a-z\-]+?)[\\/]src') { $module = $Matches[1] }
  $pkg = ""
  if ($text -match '(?m)^package\s+([\w\.]+);') { $pkg = $Matches[1] }

  # ── 找 class 级 @RequestMapping ──────────────────────────────────
  # 规则：出现在 `class Xxx` 声明行之前的最后一个 @RequestMapping("...") 是类级前缀。
  $classPrefix = ""
  $classLineIdx = -1
  for ($i = 0; $i -lt $lines.Count; $i++) {
    if ($lines[$i] -match '^\s*(?:public\s+|final\s+|abstract\s+)*class\s+\w+') {
      $classLineIdx = $i
      break
    }
  }
  if ($classLineIdx -gt 0) {
    for ($i = $classLineIdx - 1; $i -ge 0; $i--) {
      $l = $lines[$i]
      if ($l -match '@RequestMapping') {
        # 允许跨行：往后拼几行把 value 抓出来
        $chunk = ($lines[$i..([Math]::Min($i + 3, $lines.Count - 1))] -join ' ')
        if ($chunk -match '@RequestMapping\s*\(\s*(?:value\s*=\s*)?(?:\{\s*)?"([^"]*)"') {
          $classPrefix = $Matches[1]
        }
        break
      }
      if ($l -match '^\s*(import|package)\s') { break }
      if ($l -match '@\w+') { continue }
    }
  }

  # ── 方法级 mapping ───────────────────────────────────────────────
  for ($i = $classLineIdx + 1; $i -lt $lines.Count; $i++) {
    $l = $lines[$i]
    if ($l -notmatch '@(Get|Post|Put|Delete|Patch|Request)Mapping') { continue }

    $verb = switch -Regex ($l) {
      '@GetMapping'    { 'GET';    break }
      '@PostMapping'   { 'POST';   break }
      '@PutMapping'    { 'PUT';    break }
      '@DeleteMapping' { 'DELETE'; break }
      '@PatchMapping'  { 'PATCH';  break }
      default          { '' }
    }

    # 注解可能跨行，抓 4 行以内的 value
    $chunk = ($lines[$i..([Math]::Min($i + 4, $lines.Count - 1))] -join ' ')
    $sub = ""
    if ($chunk -match '@(?:Get|Post|Put|Delete|Patch|Request)Mapping\s*\(\s*(?:value\s*=\s*)?(?:\{\s*)?"([^"]*)"') {
      $sub = $Matches[1]
    }
    if ($verb -eq '' -and $chunk -match '@RequestMapping\s*\([^)]*method\s*=\s*(?:\{[^}]*)?RequestMethod\.(\w+)') {
      $verb = $Matches[1].ToUpper()
    }
    if ($verb -eq '') { $verb = 'GET' }   # @RequestMapping 无 method → 实际接受全部，记 GET

    # 找方法名（往后 12 行内第一个 `xxx(...)` 形式的方法声明）
    $mname = ""
    for ($j = $i + 1; $j -lt [Math]::Min($i + 14, $lines.Count); $j++) {
      if ($lines[$j] -match '(?:public|protected|private)\s+[\w<>\[\],\.\s\?]+\s+(\w+)\s*\(') {
        $mname = $Matches[1]
        break
      }
    }

    $full = ($classPrefix + $sub)
    if (-not $full.StartsWith('/')) { $full = '/' + $full }

    $results.Add([pscustomobject]@{
      module     = $module
      controller = $f.BaseName
      package    = $pkg
      method     = $verb
      path       = $full
      handler    = $mname
      file       = $f.FullName
    })
  }
}

$sorted = $results | Sort-Object path, method
$json = $sorted | ConvertTo-Json -Depth 5
if ($Out) {
  $json | Out-File -FilePath $Out -Encoding utf8
  "wrote $($sorted.Count) endpoints -> $Out"
} else {
  $json
}
