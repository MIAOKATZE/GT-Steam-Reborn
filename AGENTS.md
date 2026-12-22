# GT-Steam-Reborn (GTSR)

## Commands
- Gradle: `.\gradlew.bat spotlessCheck verifyLicenseBundle verifyTestLabContracts`
- Boundaries: `python -B -X utf8 tools/verify_gtsr_boundaries.py --with-mod-lint`
- Unit tests: `python -B -X utf8 -m unittest tools/tests/test_verify_gtsr_boundaries.py tools/tests/test_model_pack.py`
- Release parity: `python -B -X utf8 tools/verify_gtsr_artifacts.py --release --normal <jar> --testlab <jar> --expected-commit <sha>`

## Hard Boundaries
- `com.miaokatze.gtsr.api.*`: pure shared API; no `net.minecraft.client.*` or `org.lwjgl.*` (`api.client_import`).
- Optional deps (`Thaumcraft`, `Botania`, `Angelica`, `waila`, `BetterQuesting`, `Postea`) stay `compileOnly`; reuse `MIAOKATZE-Core`.
- Normal vs TestLab JARs: 0 byte diffs, 0 TestLab leaks.
- Save compatibility: bounded to `>= v2.1.0` (no pre-2.1.0 shims).

## MiaoModel
- `model/assets/` holds the author files. Each `modelpack/<group>/assets/` tree and the source tree use the same JAR-relative paths and license designations in NOTICE.md and LICENSES/asset-scope.json. Critical source hashes retain their historical `src/main/resources/` prefix.
- Pack mode validates the checked-in pack. Without the model directory, source archives omit author files and checks skip source comparisons. Run `./gradlew verifyModelPack` with sources to compare rebuilt resources.
- Preview with `./gradlew processResources -Pmiaomodel.mode=dev -Pmodels=weapon,dc-10`. Select encounter, critical, weapon or comma-separated active model stems. Unselected files come from the installed pack.
- `./gradlew prepareModelPack -Pmiaomodel.mode=rebuild` forces a candidate under `build/miaomodel/`. Only `updateModelPack` publishes it. Override the roots with `-Pmiaomodel.sourceDir=...` and `-Pmiaomodel.packDir=...`.
