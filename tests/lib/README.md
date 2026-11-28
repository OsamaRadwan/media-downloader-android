# Host parser test dependency

`json-20260814.jar` is the JSON-Java `org.json:json:20260814` artifact from Maven Central (`https://repo.maven.apache.org/maven2/org/json/json/20260814/json-20260814.jar`). SHA-256: `7DD2DE1533E766E2B6C07D8194DA85145AD313A167A4760050F5C9B6839604FE`.

`test.ps1` uses this jar to execute source parser fixtures on the host. It is not packaged in `MediaDownloader.apk`; Android supplies `org.json` at runtime.
