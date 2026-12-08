"""Keep reviewed host advisories visible while gating unclassified dependency findings."""

import argparse
import json
from pathlib import Path
import sys

if __package__:
    from .targets import load_targets
else:
    from targets import load_targets

if __package__:
    from .workflows import shared_module
else:
    from workflows import shared_module

CORE = shared_module("security")
ROOT = Path(__file__).resolve().parents[1]
load_json = CORE.load_json
provided_packages = CORE.provided_packages
summary = CORE.summary


def review(report, policy, targets):
    expected = {name + "/gradle.lockfile" for name in ("core", *(t["project"] for t in targets))}
    return CORE.review(report, policy, expected)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("report", type=Path)
    parser.add_argument("--policy", type=Path, default=ROOT / "security-policy.json")
    parser.add_argument("--output", type=Path, default=ROOT / "build/security-review.json")
    parser.add_argument("--summary", type=Path, help="Append the review to the selected CI job summary")
    args = parser.parse_args(argv)
    try:
        result = review(load_json(args.report, 32 * 1024 * 1024),
                        load_json(args.policy, 262144), load_targets(ROOT))
        code = 1 if result["blockingFindings"] else 0
    except (OSError, ValueError, TypeError, KeyError) as failed:
        result = {"status": "ERROR", "reason": str(failed)}
        code = 2
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    if args.summary:
        with args.summary.open("a", encoding="utf-8") as output:
            output.write(summary(result))
    print(summary(result))
    return code


if __name__ == "__main__":
    sys.exit(main())
