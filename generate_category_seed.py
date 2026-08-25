import csv
import uuid
from pathlib import Path

out = [
    "begin;",
    "insert into public.urun_gruplari (id, ad, yil) values"
]
rows = []
with open('/home/ubuntu/upload/categories_rows.csv', encoding='utf-8', newline='') as f:
    for row in csv.DictReader(f):
        name = (row.get('name') or '').strip()
        if not name:
            continue
        safe = name.replace("'", "''")
        rows.append(f"('{uuid.uuid4()}', '{safe}', 2026)")
if rows:
    out[-1] += ',\n'.join(rows) + "\non conflict (ad, yil) do nothing;"
out += ["commit;"]
Path('/home/ubuntu/takip-supabase-android/seed_urun_gruplari.sql').write_text('\n'.join(out) + '\n', encoding='utf-8')
print(f'generated {len(rows)} category rows')
