"""Prepare bounded real loom and machine-specific terminal UI captures; does not launch a client."""
from pathlib import Path
import argparse
import hashlib
import json

if __package__:
    from .critical_views import visits
else:
    from critical_views import visits


def native_business_plan():
    """Real release button, two passive server ledger fixtures. No terminal or recipe claims."""
    steps = []
    for state in ("pouring", "body"):
        name = "loom-native-" + state
        steps.extend([
            dict(op="group", name=name, language="zh_CN"),
            dict(op="galleryPrepare", side="server", kind="CRITICAL_LOOM", terminal=False),
            dict(op="wait", ticks=15),
            dict(op="galleryLoomSeed", side="server", state=state, modern=True, schematicOnly=True, timeoutTicks=400),
            dict(op="galleryOpen", side="server", id=name),
            dict(op="galleryExpect", id=name, timeoutTicks=130),
            dict(op="wait", ticks=25),
            dict(op="galleryCapture", name=name+"-parent"),
            dict(op="wait", ticks=5),
            dict(op="click", widget="critical_native_construction"),
            dict(op="wait", ticks=25),
            dict(op="galleryLoomFreezeCheck", side="server"),
            dict(op="galleryLoomCapture", name=name, route="native", traceBusiness=True),
            dict(op="wait", ticks=5),
            dict(op="galleryLoomCloseChild"),
            dict(op="wait", ticks=5),
            dict(op="galleryClose"),
            dict(op="wait", ticks=5),
        ])
    return steps + [dict(op="galleryCleanup", side="server")]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workspace", type=Path, required=True)
    parser.add_argument("--native-business", action="store_true",
                        help="Record the two native construction child snapshots via their actual parent")
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[3]
    workspace = args.workspace.resolve()
    if workspace.parent != root / "build":
        raise ValueError("Use an owned direct build child")
    if args.native_business:
        prepared = native_business_plan()
        output = workspace / "loom-native-business.json"
        raw = (json.dumps(prepared, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
        output.write_bytes(raw)
        output.with_suffix(".manifest.json").write_text(json.dumps(dict(
            status="PREPARED_NOT_RUN", sha256=hashlib.sha256(raw).hexdigest(),
            steps=len(prepared), screenshots=4, scope="Read-only native panel samples; no payment or construction"
        ), indent=2), encoding="utf-8")
        return
    steps = []
    def add(op, **kwargs):
        steps.append(dict(op=op, **kwargs))
    add("group", name="five-mod-item-order-initialization")
    add("galleryItemOrderCheck")
    for route, state in [("native", "pouring"), ("terminal", "pouring"),
                         ("terminal", "curing"), ("terminal", "base"),
                         ("terminal", "body"), ("terminal", "paused"),
                         ("terminal", "complete")]:
        name = "loom-" + route + "-" + state
        add("group", name=name)
        add("galleryPrepare", side="server", kind="CRITICAL_LOOM", terminal=route == "terminal")
        add("wait", ticks=15)
        add("galleryLoomSeed", side="server", state=state)
        add("galleryOpen", side="server", id=name)
        add("galleryExpect", id=name, timeoutTicks=100)
        add("wait", ticks=20)
        if route == "native":
            add("click", widget="critical_native_construction")
            add("wait", ticks=20)
        else:
            # No navigation before this check: the projection must open first.
            add("galleryLoomTerminalCheck", name=name + "-initial", view="project",
                status=2 if state == "complete" else 1)
        add("galleryLoomFreezeCheck", side="server")
        add("galleryLoomCapture", name=name, route=route)
        if route == "terminal" and state == "pouring":
            for view, button in visits("CRITICAL_LOOM")[1:]:
                add("galleryTerminalNavigate", widget=button)
                add("wait", ticks=10)
                add("galleryLoomTerminalCheck", name=name + "-" + view, view=view, status=1, screenshot=True)
            add("galleryLoomFreezeCheck", side="server")
            add("galleryLoomCapture", name=name + "-returned", route=route, screenshot=False)
        if route == "native":
            add("galleryLoomCloseChild")
            add("wait", ticks=5)
        if state == "paused":
            add("wait", ticks=30)
            add("galleryLoomFreezeCheck", side="server")
            add("galleryLoomCapture", name=name + "-stable", route=route, screenshot=False)
        add("galleryClose")
        add("wait", ticks=5)
    # Fresh owned controllers exercise idle guards without starting any server action.
    for kind in ("CRITICAL_LOOM", "CRITICAL_SOLAR", "CRITICAL_TURBINE", "CRITICAL_SUN", "CRITICAL_BATTERY"):
        name = kind.lower().replace("_", "-") + "-idle"
        add("group", name=name)
        add("galleryPrepare", side="server", kind=kind, terminal=True)
        add("wait", ticks=15)
        add("galleryOpen", side="server", id=name)
        add("galleryExpect", id=name, timeoutTicks=100)
        add("wait", ticks=20)
        for view, button in visits(kind):
            if button:
                add("galleryTerminalNavigate", widget=button)
                add("wait", ticks=10)
            add("galleryLoomTerminalCheck", name=name + "-" + view, view=view, status=0, screenshot=True)
        add("galleryClose")
        add("wait", ticks=5)
    add("group", name="loom-owned-cleanup")
    add("galleryCleanup", side="server")
    output = workspace / "loom-ui-six.json"
    raw = (json.dumps(steps, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    output.write_bytes(raw)
    manifest = dict(status="PREPARED_NOT_RUN", sha256=hashlib.sha256(raw).hexdigest(),
                    steps=len(steps), screenshots=sum(
                        step.get("screenshot", step["op"] == "galleryLoomCapture") for step in steps),
                    scope="Owned passive server journal fixtures, real production GUI/S2C/GL; not actual construction/payment/curing-duration validation")
    output.with_suffix(".manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(json.dumps(manifest, indent=2))


if __name__ == "__main__":
    main()
