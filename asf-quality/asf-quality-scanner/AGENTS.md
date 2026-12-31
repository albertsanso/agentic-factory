# asf-quality-scanner

`asf-scan`, the program of the image `asf/scanner` (`deploy/Containerfile`): plain Java with Jackson, run by the control plane in a sandbox without network.

## Contents

- `ScanMain`: `asf-scan secrets|code|dependencies...`, writes one JSON `Document` (format 1) to the standard output
- `Scan`: copies what the change added or modified, runs Gitleaks, Opengrep and OSV-Scanner on the copy, and reads the build files of base and change (`BuildFiles`: `pom.xml`, `package-lock.json`)
- `Outputs`: the JSON of the tools
- `Find`: `asf-scan find <criterion>` searches all tracked files for an advisory, a dependency or a text, and writes a `FindDocument` (format `asf-find/1`): at most 50 matches of file, package and version, the build files that it cannot read, and the date of the data. The control plane reads it in `RepositoryFind` (`asf-quality-core`)

## Rules

- It reports facts; the control plane judges them (`ScanCheck` in `asf-quality-core`). Change the form of the document only with its `FORMAT`.
- A search follows no link, gives Git the text as a fixed string and never to a shell, and a `dependency` search also sees what `dependencyManagement` only manages. Exit code 2 (not understood) is how the control plane tells an older image.
- A tool that fails is listed in `failed` and its section is null, never empty.
- No value of a secret and no line of a file is in the document or in a message.
- The change configures nothing: its settings files are renamed in the copy (so that they are still scanned), inline markers are ignored, and Opengrep gets an empty `.semgrepignore`, as it otherwise leaves out folders such as `test/`.

## Tests

`./mvnw test -pl asf-quality/asf-quality-scanner -am` (`OutputsTest` on recorded output of the pinned versions, `ScanTest`, `FindTest`). The real image: `ScannerIT` (`asf-e2e-tests`, profile `scanner`).
