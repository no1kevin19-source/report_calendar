$ErrorActionPreference = 'Stop'
$projectRoot = $PSScriptRoot
$outputPath = Join-Path $projectRoot 'report_calendar_copyable_code.md'
$textPath = Join-Path $projectRoot 'report_calendar_copyable_code.txt'
$zipPath = Join-Path $projectRoot 'report_calendar_source.zip'

# Include source roots explicitly; never recurse into build caches or signing directories.
$rootNames = @(
    '.gitignore', 'build.gradle', 'settings.gradle', 'gradle.properties', 'gradlew', 'gradlew.bat',
    'app/build.gradle', 'gradle/wrapper/gradle-wrapper.properties', 'export-copyable-code.ps1', 'qa-ascii-path.gradle',
    'firebase.json', 'firebase.qa.json', 'firebase.groups.qa.json', 'firestore.rules',
    'test-firestore-rules.ps1', 'test-group-rules.mjs'
)
$files = @(
    foreach ($name in $rootNames) {
        $path = Join-Path $projectRoot $name
        if (Test-Path -LiteralPath $path -PathType Leaf) { Get-Item -LiteralPath $path }
    }
    Get-ChildItem -LiteralPath $projectRoot -Filter '*.md' -File |
        Where-Object { $_.Name -ne 'report_calendar_copyable_code.md' }
    Get-ChildItem -LiteralPath (Join-Path $projectRoot 'app/src') -Recurse -File |
        Where-Object { $_.Extension -in @('.java', '.xml', '.txt') -and $_.Name -notmatch '^(\.env|secrets?\.|.*signing\.)' }
) | Sort-Object FullName -Unique

$entries = @(
    foreach ($file in $files) {
        $relative = $file.FullName.Substring($projectRoot.Length + 1).Replace([char]92, [char]47)
        $source = [IO.File]::ReadAllText($file.FullName)
        [pscustomobject]@{ Path = $relative; Content = $source }
    }
)
$lineCount = ($entries | ForEach-Object {
    if ($_.Content.Length -eq 0) { 0 } else {
        ($_.Content -split '\r?\n').Count - [int]$_.Content.EndsWith("`n")
    }
} | Measure-Object -Sum).Sum

$builder = [Text.StringBuilder]::new()
[void]$builder.AppendLine('# 수행평가 캘린더 Android 프로젝트 전체 소스')
[void]$builder.AppendLine()
[void]$builder.AppendLine('생성 시각: ' + (Get-Date -Format 'yyyy-MM-dd HH:mm:ss zzz'))
[void]$builder.AppendLine('포함: ' + $entries.Count + '개 파일, 원본 합계 ' + $lineCount + '줄 (주석·빈 줄·문서 포함)')
[void]$builder.AppendLine()
[void]$builder.AppendLine('최신 Java 소스, 화면 리소스, 빌드 설정, 테스트와 문서를 파일별로 묶었습니다.')
[void]$builder.AppendLine('TXT 파일은 텍스트 편집기에서 Ctrl+A, Ctrl+C로 전체 복사할 수 있습니다.')
[void]$builder.AppendLine('각 파일을 프로젝트로 옮길 때는 경로 제목에 맞게 나누고 코드 블록 표시를 제외해주세요.')
[void]$builder.AppendLine()
[void]$builder.AppendLine('제외: 서명키, 비밀번호 설정, local.properties, google-services.json, IDE/캐시, APK/AAB, 바이너리 파일.')
[void]$builder.AppendLine('ZIP에는 원본 폴더 구조와 Gradle wrapper JAR가 포함됩니다. 다른 PC에서 빌드하려면 Android SDK와 Firebase 앱 설정 파일을 별도로 준비하고, 릴리스 서명은 기존 키로 설정하세요.')
[void]$builder.AppendLine()
$plain = [Text.StringBuilder]::new($builder.ToString())

foreach ($entry in $entries) {
    $language = switch ([IO.Path]::GetExtension($entry.Path)) {
        '.java' { 'java' }
        '.xml' { 'xml' }
        '.gradle' { 'groovy' }
        '.json' { 'json' }
        '.ps1' { 'powershell' }
        '.mjs' { 'javascript' }
        '.md' { 'markdown' }
        default { 'text' }
    }
    $maxRun = 0
    foreach ($run in [regex]::Matches($entry.Content, '`+')) {
        $maxRun = [Math]::Max($maxRun, $run.Length)
    }
    $fence = '`' * [Math]::Max(3, $maxRun + 1)
    [void]$builder.AppendLine('## ' + $entry.Path)
    [void]$builder.AppendLine()
    [void]$builder.AppendLine($fence + $language)
    [void]$builder.AppendLine($entry.Content)
    [void]$builder.AppendLine($fence)
    [void]$builder.AppendLine()
    [void]$plain.AppendLine('========== ' + $entry.Path + ' ==========')
    [void]$plain.AppendLine($entry.Content)
    [void]$plain.AppendLine()
}

$result = $builder.ToString()
$utf8 = [Text.UTF8Encoding]::new($false)
[IO.File]::WriteAllText($outputPath, $result, $utf8)
$plainResult = $plain.ToString()
[IO.File]::WriteAllText($textPath, $plainResult, $utf8)

# Verify both exports and every included source before reporting completion.
if ([IO.File]::ReadAllText($outputPath) -cne $result -or [IO.File]::ReadAllText($textPath) -cne $plainResult) {
    throw 'Export readback mismatch'
}
foreach ($entry in $entries) {
    if (-not $result.Contains('## ' + $entry.Path) -or -not $result.Contains($entry.Content)) {
        throw ('Source missing from export: ' + $entry.Path)
    }
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zipFiles = @($files) + (Get-Item -LiteralPath (Join-Path $projectRoot 'gradle/wrapper/gradle-wrapper.jar'))
$archive = [IO.Compression.ZipArchive]::new([IO.File]::Create($zipPath), [IO.Compression.ZipArchiveMode]::Create)
try {
    foreach ($file in $zipFiles) {
        $relative = $file.FullName.Substring($projectRoot.Length + 1).Replace([char]92, [char]47)
        [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $file.FullName, $relative)
    }
} finally { $archive.Dispose() }
$archive = [IO.Compression.ZipFile]::OpenRead($zipPath)
try {
    if ($archive.Entries.Count -ne $zipFiles.Count) { throw 'ZIP entry count mismatch' }
    foreach ($file in $zipFiles) {
        $relative = $file.FullName.Substring($projectRoot.Length + 1).Replace([char]92, [char]47)
        $entry = $archive.GetEntry($relative)
        if ($null -eq $entry) { throw ('Source missing from ZIP: ' + $relative) }
        $stream = $entry.Open()
        try {
            if ((Get-FileHash -InputStream $stream).Hash -cne (Get-FileHash -LiteralPath $file.FullName).Hash) {
                throw ('ZIP content mismatch: ' + $relative)
            }
        } finally { $stream.Dispose() }
    }
} finally { $archive.Dispose() }
[pscustomobject]@{
    Files = $entries.Count
    SourceLines = $lineCount
    Markdown = $outputPath
    Text = $textPath
    Zip = $zipPath
    ZipFiles = $zipFiles.Count
    Verified = $true
}
