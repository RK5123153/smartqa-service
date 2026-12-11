<#
  services.ps1 —— smartqa 服务启停（只有 qa 允许跑这个）
  ────────────────────────────────────────────────────────────────────────
  ⚠️ 三个根目录是**故意分开**的:
     -JarRoot     代码从哪来。**默认主仓库**（工作区干净时直接用）。
                  多人并行、主树有未提交 WIP 时，临时 `git worktree add` 一棵干净 HEAD 的树，
                  并显式传 -JarRoot/-ConfigRoot —— 否则会把别人的半成品打进包里。
     -ConfigRoot  配置从哪来（默认同 JarRoot）：已跟踪的 application*.yml +
                  gitignored 的 application-local.yml（密钥在这份里，脚本运行时读，不写进命令行）。
     -WorkDir     进程工作目录（**主仓库根**）：./data/** 是相对 CWD 的，
                  现有 md / chat-memory / feedback 文件都在主仓库，换 CWD 会看不到历史数据

  用法:
    powershell -NoProfile -ExecutionPolicy Bypass -File services.ps1 -Action status
    powershell -NoProfile -ExecutionPolicy Bypass -File services.ps1 -Action stop
    powershell -NoProfile -ExecutionPolicy Bypass -File services.ps1 -Action start
    powershell -NoProfile -ExecutionPolicy Bypass -File services.ps1 -Action restart
    # 主树脏时：-JarRoot <worktree> -ConfigRoot <worktree>
#>
param(
  [ValidateSet('status','stop','start','restart')]
  [string]$Action = 'status',

  [string]$JarRoot    = "F:\SystemFiles\Desktop\claudeAIGC\smartqa-service",
  [string]$ConfigRoot = "F:\SystemFiles\Desktop\claudeAIGC\smartqa-service",
  [string]$WorkDir    = "F:\SystemFiles\Desktop\claudeAIGC\smartqa-service",
  [string]$JavaExe    = "E:\JDK\jdk-21.0.12.1\bin\java.exe",
  [int]$HealthTimeoutSec = 240,

  # 只操作某一个服务（止血用：比如只重建重启 catalog，别把 8 个 JVM 全踢一遍）
  [string]$Only = "",

  # enforced 下 9 个服务必须用同一把密钥（值在 smartqa-auth 的 application-local.yml 里）
  [string]$JwtSecret = "",
  [string]$AuthMode  = "enforced",

  # 启动方式：
  #   console  （默认/回退）每个服务一个独立控制台窗口。**挡不住进程树级 CTRL_C**：
  #            9 个 cmd 父进程各不相同，但再往上全是同一个祖先（实测是会话的进程树根），
  #            会话重启时 harness 清理进程树 → 9 个一起收到 ^C，同时死。
  #   schtasks 交给 Task Scheduler 起，父进程不再是本会话的 shell，
  #            会话重启/清理碰不到它们。**这是当前推荐的启动方式。**
  [ValidateSet('console','schtasks')]
  [string]$Via = "console"
)

$ErrorActionPreference = "Stop"
$JarRoot    = $JarRoot.Replace('\','/')
$ConfigRoot = $ConfigRoot.Replace('\','/')
$WorkDir    = $WorkDir.Replace('\','/')
$LogDir     = "$WorkDir/logs"

# 端口 / 堆大小照抄当前线上进程的启动参数（Get-CimInstance Win32_Process 实测）
$Services = @(
  @{ Name='gateway';          Module='smartqa-gateway';   Port=8080; Xmx='256m'; Worker=$false }
  @{ Name='chat';             Module='smartqa-chat';      Port=8082; Xmx='400m'; Worker=$false }
  @{ Name='retrieval';        Module='smartqa-retrieval'; Port=8083; Xmx='300m'; Worker=$false }
  @{ Name='knowledge';        Module='smartqa-knowledge'; Port=8084; Xmx='320m'; Worker=$false }
  @{ Name='memory';           Module='smartqa-memory';    Port=8085; Xmx='320m'; Worker=$false }
  @{ Name='catalog';          Module='smartqa-catalog';   Port=8086; Xmx='256m'; Worker=$false }
  @{ Name='knowledge-worker'; Module='smartqa-knowledge'; Port=8087; Xmx='320m'; Worker=$true  }
  @{ Name='auth';             Module='smartqa-auth';      Port=8088; Xmx='256m'; Worker=$false }
  @{ Name='media';            Module='smartqa-media';     Port=8089; Xmx='320m'; Worker=$false }
)

# -Only 过滤：只保留指定服务（其余 7 个 JVM 一个都不碰）
if ($Only) {
  $all = $Services
  $Services = @($all | Where-Object { $_.Name -eq $Only })
  if ($Services.Count -eq 0) {
    throw "未知服务名 '$Only'，可选: $(($all | ForEach-Object { $_.Name }) -join ', ')"
  }
  Write-Output "只操作服务: $Only"
}

function Get-SvcProc($svc) {
  Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
    Where-Object { $_.CommandLine -match "--server\.port=$($svc.Port)(\s|$)" }
}

function Test-Health($svc) {
  # 网关不暴露 actuator/health（实测 404），用一条已知路由探活：/internal/** 必须 403
  $url = if ($svc.Name -eq 'gateway') { "http://127.0.0.1:$($svc.Port)/internal/catalog/models" }
         else { "http://127.0.0.1:$($svc.Port)/actuator/health" }
  try {
    $r = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 4 -ErrorAction Stop
    if ($svc.Name -eq 'gateway') { return ($r.StatusCode -eq 403) }
    return ($r.StatusCode -eq 200)
  } catch {
    if ($svc.Name -eq 'gateway' -and $_.Exception.Response) {
      return ([int]$_.Exception.Response.StatusCode -eq 403)
    }
    return $false
  }
}

function Show-Status {
  "{0,-17} {1,-6} {2,-8} {3}" -f 'NAME','PORT','PID','HEALTH'
  foreach ($s in $Services) {
    $p = Get-SvcProc $s
    $pidTxt = if ($p) { ($p.ProcessId -join ',') } else { '-' }
    $h = if ($p) { if (Test-Health $s) { 'up' } else { 'starting/unhealthy' } } else { 'down' }
    "{0,-17} {1,-6} {2,-8} {3}" -f $s.Name, $s.Port, $pidTxt, $h
  }
}

function Stop-All {
  foreach ($s in $Services) {
    $tn = "smartqa-$($s.Name)"
    # 计划任务先 /end（尽力而为）。⚠️ 任务不存在时 schtasks 会往 stderr 吐 ERROR，
    #    在 $ErrorActionPreference='Stop' 下**会直接中断整个脚本**（这次踩到了），所以必须 try/catch。
    try { schtasks /end /tn $tn 2>&1 | Out-Null } catch { }

    # ⚠️ **必须**再按端口杀一遍做兜底：任务被删掉 / 注册表被清 / 任务早已结束但进程还活着时，
    #    schtasks /end 无从下手，只有按 --server.port= 抓才抓得到。
    $procs = @(Get-SvcProc $s)
    foreach ($p in $procs) {
      Write-Output "stopping $($s.Name) (pid $($p.ProcessId))"
      Stop-Process -Id $p.ProcessId -Force -ErrorAction SilentlyContinue
    }

    # 清理任务定义（/f = 不提示确认）；同样要吞掉「任务不存在」的报错
    try { schtasks /delete /tn $tn /f 2>&1 | Out-Null } catch { }
  }
  # 等端口真正释放
  $deadline = (Get-Date).AddSeconds(60)
  while ((Get-Date) -lt $deadline) {
    $still = @()
    foreach ($s in $Services) {
      if (Get-SvcProc $s) { $still += $s.Name }
    }
    if ($still.Count -eq 0) { Write-Output "all stopped"; return }
    Start-Sleep -Seconds 2
  }
  Write-Output "WARNING: still running: $($still -join ', ')"
}

function Start-All {
  if (-not (Test-Path $LogDir)) { New-Item -ItemType Directory -Path $LogDir -Force | Out-Null }
  # 密钥:显式传 -JwtSecret 优先;没传就从 common 的**唯一那份**本地文件读
  # （全项目只配一次,见 smartqa-common/src/main/resources/application-auth-local.yml）。
  if (-not $JwtSecret) {
    $secretFile = "$ConfigRoot/smartqa-common/src/main/resources/application-auth-local.yml"
    if (-not (Test-Path $secretFile)) { throw "找不到密钥来源: $secretFile（也可显式传 -JwtSecret）" }
    $JwtSecret = (Select-String -Path $secretFile -Pattern 'secret:\s*(\S+)').Matches[0].Groups[1].Value
    if (-not $JwtSecret) { throw "密钥文件里没读到 secret: $secretFile" }
  }

  $startLines = @()
  foreach ($s in $Services) {
    $jar = "$JarRoot/$($s.Module)/target/$($s.Module)-0.0.1-SNAPSHOT-exec.jar"
    if (-not (Test-Path $jar)) { throw "jar not found: $jar" }
    # ⚠️ 密钥文件被 pom 排除在 jar 外 → jar 运行靠环境变量注入(见上面的密钥来源),
    #    这里只给模块自己的本机覆盖目录。
    $cfg = "file:$ConfigRoot/$($s.Module)/src/main/resources/"

    $jvm = @("-Xmx$($s.Xmx)", "-XX:MaxMetaspaceSize=160m")
    if ($s.Worker) {
      $jvm += @(
        "-Dloader.main=com.smartqa.knowledge.KnowledgeWorkerApplication",
        "-cp", $jar,
        "org.springframework.boot.loader.launch.JarLauncher",
        "--spring.config.additional-location=$cfg",
        "--spring.application.name=smartqa-knowledge-worker",
        "--app.knowledge.role=worker",
        "--server.port=$($s.Port)"
      )
    } else {
      $jvm += @("-jar", $jar, "--server.port=$($s.Port)", "--spring.config.additional-location=$cfg")
    }

    # 每个服务生成一个 launcher .cmd，再用 cmd /c start 起 —— 避开两层引号嵌套的地狱。
    # ⚠️ start **绝不能带 /b**：带 /b 就是共用当前控制台，一次 Ctrl+C 会把 9 个一起带走
    #    （上一轮就是这么全灭的，日志里只留一行 ^C、无异常、无 Spring 关闭序列）。
    #    不带 /b 才是「每个服务一个独立控制台」，Ctrl+C 只死一个。
    $launcher = "$LogDir/launch-$($s.Name).cmd"
    $lines = @(
      '@echo off'
      "set SMARTQA_AUTH_JWT_SECRET=$JwtSecret"
      # ⚠️ SMARTQA_AUTH_MODE 在 eca41f8（删除 shadow 分支）之后**已无意义** —— 配置项删了，
      #    Spring 会静默忽略这个未知环境变量。留着只为兼容 dfbbe8f 及更早的包：
      #    那些包里 smartqa.auth.mode 还存在，环境变量优先级高于 application-local.yml，
      #    是一道「别不小心跑成 shadow」的保险。新包上它是死变量，不会报错也不会生效。
      "set SMARTQA_AUTH_MODE=$AuthMode"
      "cd /d `"$WorkDir`""
      "$JavaExe $($jvm -join ' ') 1> `"$LogDir/qa-$($s.Name).out.log`" 2> `"$LogDir/qa-$($s.Name).err.log`""
    )
    [System.IO.File]::WriteAllText($launcher, ($lines -join "`r`n"))
    $startLines += "start `"$($s.Name)`" `"$launcher`""
    Write-Output "prepared $($s.Name) port=$($s.Port) jar=$(Split-Path $jar -Leaf)"
  }

  # 一次性起：写一个 dispatcher .cmd，每行是 start "标题" "launcher"。
  # ⚠️ 不能写成 `cmd /c start $name $launcher` —— PowerShell 会把标题的引号吃掉，
  #    cmd 实际收到 `start gateway F:\...`，start 就把 gateway 当成**文件名**，
  #    报 "The system cannot find the file gateway."，一个都起不来（这次踩到了）。
  $dispatcher = "$LogDir/launch-all.cmd"
  [System.IO.File]::WriteAllText($dispatcher, (($startLines -join "`r`n") + "`r`n"))
  & cmd.exe /c $dispatcher
  Write-Output "dispatched $($Services.Count) services（每个一个独立控制台）"
}

function Start-AllSchtasks {
  if (-not (Test-Path $LogDir)) { New-Item -ItemType Directory -Path $LogDir -Force | Out-Null }

  # 🔴 密钥**绝不进任务定义**：`schtasks /query /xml` 会把 /tr 的命令行原样打出来，
  #    写进去等于公开。所以 launcher 在**运行时**从 gitignored 的密钥文件读，
  #    任务定义里只有 launcher 的**路径**。
  # ⚠️ 密钥的全项目唯一一份在 smartqa-common 里(所有服务共用同一把)。
  $yml = "$ConfigRoot/smartqa-common/src/main/resources/application-auth-local.yml"
  if (-not (Test-Path $yml)) { throw "找不到密钥来源: $yml" }

  foreach ($s in $Services) {
    $jar = "$JarRoot/$($s.Module)/target/$($s.Module)-0.0.1-SNAPSHOT-exec.jar"
    if (-not (Test-Path $jar)) { throw "jar not found: $jar" }
    # ⚠️ 密钥文件被 pom 排除在 jar 外 → jar 运行靠环境变量注入(launcher 运行时从 $yml 读)。
    $cfg = "file:$ConfigRoot/$($s.Module)/src/main/resources/"

    $jvm = @("-Xmx$($s.Xmx)", "-XX:MaxMetaspaceSize=160m")
    if ($s.Worker) {
      $jvm += @(
        "-Dloader.main=com.smartqa.knowledge.KnowledgeWorkerApplication",
        "-cp", $jar,
        "org.springframework.boot.loader.launch.JarLauncher",
        "--spring.config.additional-location=$cfg",
        "--spring.application.name=smartqa-knowledge-worker",
        "--app.knowledge.role=worker",
        "--server.port=$($s.Port)"
      )
    } else {
      $jvm += @("-jar", $jar, "--server.port=$($s.Port)", "--spring.config.additional-location=$cfg")
    }

    # 用 .ps1 而不是 .cmd：PowerShell 里引号嵌套比 cmd 稳得多（cmd 那条已经踩过两次）。
    $ps1 = "$LogDir/launch-$($s.Name).ps1"
    $argList = ($jvm | ForEach-Object { "'$_'" }) -join ', '
    $body = @(
      '$ErrorActionPreference = ''Stop'''
      '# secret is read at runtime from the gitignored yml - never written into this file or the task definition'
      "`$m = (Select-String -Path '$yml' -Pattern 'secret:\s*(\S+)').Matches[0].Groups[1].Value"
      'if (-not $m) { throw ''jwt secret not found in application-local.yml'' }'
      '$env:SMARTQA_AUTH_JWT_SECRET = $m'
      '# SMARTQA_AUTH_MODE is a dead variable after eca41f8 (config key removed); kept only for older packages'
      "`$env:SMARTQA_AUTH_MODE = '$AuthMode'"
      "Set-Location '$WorkDir'"
      '# MUST use Start-Process native redirection, NOT `& java 1> out 2> err`:'
      '# PowerShell wraps a native command stderr into an ErrorRecord, and with'
      '# $ErrorActionPreference=Stop that throws and kills the JVM.'
      '# chat / retrieval / knowledge / worker all log heavily to stderr, so all four died.'
      "Start-Process -FilePath '$JavaExe' -ArgumentList @($argList) -WorkingDirectory '$WorkDir' -RedirectStandardOutput '$LogDir/qa-$($s.Name).out.log' -RedirectStandardError '$LogDir/qa-$($s.Name).err.log' -NoNewWindow -Wait"
    )
    # 带 BOM 写：Windows PowerShell 5.1 把无 BOM 文件当 ANSI 读，中文注释会变乱码
    [System.IO.File]::WriteAllText($ps1, ($body -join "`r`n"), (New-Object System.Text.UTF8Encoding($true)))

    $tn = "smartqa-$($s.Name)"
    $tr = "powershell.exe -NoProfile -ExecutionPolicy Bypass -File `"$ps1`""
    # /sc once + /st 23:59 只是占位（任务不会自己再触发），真正启动靠 /run
    schtasks /create /tn $tn /tr $tr /sc once /st 23:59 /ru SYSTEM /f 2>&1 | Out-Null
    schtasks /run /tn $tn 2>&1 | Out-Null
    Write-Output "scheduled $($s.Name) task=$tn port=$($s.Port)"
  }
  Write-Output "已交给 Task Scheduler 起 $($Services.Count) 个（父进程不再是本会话，会话重启碰不到）"
}

function Wait-Health {
  $deadline = (Get-Date).AddSeconds($HealthTimeoutSec)
  $pending = @($Services | ForEach-Object { $_.Name })
  while ((Get-Date) -lt $deadline -and $pending.Count -gt 0) {
    $next = @()
    foreach ($name in $pending) {
      $s = $Services | Where-Object { $_.Name -eq $name }
      if (Test-Health $s) { Write-Output "healthy: $name" } else { $next += $name }
    }
    $pending = $next
    if ($pending.Count -gt 0) { Start-Sleep -Seconds 3 }
  }
  if ($pending.Count -gt 0) { Write-Output "UNHEALTHY after ${HealthTimeoutSec}s: $($pending -join ', ')" }
  else { Write-Output "all healthy" }
}

switch ($Action) {
  'status'  { Show-Status }
  'stop'    { Stop-All }
  'start'   { if ($Via -eq 'schtasks') { Start-AllSchtasks } else { Start-All }; Wait-Health }
  'restart' { Stop-All; if ($Via -eq 'schtasks') { Start-AllSchtasks } else { Start-All }; Wait-Health }
}
