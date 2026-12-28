# GT-Steam-Reborn (GTSR)

## Commands
- Gradle: `.\gradlew.bat spotlessCheck verifyLicenseBundle`
- Boundaries: `python -B -X utf8 tools/verify_gtsr_boundaries.py --with-mod-lint`
- Unit tests: `python -B -X utf8 -m unittest tools/tests/test_verify_gtsr_boundaries.py tools/tests/test_model_pack.py`
- Release gate: `python -B -X utf8 tools/verify_gtsr_artifacts.py --release --normal <jar> --expected-commit <sha>`

## Hard Boundaries
- `com.miaokatze.gtsr.api.*`: pure shared API; no `net.minecraft.client.*` or `org.lwjgl.*` (`api.client_import`).
- Optional deps (`Thaumcraft`, `Botania`, `Angelica`, `waila`, `BetterQuesting`, `Postea`) stay `compileOnly`; reuse `MIAOKATZE-Core`.
- In-game QA uses MiaoTestLab/README.md (private sibling of plan/), a normal Core + GTSR pair and external probes. Use fresh isolated saves. Keep production free of test dimensions and hooks.
- Save compatibility: bounded to `>= v2.1.0` (no pre-2.1.0 shims).

## MiaoModel
- Author files in `model/` and compiled `modelpack/<group>/` share JAR-relative licence rules. Keep the historic `src/main/resources/` prefix for critical hashes.
- Pack builds work without sources. With sources run `./gradlew verifyModelPack`. Preview JARs stay in `build/miaomodel/libs`.
- Use `-Pmiaomodel.mode=dev -Pmodels=weapon,dc-10` for previews or `rebuild` for a forced compile. Only `updateModelPack` writes back. See gradle.properties for roots.
