param(
    [Parameter(Mandatory = $true)][string]$SourceMp4,
    [Parameter(Mandatory = $true)][string]$PostId
)

$ErrorActionPreference = 'Stop'
$project = $PSScriptRoot
$source = [IO.Path]::GetFullPath($SourceMp4)
if (-not (Test-Path -LiteralPath $source -PathType Leaf)) { throw 'Source MP4 is missing' }
if ($PostId -notmatch '^[0-9]{15,22}$') { throw 'Invalid TikTok post ID' }
$classes = Join-Path $project 'build\architecture-tests'
$output = Join-Path $project 'build\qa\tiktok-sparse'
$json = Join-Path $project 'tests\lib\json-20260814.jar'
$android = 'D:\Random\AndroidSdk\platforms\android-35\android.jar'

& (Join-Path $project 'test.ps1')
if ($LASTEXITCODE -ne 0) { throw 'Parser tests failed' }
& javac -encoding UTF-8 --release 8 -cp "$classes;$json;$android" -d $classes `
    (Join-Path $project 'tests\integration\TikTokSparseFileRun.java')
if ($LASTEXITCODE -ne 0) { throw 'TikTok file runner compilation failed' }
& java -cp "$classes;$json;$android" com.codex.mediadownloader.TikTokSparseFileRun `
    $source $output $PostId
if ($LASTEXITCODE -ne 0) { throw 'TikTok sparse file checks failed' }
