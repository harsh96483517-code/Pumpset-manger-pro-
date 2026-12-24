#!/usr/bin/env python3
"""
Builds a realistic *version 1* PumpSet database (the format of the previous app release) for the performance
comparison: 80 customers, 2,400 pump records with bills, ~1,400 payments, expenses, oil purchases and one pump that is
running right now. Version 1 on purpose: the old app opens it as it is, the new app upgrades it (adds the v2 indexes),
so both are measured on identical data and the upgrade path is exercised on a populated database.

Usage: python3 ci/make_seed_db.py <out.db>
"""
import random
import sqlite3
import sys
import time
from pathlib import Path

SCHEMA = Path(__file__).resolve().parent.parent / "app/src/main/res/raw/schema_v1.sql"
DAY = 86_400_000
HOUR = 3_600_000


def statements(text):
    body = "\n".join(l for l in text.splitlines() if not l.strip().startswith("--"))
    return [s.strip() for s in body.split(";") if s.strip()]


def main(out):
    Path(out).unlink(missing_ok=True)
    db = sqlite3.connect(out)
    db.execute("PRAGMA foreign_keys = ON")
    for s in statements(SCHEMA.read_text()):
        db.execute(s)
    rnd = random.Random(11)
    now = int(time.time() * 1000)
    midnight = now - now % DAY
    villages = ["Rampur", "Sundarpur", "Khairabad", "Mohanpur", "Devgaon", "Chandpur"]

    db.execute("UPDATE owner_profile SET name = 'Seed Owner', business_name = 'Seed Pump Services', mobile = '9876543210' WHERE id = 1")
    customers = 80
    for c in range(1, customers + 1):
        db.execute(
            "INSERT INTO customer (id, name, mobile, village, address, notes, created_at, updated_at) VALUES (?,?,?,?,?,?,?,?)",
            (c, f"Farmer {c:02d}", f"98{rnd.randint(10000000, 99999999)}", rnd.choice(villages), "", "", now - 400 * DAY, now - rnd.randint(0, 30) * DAY),
        )
    sid = 0
    pays = 0
    for c in range(1, customers + 1):
        for k in range(30):
            sid += 1
            day = rnd.randint(1, 360)
            start = midnight - day * DAY + rnd.randint(5, 17) * HOUR
            dur = rnd.randint(60, 300) * 60_000
            end = start + dur
            gross = round(dur / HOUR * 150) * 100
            db.execute(
                "INSERT INTO pump_session (id, customer_id, status, start_at, end_at, last_resume_at, accumulated_ms, manual_entry, rate_paise, gross_paise,"
                " oil_mode, oil_deduction_paise, other_deduction_paise, net_paise, oil_ml, notes, created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                (sid, c, "COMPLETED", start, end, None, dur, 0, 15000, gross, "GENERAL", 0, 0, gross, 0, "", start),
            )
            db.execute(
                "INSERT INTO bill (id, bill_no, customer_id, session_id, start_at, end_at, duration_ms, rate_paise, gross_paise, oil_paise, other_paise,"
                " net_paise, notes, created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                (sid, f"PSM-{sid}", c, sid, start, end, dur, 15000, gross, 0, 0, gross, "", end),
            )
            if rnd.random() < 0.6:
                pays += 1
                db.execute(
                    "INSERT INTO payment (customer_id, bill_id, amount_paise, method, paid_at, note, created_at) VALUES (?,?,?,?,?,?,?)",
                    (c, sid, gross, rnd.choice(["CASH", "UPI", "BANK"]), end + HOUR, "", end + HOUR),
                )
    for k in range(260):
        day = (midnight - rnd.randint(0, 360) * DAY) // DAY
        if k % 3:
            db.execute("INSERT INTO expense (date_day, category, title, amount_paise, scope, customer_id, notes, created_at) VALUES (?,?,?,?,?,?,?,?)",
                       (day, rnd.choice(["DIESEL", "REPAIR", "OTHER"]), "Diesel" if k % 2 else "Repair", rnd.randint(20, 400) * 100, "GENERAL", None, "", now))
        else:
            db.execute("INSERT INTO expense (date_day, category, title, amount_paise, scope, customer_id, notes, created_at) VALUES (?,?,?,?,?,?,?,?)",
                       (day, "REPAIR", "Pipe", rnd.randint(20, 300) * 100, "CUSTOMER", rnd.randint(1, customers), "", now))
    for k in range(14):
        qty = rnd.choice([2000, 5000, 10000])
        db.execute("INSERT INTO oil_purchase (purchase_day, oil_type, quantity_ml, price_per_litre_paise, total_paise, shop, notes, created_at) VALUES (?,?,?,?,?,?,?,?)",
                   ((midnight - rnd.randint(0, 360) * DAY) // DAY, "15W40", qty, 40000, qty * 40, "Shop", "", now))
    # one pump that is running right now (the Dashboard banner and the Timer screen tick every second)
    sid += 1
    db.execute("INSERT INTO pump_session (id, customer_id, status, start_at, last_resume_at, accumulated_ms, created_at) VALUES (?,?,?,?,?,?,?)",
               (sid, 1, "RUNNING", now - 45 * 60_000, now - 45 * 60_000, 0, now - 45 * 60_000))
    db.execute("UPDATE app_settings SET next_bill_no = ? WHERE id = 1", (sid + 1,))
    db.execute("PRAGMA user_version = 1")
    db.commit()
    for t in ("customer", "pump_session", "bill", "payment", "expense", "oil_purchase"):
        print(t, db.execute(f"SELECT COUNT(*) FROM {t}").fetchone()[0])
    db.execute("PRAGMA journal_mode = DELETE")
    db.close()


if __name__ == "__main__":
    main(sys.argv[1])
