# Supporting projects

The Bedrock port needs matching changes in the client-side addon and in ViaProxy.
Their current source state is vendored here so the whole port can be built and inspected
from one repository.

| Directory | Upstream |
| --- | --- |
| `viafabricplus-bedrock/` | https://github.com/ViaVersionAddons/viafabricplus-bedrock |
| `ViaProxy/` | https://github.com/ViaVersion/ViaProxy |
| `patches/` | Diffs against each project's upstream `main` |

## Building against this ViaBedrock checkout

Both projects accept a `viabedrockSource` Gradle property:

```bash
./gradlew build -PviabedrockSource=../..          # from support/viafabricplus-bedrock
./gradlew build -PviabedrockSource=..             # from support/ViaProxy
```

Each project keeps its own license (GPLv3) in its directory.
