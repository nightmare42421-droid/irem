from pathlib import Path

ROOT = Path('/home/ubuntu/takip-supabase-android/app/src/main/java/com/irem/takip')
replacements = {
    'ui/SatisFragment.kt': [('private var secilenTarih = System.currentTimeMillis()', 'private var secilenTarih = FiscalYearManager.defaultDateMillis()')],
    'ui/AlimFragment.kt': [('private var secilenTarih = System.currentTimeMillis()', 'private var secilenTarih = FiscalYearManager.defaultDateMillis()')],
    'ui/CariDetayFragment.kt': [('var secilenTarih = System.currentTimeMillis()', 'var secilenTarih = FiscalYearManager.defaultDateMillis()')],
    'ui/CekSenetTakipFragment.kt': [('var vadeTarih = System.currentTimeMillis()', 'var vadeTarih = FiscalYearManager.defaultDateMillis()')],
    'ui/OdemeDialogHelper.kt': [('var secilenTarih = System.currentTimeMillis()', 'var secilenTarih = FiscalYearManager.defaultDateMillis()')],
    'ui/TeklifOlusturFragment.kt': [
        ('tarih = System.currentTimeMillis(),', 'tarih = FiscalYearManager.defaultDateMillis(),'),
        ('gecerlilikTarih = System.currentTimeMillis() +', 'gecerlilikTarih = FiscalYearManager.defaultDateMillis() +'),
    ],
}
for relative, pairs in replacements.items():
    path = ROOT / relative
    text = path.read_text()
    original = text
    for old, new in pairs:
        text = text.replace(old, new)
    if text != original and 'FiscalYearManager' not in original:
        text = text.replace(
            'package com.irem.takip.ui\n\n',
            'package com.irem.takip.ui\n\nimport com.irem.takip.FiscalYearManager\n\n',
            1,
        )
    if text != original:
        path.write_text(text)
