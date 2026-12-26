"""Generate the integrated client's 5 × 3 Core weapon tooltip matrix."""

import argparse
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT.parent / "tools/testlab"))
import host


def cases():
    for gun in ("LM12", "T20", "QLZ04", "Singularity", "Containment"):
        for tier in ("COMMON", "DETAIL", "QUICK"):
            row = dict(id=f"{gun.lower()}-{tier.lower()}", target="Portable" + gun,
                       tier=tier, context="inventory", shift=False, unicode=False, scale=2,
                       windowWidth=1600, windowHeight=900)
            if tier != "COMMON":
                row["action"] = "tier"
            yield row


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bundle", type=Path, required=True)
    parser.add_argument("--language", choices=("zh_CN", "en_US"), default="zh_CN")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    artifacts = {a["modId"]: a["sha256"] for a in host.bundle_artifacts(args.bundle, "gtsr")}
    if set(artifacts) != {"gtsr", "miaokatzecore"}:
        raise ValueError("Expected GTSR and Core")
    host.write(args.output, dict(scriptOnly="gtsr-weapon-tooltip-v1", language=args.language,
                                 expectedArtifacts=artifacts, cases=list(cases())))


if __name__ == "__main__":
    main()
