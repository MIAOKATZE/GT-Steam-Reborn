# GT-Steam-Reborn

- Support saves from v2.1.0 onward.
- Follow the private `MiaoTestLab/README.md` with ordinary Core and GTSR JARs, external probes and fresh isolated saves. Verify cleanup.
- MiaoModel uses JAR-relative licence paths for source and compiled models. Keep the `src/main/resources/` prefix for critical hashes. With sources, run `./gradlew verifyModelPack`. Only `updateModelPack` writes back. Keep preview JARs in `build/miaomodel/libs`.

## Checks

Add `--with-mod-lint` to the boundary check in a CodeGT workspace.

```bash
./gradlew spotlessCheck verifyLicenseBundle
python -B -X utf8 tools/verify_gtsr_boundaries.py
python -B -X utf8 -m unittest tools/tests/test_verify_gtsr_boundaries.py tools/tests/test_model_pack.py
```

For releases run `python -B -X utf8 tools/verify_gtsr_artifacts.py --release --normal <jar> --expected-commit <sha>`.
