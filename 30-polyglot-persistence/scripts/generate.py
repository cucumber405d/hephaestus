#!/usr/bin/env python3
"""Item cards for the duels: German texts with the compound words a forge really sells. The same count and seed always
give the same file, so both sides get the same data and a measurement can be repeated.
    30-polyglot-persistence/scripts/generate.py <count> [seed]      one JSON object per line on stdout
"""
import json
import random
import sys
import uuid

KINDS = {
    "WEAPONS": ["Langschwert", "Kurzschwert", "Streitaxt", "Wurfaxt", "Dolch", "Säbel", "Hellebarde", "Kriegshammer",
                "Jagdmesser", "Speerspitze"],
    "ARMOR": ["Plattenrüstung", "Kettenhemd", "Brustpanzer", "Rundschild", "Turmschild", "Topfhelm", "Beinschiene",
              "Panzerhandschuh", "Schuppenpanzer", "Kettenhaube"],
    "TOOLS": ["Schmiedehammer", "Vorschlaghammer", "Treibhammer", "Schmiedezange", "Flachzange", "Handfeile",
              "Rundfeile", "Amboss", "Blasebalg", "Stechbeitel", "Spaltkeil", "Handsäge"],
}
SERIES = ["Nordwind", "Sturmwind", "Morgenrot", "Rabenstein", "Eichental", "Silberbach", "Drachenfels", "Wolfsgrund",
          "Falkenhorst", "Winterfeld", "Lindenhof", "Bernstein"]
STEEL = {"Damaszenerstahl": "Damast", "Federstahl": "55Si7", "Werkzeugstahl": "C60", "Kohlenstoffstahl": "C45",
         "Edelstahl": "X46Cr13"}
WOOD = ["Esche", "Eiche", "Hickory", "Buche", "Nussbaum"]
MADE = ["In Öl gehärtet und zweimal angelassen", "Von Hand geschmiedet und poliert", "Im Gesenk geschlagen",
        "Kalt gehämmert und vernietet", "Nach altem Vorbild gefertigt"]
FOR = ["Für Ritter und Sammler", "Für Museen und Theater", "Für Werkstatt und Baustelle", "Für Mittelaltermärkte",
       "Für anspruchsvolle Handwerker"]
EXTRA = ["Mit Lederriemen", "Auf Wunsch mit Gravur", "Lieferung in der Holzkiste", "Jedes Stück nummeriert",
         "Zehn Jahre Garantie", "Passender Ständer erhältlich"]


def item(rnd):
    category = rnd.choice(sorted(KINDS))
    kind = rnd.choice(KINDS[category])
    steel = rnd.choice(sorted(STEEL))
    attributes = {"steel": STEEL[steel], "weightKg": rnd.randint(200, 25_000) / 1000}
    if category == "WEAPONS":
        attributes["bladeLengthCm"] = rnd.randint(100, 1400) / 10
    elif category == "ARMOR":
        attributes["plates"] = rnd.randint(1, 120)
    else:
        attributes["handleWood"] = rnd.choice(WOOD)
        attributes["headWeightG"] = rnd.randint(100, 9000)
    return {
        "id": str(uuid.UUID(int=rnd.getrandbits(128), version=4)),
        "name": f"{kind} {rnd.choice(SERIES)}",
        "description": f"{rnd.choice(FOR)}. {rnd.choice(MADE)}, aus {steel}. {rnd.choice(EXTRA)}.",
        "category": category,
        "price": f"{rnd.randint(500, 250_000) / 100:.2f}",
        "attributes": attributes,
    }


def main():
    count = int(sys.argv[1])
    rnd = random.Random(int(sys.argv[2]) if len(sys.argv) > 2 else 30)
    sys.stdout.reconfigure(encoding="utf-8", newline="\n")
    for _ in range(count):
        print(json.dumps(item(rnd), ensure_ascii=False))


if __name__ == "__main__":
    main()
