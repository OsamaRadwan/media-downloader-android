$ErrorActionPreference = 'Stop'
$project = $PSScriptRoot
$fixtures = Join-Path $project 'build\qa\sparse-metadata'
$classes = Join-Path $project 'build\architecture-tests'
$json = Join-Path $project 'tests\lib\json-20260814.jar'
$android = 'D:\Random\AndroidSdk\platforms\android-35\android.jar'

& (Join-Path $project 'test.ps1')
if ($LASTEXITCODE -ne 0) { throw 'Parser tests failed' }
& python (Join-Path $project 'tests\integration\make_sparse_fixtures.py') $fixtures
if ($LASTEXITCODE -ne 0) { throw 'Could not prepare public sparse metadata fixtures' }
& javac -encoding UTF-8 --release 8 -cp "$classes;$json;$android" -d $classes `
    (Join-Path $project 'tests\integration\SparseFixtureRun.java')
if ($LASTEXITCODE -ne 0) { throw 'Live sparse metadata runner compilation failed' }
& java -cp "$classes;$json;$android" com.codex.mediadownloader.SparseFixtureRun $fixtures
if ($LASTEXITCODE -ne 0) { throw 'Live sparse metadata file checks failed' }
