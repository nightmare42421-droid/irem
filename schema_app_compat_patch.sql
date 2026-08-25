-- Uygulama model/ekran uyumluluk alanları
create table if not exists public.urun_gruplari (
  id uuid primary key default gen_random_uuid(),
  ad text not null,
  yil integer not null default 2026,
  created_at timestamptz not null default now(),
  unique (ad, yil)
);

alter table public.stoklar add column if not exists tedarikci_fiyatlari jsonb not null default '[]'::jsonb;
alter table public.cariler add column if not exists grup_adi text not null default '';
alter table public.cariler add column if not exists tip text not null default 'Müşteri';
alter table public.satislar add column if not exists cari_ad text not null default '';
alter table public.satislar add column if not exists urunler jsonb not null default '[]'::jsonb;
alter table public.teklifler add column if not exists cari_ad text not null default '';
alter table public.teklifler add column if not exists urunler jsonb not null default '[]'::jsonb;
alter table public.alimlar add column if not exists cari_ad text not null default '';
alter table public.alimlar add column if not exists urunler jsonb not null default '[]'::jsonb;
alter table public.alimlar add column if not exists ara_toplam numeric(14,2) not null default 0;
alter table public.alimlar add column if not exists iskonto_toplam numeric(14,2) not null default 0;
alter table public.alimlar add column if not exists kdv_oran numeric(6,2) not null default 0;
alter table public.alimlar add column if not exists kdv_tutar numeric(14,2) not null default 0;
alter table public.alimlar add column if not exists alinan_nakit numeric(14,2) not null default 0;
alter table public.alimlar add column if not exists silindi boolean;
alter table public.tahsilatlar add column if not exists cari_ad text not null default '';
alter table public.tahsilatlar add column if not exists is_borc boolean not null default false;
alter table public.tahsilatlar add column if not exists banka_adi text not null default '';
alter table public.tahsilatlar add column if not exists hesap_no text not null default '';
alter table public.tahsilatlar add column if not exists referans_no text not null default '';
alter table public.tahsilatlar add column if not exists kart_son_dort text not null default '';
alter table public.tahsilatlar add column if not exists taksit_sayisi integer not null default 0;
alter table public.tahsilatlar add column if not exists komisyon_oran numeric(14,2) not null default 0;
alter table public.tahsilatlar add column if not exists ref_id text;
alter table public.tahsilatlar add column if not exists silindi boolean;
alter table public.cek_senetler add column if not exists cari_ad text;
alter table public.cek_senetler add column if not exists is_alacak boolean;
alter table public.cek_senetler add column if not exists sube_adi text;
alter table public.cek_senetler add column if not exists hesap_no text;
alter table public.cek_senetler add column if not exists tahsil_tarihi timestamptz;

-- Eski verilerde bulunan grup ve cari isimlerini uygulama filtresi için doldur.
update public.cariler c
set grup_adi = coalesce(g.ad, '')
from public.cari_gruplari g
where c.grup_id = g.id and coalesce(c.grup_adi, '') = '';

-- RLS: uygulama için kategori tablosu.
alter table public.urun_gruplari enable row level security;
drop policy if exists "authenticated users can manage urun gruplari" on public.urun_gruplari;
create policy "authenticated users can manage urun gruplari" on public.urun_gruplari for all to authenticated using (true) with check (true);
