"""Edits a flagd flag file in place: the operations scripts/flags.sh offers.

    flags_edit.py FILE order-intake on|off
    flags_edit.py FILE order-stock-precheck PERCENT      (0..100, rewrites the fractional weights)
    flags_edit.py FILE max-order-lines-wholesale N       (1..50, the hard cap in Ordering)
"""

import json
import sys


def edit(flags, name, value):
    if name == "order-intake":
        if value not in ("on", "off"):
            raise ValueError("order-intake takes on|off")
        flags["order-intake"]["defaultVariant"] = value
    elif name == "order-stock-precheck":
        percent = int(value)
        if not 0 <= percent <= 100:
            raise ValueError("order-stock-precheck takes a percent 0..100")
        flags["order-stock-precheck"]["targeting"] = {"fractional": [["on", percent], ["off", 100 - percent]]}
    elif name == "max-order-lines-wholesale":
        lines = int(value)
        if not 1 <= lines <= 50:
            raise ValueError("max-order-lines-wholesale takes 1..50 (Ordering caps at 50)")
        flags["max-order-lines"]["variants"]["wholesale"] = lines
    else:
        raise ValueError(f"unknown setting {name}")


def main(argv):
    if len(argv) != 4:
        print(__doc__, file=sys.stderr)
        return 2
    path, name, value = argv[1:]
    with open(path, encoding="utf-8") as f:
        document = json.load(f)
    try:
        edit(document["flags"], name, value)
    except ValueError as e:
        print(f"flags_edit: {e}", file=sys.stderr)
        return 2
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(document, f, indent=2)
        f.write("\n")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
