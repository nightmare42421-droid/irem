from pathlib import Path
import re

ROOT = Path('/home/ubuntu/takip-supabase-android/app/src/main/java/com/irem/takip')
YEAR_TABLES = {
    'cariler', 'stoklar', 'satislar', 'alimlar', 'tahsilatlar',
    'cek_senetler', 'teklifler', 'stok_transferleri'
}

# Direct PostgREST reads must be scoped to the selected fiscal year.
for path in (ROOT / 'ui').glob('*.kt'):
    text = path.read_text()
    original = text
    for table in YEAR_TABLES:
        table_esc = re.escape(table)
        text = text.replace(
            f'postgrest["{table}"].select()',
            f'postgrest["{table}"].select {{ filter {{ eq("yil", FiscalYearManager.activeYear) }} }}'
        )
        # Add the year predicate to existing select/filter blocks.
        text = re.sub(
            rf'(postgrest\["{table_esc}"\]\.select\s*\{{\s*filter\s*\{{)(?!\s*eq\("yil",\s*FiscalYearManager\.activeYear\))',
            r'\1\n                            eq("yil", FiscalYearManager.activeYear)',
            text,
        )
        # Add a filter to select blocks that only contain order/columns/etc.
        text = re.sub(
            rf'(postgrest\["{table_esc}"\]\.select\s*\{{)(?!\s*filter\s*\{{)',
            r'\1\n                        filter { eq("yil", FiscalYearManager.activeYear) }',
            text,
        )
    if text != original:
        if 'FiscalYearManager' not in original:
            text = text.replace(
                'package com.irem.takip.ui\n\n',
                'package com.irem.takip.ui\n\nimport com.irem.takip.FiscalYearManager\n\n',
                1,
            )
        path.write_text(text)

# New records should always belong to the selected year.
model_files = [
    'Cari.kt', 'CariGroup.kt', 'CariHareket.kt', 'CekSenet.kt',
    'Odeme.kt', 'Product.kt', 'Satis.kt', 'Teklif.kt'
]
for name in model_files:
    path = ROOT / 'model' / name
    text = path.read_text()
    original = text
    if 'val yil: Int = 2026' in text:
        text = text.replace('val yil: Int = 2026', 'val yil: Int = FiscalYearManager.activeYear')
    if text != original and 'FiscalYearManager' not in original:
        text = text.replace(
            'package com.irem.takip.model\n\n',
            'package com.irem.takip.model\n\nimport com.irem.takip.FiscalYearManager\n\n',
            1,
        )
    if text != original:
        path.write_text(text)
