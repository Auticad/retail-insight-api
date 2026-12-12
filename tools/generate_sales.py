#!/usr/bin/env python3
"""
Genera lo storico delle vendite di prova: tre anni (dal 1 dicembre 2023 al 30 novembre 2026) in data/sales.csv.

Le righe da settembre a novembre 2026 (le prime che esistevano) restano IDENTICHE: servono da àncora. Lo storico precedente
si ricostruisce da un modello semplice e dichiarato, con seme fisso: rilanciando lo script si ottiene sempre lo stesso file.

Il modello (tutto pseudo-casuale, i dati non sono reali):
  - incasso di un negozio in un giorno = base del negozio e del giorno della settimana (misurata sulle righe àncora)
    x stagionalità del mese x crescita annua del negozio x rumore (lognormale, sigma 0,18, quanto nei dati àncora);
  - stagionalità: dicembre +28%, saldi di gennaio e luglio, agosto debole (vedi SEASON);
  - crescita annua per negozio: S1 +6%, S2 +2%, S3 +3%, S4 +4%, S5 -4% (a prezzi di listino costanti: cresce solo il venduto);
  - chiusure: 25 dicembre, 1 gennaio, Pasqua (31/03/2024 e 20/04/2025), e Desio (S3) chiuso per lavori dal 3 al 23 febbraio 2025;
  - ogni giorno e negozio 6-12 righe (un prodotto una sola volta), quantità scalate per ottenere l'incasso, ~4% di righe in promozione.

Uso:   python3 tools/generate_sales.py            (riscrive data/sales.csv)
Dopo:  importare di nuovo il CSV nel database con «Importa il CSV nel database» e modalità «Sostituisci tutto».
"""
import csv
import datetime as dt
import math
import random
import statistics
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CSV = ROOT / "data" / "sales.csv"
ANCHOR_FROM = dt.date(2026, 9, 1)
START = dt.date(2023, 12, 1)
SEED = 20261212

PRICES = {"FE-01": 39.90, "JE-02": 59.00, "TS-03": 14.90, "MA-05": 79.00, "GI-06": 129.00, "SC-07": 24.90,
          "CA-08": 34.90, "PO-09": 29.90, "CR-10": 19.90, "PA-11": 49.90, "CI-12": 22.90, "BO-13": 69.00}
GROWTH = {"S1": 0.06, "S2": 0.02, "S3": 0.03, "S4": 0.04, "S5": -0.04}
# indice stagionale per mese (ottobre = 1,00); settembre-novembre è l'intervallo misurato sulle righe àncora
SEASON = {1: 1.05, 2: 0.88, 3: 0.95, 4: 0.97, 5: 1.00, 6: 0.96, 7: 1.04, 8: 0.82, 9: 0.93, 10: 1.00, 11: 0.93, 12: 1.28}
ANCHOR_SEASON = (SEASON[9] + SEASON[10] + SEASON[11]) / 3
CLOSED_ALL = {(12, 25), (1, 1)}
EASTER = {dt.date(2024, 3, 31), dt.date(2025, 4, 20)}
S3_WORKS = (dt.date(2025, 2, 3), dt.date(2025, 2, 23))
SIGMA = 0.18
PROMO_SHARE = 0.042
MAX_QTY = 16                           # nelle righe àncora il massimo è 14
PIVOT = dt.date(2026, 10, 15)          # centro dell'intervallo àncora: lì la crescita vale 1


def read_anchor():
    with CSV.open(newline="", encoding="utf-8") as f:
        rows = [r for r in csv.DictReader(f, delimiter=";") if dt.date.fromisoformat(r["date"]) >= ANCHOR_FROM]
    if not rows:
        sys.exit("nessuna riga del 2026 trovata in data/sales.csv: serve come àncora")
    return rows


def weekday_bases(anchor):
    """Incasso medio per negozio e giorno della settimana nelle righe àncora, riportato a stagionalità 1,00."""
    revenue = defaultdict(float)
    for r in anchor:
        revenue[(r["store_id"], dt.date.fromisoformat(r["date"]))] += int(r["quantity"]) * float(r["unit_price"])
    bases = defaultdict(list)
    for (store, day), value in revenue.items():
        bases[(store, day.weekday())].append(value)
    return {k: statistics.mean(v) / ANCHOR_SEASON for k, v in bases.items()}


def closed(store, day):
    return ((day.month, day.day) in CLOSED_ALL or day in EASTER
            or (store == "S3" and S3_WORKS[0] <= day <= S3_WORKS[1]))


def day_lines(rnd, store, day, target, base):
    """Le righe di un negozio in un giorno: quantità scalate in modo che l'incasso sia vicino a `target`."""
    rel = target / base
    n = max(6, min(12, round(12 - (1.06 - rel) * 13)))
    skus = sorted(rnd.sample(list(PRICES), n), key=list(PRICES).index)
    prices = {}
    for sku in skus:
        p = PRICES[sku]
        prices[sku] = round(p * rnd.uniform(0.80, 0.995), 2) if rnd.random() < PROMO_SHARE else p
    weights = {sku: rnd.lognormvariate(0, 0.5) for sku in skus}
    scale = target / sum(weights[s] * prices[s] for s in skus)
    return [(store, sku, day, max(1, min(MAX_QTY, round(weights[sku] * scale))), prices[sku]) for sku in skus]


def main():
    anchor = read_anchor()
    bases = weekday_bases(anchor)
    stores = sorted({s for s, _ in bases})
    rnd = random.Random(SEED)
    out = []
    day = START
    while day < ANCHOR_FROM:
        for store in stores:
            if closed(store, day):
                continue
            growth = (1 + GROWTH[store]) ** ((day - PIVOT).days / 365.25)
            base = bases[(store, day.weekday())]
            target = base * SEASON[day.month] * growth * math.exp(rnd.gauss(0, SIGMA) - SIGMA ** 2 / 2)
            out.extend(day_lines(rnd, store, day, target, base))
        day += dt.timedelta(days=1)
    with CSV.open("w", newline="", encoding="utf-8") as f:
        f.write("store_id;sku;date;quantity;unit_price\n")
        for store, sku, d, qty, price in out:
            f.write(f"{store};{sku};{d.isoformat()};{qty};{price:.2f}\n")
        for r in anchor:
            f.write(f"{r['store_id']};{r['sku']};{r['date']};{r['quantity']};{r['unit_price']}\n")
    print(f"{len(out)} righe generate + {len(anchor)} righe àncora = {len(out) + len(anchor)} in {CSV}")


if __name__ == "__main__":
    main()
