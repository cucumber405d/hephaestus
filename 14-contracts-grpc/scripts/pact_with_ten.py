#!/usr/bin/env python3
"""Prints Ordering's pact with one expectation more: ten pieces of IRON-01 for 12000 cents (for can-i-deploy.sh).

    pact_with_ten.py <pact file>

Stands in for a new Ordering build, whose QuotePactConsumerTest would write the same file. The two protobuf messages
are the old ones with other numbers in them: quantity (field 2), price_cents (field 2), lead_time_days (field 3).
"""
import base64
import copy
import json
import sys


def varint(number):
    out = bytearray()
    while True:
        out.append(number & 0x7F | (0x80 if number > 0x7F else 0))
        number >>= 7
        if not number:
            return bytes(out)


def swap(content, old, new):
    data = base64.b64decode(content)
    if data.count(old) != 1:
        sys.exit("the pact changed: this script no longer knows its bytes")
    return base64.b64encode(data.replace(old, new)).decode()


def main(path):
    with open(path, encoding="utf-8") as f:
        pact = json.load(f)
    five = next(i for i in pact["interactions"] if i["description"] == "quote for IRON-01 x5")
    ten = copy.deepcopy(five)
    ten["description"] = "quote for IRON-01 x10"
    ten.pop("key", None)
    request, response = ten["request"]["contents"], ten["response"][0]["contents"]
    request["content"] = swap(request["content"], b"\x10" + varint(5), b"\x10" + varint(10))
    response["content"] = swap(response["content"], b"\x10" + varint(6000) + b"\x18" + varint(3),
                               b"\x10" + varint(12000) + b"\x18" + varint(LEAD_TIME_DAYS))
    pact["interactions"].append(ten)
    json.dump(pact, sys.stdout, indent=2)


LEAD_TIME_DAYS = 4   # 2 base days + 10 pieces at 5 a day

if __name__ == "__main__":
    main(sys.argv[1])
