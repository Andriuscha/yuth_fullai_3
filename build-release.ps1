<#
    轻语桌面 release 打包脚本

    用法:
        .\build-release.ps1            # 构建签名后的 release APK 到 dist/
        .\build-release.ps1 -Install   # 构建后通过 adb 安装到车机

    说明:
        - 自动切换到 JDK 17（AGP 8.1 要求）
        - 依赖根目录 keystore.properties 提供签名信息
        - 构建完成后校验签名，并按版本号复制到 dist/
#>
param(
    [switch]$Install
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

# AGP 8.1 需要 JDK 17
$jdkCandidates = @("D:\dev\java\jdk17", $env:JAVA_HOME)
foreach ($jdk in $jdkCandidates) {
    if ($jdk -and (Test-Path (Join-Path $jdk "bin\java.exe"))) {
        $env:JAVA_HOME = $jdk
        break
    }
}
if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    throw "未找到 JDK 17，请先安装或修改脚本中的 jdkCandidates"
}

if (-not (Test-Path "keystore.properties")) {
    throw "缺少 keystore.properties，无法签名 release 包"
}

Write-Host "==> 构建 release APK"
gradle assembleRelease --console=plain
if ($LASTEXITCODE -ne 0) { throw "gradle assembleRelease 失败" }

$apk = Join-Path $root "app\build\outputs\apk\release\app-release.apk"
if (-not (Test-Path $apk)) { throw "未找到构建产物: $apk" }

# 读取 versionName 用于命名输出文件
$gradleText = Get-Content "app\build.gradle" -Raw
$version = [regex]::Match($gradleText, 'versionName\s+"([^"]+)"').Groups[1].Value
if (-not $version) { $version = "dev" }

# 校验签名
$sdk = "D:\dev\Android\SDK"
if (Test-Path "local.properties") {
    $sdkLine = (Get-Content "local.properties" | Select-String '^sdk.dir=').Line
    if ($sdkLine) {
        $sdk = $sdkLine.Substring(8).Replace('\:', ':').Replace('\\', '\')
    }
}
$apksigner = Get-ChildItem (Join-Path $sdk "build-tools") -Directory -ErrorAction SilentlyContinue |
    Sort-Object Name -Descending |
    ForEach-Object { Join-Path $_.FullName "apksigner.bat" } |
    Where-Object { Test-Path $_ } |
    Select-Object -First 1
if ($apksigner) {
    & $apksigner verify --print-certs $apk
    if ($LASTEXITCODE -ne 0) { throw "APK 签名校验失败" }
} else {
    Write-Warning "未找到 apksigner，跳过签名校验"
}

$dist = Join-Path $root "dist"
New-Item -ItemType Directory -Force -Path $dist | Out-Null
$out = Join-Path $dist "youth-ui-v$version-release.apk"
Copy-Item $apk $out -Force
Write-Host "==> 输出: $out"

if ($Install) {
    Write-Host "==> 安装到车机"
    adb install -r $apk
    if ($LASTEXITCODE -ne 0) { throw "adb install 失败" }
    Write-Host "==> 安装完成"
}
