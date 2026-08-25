-- Takip Projesi - Supabase PostgreSQL şeması
-- Bu dosya Supabase SQL Editor'e tek parça olarak uygulanabilir.
-- Tüm iş tablolarında mali yıl kapsamı vardır. Varsayılan yıl uygulama tarafından gönderilmelidir.

create extension if not exists pgcrypto;

create or replace function public.set_updated_at()
returns trigger
language plpgsql
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

create table if not exists public.cari_gruplari (
  id uuid primary key default gen_random_uuid(),
  ad text not null,
  yil integer not null default 2026,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (ad, yil)
);

create table if not exists public.cariler (
  id uuid primary key default gen_random_uuid(),
  ad text not null,
  telefon text not null default '',
  adres text not null default '',
  bakiye numeric(14,2) not null default 0,
  grup_id uuid references public.cari_gruplari(id) on delete set null,
  yil integer not null default 2026,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.stoklar (
  id uuid primary key default gen_random_uuid(),
  urun_adi text not null,
  urun_grubu text not null default '',
  miktar numeric(14,3) not null default 0,
  merkez_miktar numeric(14,3) not null default 0,
  arac_miktar numeric(14,3) not null default 0,
  name text not null default '',
  category text not null default '',
  center_stock numeric(14,3) not null default 0,
  vehicle_stock numeric(14,3) not null default 0,
  alis_fiyati numeric(14,2) not null default 0,
  satis_fiyati numeric(14,2) not null default 0,
  birim text not null default 'ADET',
  favori boolean not null default false,
  yil integer not null default 2026,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.satislar (
  id uuid primary key default gen_random_uuid(),
  cari_id uuid references public.cariler(id) on delete set null,
  toplam_tutar numeric(14,2) not null default 0,
  ara_toplam numeric(14,2) not null default 0,
  iskonto_toplam numeric(14,2) not null default 0,
  kdv_oran numeric(6,2) not null default 0,
  kdv_tutar numeric(14,2) not null default 0,
  odeme_turu text not null default 'ACIK_HESAP',
  alinan_nakit numeric(14,2) not null default 0,
  tarih timestamptz not null default now(),
  silindi boolean not null default false,
  yil integer not null default 2026,
  created_at timestamptz not null default now()
);

create table if not exists public.satis_detay (
  id uuid primary key default gen_random_uuid(),
  satis_id uuid not null references public.satislar(id) on delete cascade,
  stok_id uuid not null references public.stoklar(id) on delete restrict,
  miktar numeric(14,3) not null check (miktar > 0),
  birim_fiyat numeric(14,2) not null default 0,
  iskonto_oran numeric(6,2) not null default 0,
  iskonto_tutar numeric(14,2) not null default 0,
  satir_toplam numeric(14,2) not null default 0,
  yil integer not null
);

create table if not exists public.tahsilatlar (
  id uuid primary key default gen_random_uuid(),
  cari_id uuid references public.cariler(id) on delete set null,
  tutar numeric(14,2) not null check (tutar >= 0),
  islem_turu text not null default 'TAHSILAT',
  odeme_turu text not null default 'NAKIT',
  aciklama text not null default '',
  tarih timestamptz not null default now(),
  yil integer not null default 2026,
  created_at timestamptz not null default now()
);

create table if not exists public.alimlar (
  id uuid primary key default gen_random_uuid(),
  cari_id uuid references public.cariler(id) on delete set null,
  toplam_tutar numeric(14,2) not null default 0,
  odeme_turu text not null default 'ACIK_HESAP',
  tarih timestamptz not null default now(),
  yil integer not null
);

create table if not exists public.alim_detay (
  id uuid primary key default gen_random_uuid(),
  alim_id uuid not null references public.alimlar(id) on delete cascade,
  stok_id uuid not null references public.stoklar(id) on delete restrict,
  miktar numeric(14,3) not null check (miktar > 0),
  birim_fiyat numeric(14,2) not null default 0,
  yil integer not null
);

create table if not exists public.teklifler (
  id uuid primary key default gen_random_uuid(),
  cari_id uuid references public.cariler(id) on delete set null,
  teklif_tipi text not null default 'SATIS',
  durum text not null default 'BEKLEMEDE',
  ara_toplam numeric(14,2) not null default 0,
  iskonto_toplam numeric(14,2) not null default 0,
  kdv_oran numeric(6,2) not null default 0,
  kdv_tutar numeric(14,2) not null default 0,
  genel_toplam numeric(14,2) not null default 0,
  notlar text not null default '',
  tarih timestamptz not null default now(),
  gecerlilik_tarih timestamptz,
  yil integer not null
);

create table if not exists public.teklif_detay (
  id uuid primary key default gen_random_uuid(),
  teklif_id uuid not null references public.teklifler(id) on delete cascade,
  stok_id uuid references public.stoklar(id) on delete set null,
  urun_ad text not null default '',
  miktar numeric(14,3) not null default 0,
  birim_fiyat numeric(14,2) not null default 0,
  iskonto_oran numeric(6,2) not null default 0,
  iskonto_tutar numeric(14,2) not null default 0,
  satir_toplam numeric(14,2) not null default 0,
  yil integer not null
);

create table if not exists public.cek_senetler (
  id uuid primary key default gen_random_uuid(),
  cari_id uuid references public.cariler(id) on delete set null,
  tur text not null default 'CEK',
  tutar numeric(14,2) not null default 0,
  vade_tarihi date,
  durum text not null default 'BEKLEMEDE',
  banka_adi text not null default '',
  seri_no text not null default '',
  aciklama text not null default '',
  tarih timestamptz not null default now(),
  yil integer not null
);

create table if not exists public.stok_transferleri (
  id uuid primary key default gen_random_uuid(),
  stok_id uuid not null references public.stoklar(id) on delete restrict,
  miktar numeric(14,3) not null check (miktar > 0),
  kaynak text not null,
  hedef text not null,
  tarih timestamptz not null default now(),
  yil integer not null
);

create index if not exists idx_cariler_yil on public.cariler(yil);
create index if not exists idx_stoklar_yil on public.stoklar(yil);
create index if not exists idx_satislar_yil_tarih on public.satislar(yil, tarih desc);
create index if not exists idx_satis_detay_satis on public.satis_detay(satis_id);
create index if not exists idx_tahsilatlar_yil_tarih on public.tahsilatlar(yil, tarih desc);

-- Satış satırı eklendiğinde stok azalır; satır silindiğinde stok geri yüklenir.
create or replace function public.apply_satis_detay_stock()
returns trigger
language plpgsql
as $$
begin
  if tg_op = 'INSERT' then
    update public.stoklar
       set miktar = miktar - new.miktar,
           merkez_miktar = merkez_miktar - new.miktar,
           updated_at = now()
     where id = new.stok_id and yil = new.yil;
    if not found then raise exception 'Stok bulunamadı veya yıl uyuşmuyor: % / %', new.stok_id, new.yil; end if;
    return new;
  elsif tg_op = 'DELETE' then
    update public.stoklar
       set miktar = miktar + old.miktar,
           merkez_miktar = merkez_miktar + old.miktar,
           updated_at = now()
     where id = old.stok_id and yil = old.yil;
    return old;
  elsif tg_op = 'UPDATE' then
    if old.stok_id <> new.stok_id or old.yil <> new.yil then
      update public.stoklar set miktar = miktar + old.miktar, merkez_miktar = merkez_miktar + old.miktar, updated_at = now() where id = old.stok_id and yil = old.yil;
      update public.stoklar set miktar = miktar - new.miktar, merkez_miktar = merkez_miktar - new.miktar, updated_at = now() where id = new.stok_id and yil = new.yil;
    else
      update public.stoklar set miktar = miktar + old.miktar - new.miktar, merkez_miktar = merkez_miktar + old.miktar - new.miktar, updated_at = now() where id = new.stok_id and yil = new.yil;
    end if;
    return new;
  end if;
end;
$$;

drop trigger if exists trg_satis_detay_stock on public.satis_detay;
create trigger trg_satis_detay_stock
after insert or update or delete on public.satis_detay
for each row execute function public.apply_satis_detay_stock();

create or replace function public.rebuild_cari_bakiye(p_cari_id uuid, p_yil integer)
returns void language plpgsql as $$
begin
  update public.cariler c
     set bakiye = coalesce((
       select sum(case when t.islem_turu in ('TAHSİLAT', 'TAHSILAT', 'ALACAK') then -t.tutar else t.tutar end)
       from public.tahsilatlar t
       where t.cari_id = p_cari_id and t.yil = p_yil and coalesce(t.silindi, false) = false
     ), 0)
   where c.id = p_cari_id and c.yil = p_yil;
end; $$;

create or replace view public.v_cari_bakiyeler as
select c.id, c.ad, c.telefon, c.adres, c.yil,
       coalesce(h.bakiye, 0) as bakiye
from public.cariler c
left join (
  select t.cari_id, t.yil,
         sum(case when t.islem_turu in ('TAHSİLAT', 'TAHSILAT', 'ALACAK') then -t.tutar else t.tutar end) as bakiye
  from public.tahsilatlar t
  where coalesce(t.silindi, false) = false
  group by t.cari_id, t.yil
) h on h.cari_id = c.id and h.yil = c.yil;

create or replace view public.v_yil_raporu as
select yil, count(*) as satis_sayisi, coalesce(sum(toplam_tutar),0) as ciro, coalesce(sum(alinan_nakit),0) as nakit
from public.satislar where not silindi group by yil;

create or replace function public.get_dashboard_summary(p_yil integer)
returns jsonb language sql stable as $$
select jsonb_build_object(
  'yil', p_yil,
  'stok_sayisi', (select count(*) from public.stoklar where yil=p_yil),
  'cari_sayisi', (select count(*) from public.cariler where yil=p_yil),
  'satis_sayisi', (select count(*) from public.satislar where yil=p_yil and not silindi),
  'ciro', (select coalesce(sum(toplam_tutar),0) from public.satislar where yil=p_yil and not silindi),
  'tahsilat', (select coalesce(sum(tutar),0) from public.tahsilatlar where yil=p_yil and islem_turu='TAHSILAT')
);
$$;

-- Uygulama istemcisi yalnızca gerekli tabloları görebilsin; üretimde RLS politikaları
-- Supabase Auth kullanıcı modeliyle ayrıca daraltılmalıdır.
alter table public.cariler enable row level security;
alter table public.stoklar enable row level security;
alter table public.satislar enable row level security;
alter table public.satis_detay enable row level security;
alter table public.tahsilatlar enable row level security;

drop policy if exists "authenticated users can manage cariler" on public.cariler;
drop policy if exists "authenticated users can manage stoklar" on public.stoklar;
drop policy if exists "authenticated users can manage satislar" on public.satislar;
drop policy if exists "authenticated users can manage satis detay" on public.satis_detay;
drop policy if exists "authenticated users can manage tahsilatlar" on public.tahsilatlar;

create policy "authenticated users can manage cariler" on public.cariler for all to authenticated using (true) with check (true);
create policy "authenticated users can manage stoklar" on public.stoklar for all to authenticated using (true) with check (true);
create policy "authenticated users can manage satislar" on public.satislar for all to authenticated using (true) with check (true);
create policy "authenticated users can manage satis detay" on public.satis_detay for all to authenticated using (true) with check (true);
create policy "authenticated users can manage tahsilatlar" on public.tahsilatlar for all to authenticated using (true) with check (true);


-- Android uygulaması için canonical yardımcı alanlar ve ürün grupları
create table if not exists public.urun_gruplari (
  id uuid primary key default gen_random_uuid(),
  ad text not null,
  yil integer not null default 2026,
  created_at timestamptz not null default now(),
  unique (ad, yil)
);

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

update public.cariler c
set grup_adi = coalesce(g.ad, '')
from public.cari_gruplari g
where c.grup_id = g.id and coalesce(c.grup_adi, '') = '';

-- Uygulama giriş ekranı kullanmadığı için publishable key ile çalışan anon politikaları.
-- Auth eklendiğinde bu politikalar authenticated kapsamına daraltılmalıdır.
do $$
declare t text;
begin
  foreach t in array array['cariler','stoklar','satislar','satis_detay','alimlar','alim_detay','tahsilatlar','cek_senetler','teklifler','teklif_detay','cari_gruplari','urun_gruplari','stok_transferleri']
  loop
    execute format('drop policy if exists "anon read write %s" on public.%I', t, t);
    execute format('create policy "anon read write %s" on public.%I for all to anon using (true) with check (true)', t, t);
  end loop;
end $$;


-- Mali yıl devirleri: 2026 bakiyesi 2027'ye yalnızca kullanıcı açıkça çalıştırırsa aktarılır.
create table if not exists public.cari_devirleri (
  id uuid primary key default gen_random_uuid(),
  kaynak_cari_id uuid not null references public.cariler(id) on delete restrict,
  hedef_cari_id uuid not null references public.cariler(id) on delete restrict,
  kaynak_yil integer not null,
  hedef_yil integer not null,
  kaynak_bakiye numeric(14,2) not null default 0,
  created_at timestamptz not null default now(),
  unique (kaynak_cari_id, kaynak_yil, hedef_yil)
);

create table if not exists public.stok_devirleri (
  id uuid primary key default gen_random_uuid(),
  kaynak_stok_id uuid not null references public.stoklar(id) on delete restrict,
  hedef_stok_id uuid not null references public.stoklar(id) on delete restrict,
  kaynak_yil integer not null,
  hedef_yil integer not null,
  created_at timestamptz not null default now(),
  unique (kaynak_stok_id, kaynak_yil, hedef_yil)
);

create or replace function public.devret_yil(p_kaynak_yil integer, p_hedef_yil integer)
returns jsonb language plpgsql security definer set search_path = public
as $$
declare c record; s record; hedef_cari uuid; hedef_stok uuid; cari_sayisi integer := 0; stok_sayisi integer := 0;
begin
  if p_kaynak_yil = p_hedef_yil then raise exception 'Kaynak ve hedef mali yıl aynı olamaz'; end if;
  if p_kaynak_yil < 2000 or p_kaynak_yil > 2100 or p_hedef_yil < 2000 or p_hedef_yil > 2100 then raise exception 'Geçersiz mali yıl'; end if;
  for c in select * from public.cariler where yil = p_kaynak_yil order by id loop
    hedef_cari := null;
    select hedef_cari_id into hedef_cari from public.cari_devirleri where kaynak_cari_id = c.id and kaynak_yil = p_kaynak_yil and hedef_yil = p_hedef_yil;
    if hedef_cari is null then
      insert into public.cariler (ad, telefon, adres, bakiye, grup_id, grup_adi, tip, yil)
      values (coalesce(c.ad, ''), coalesce(c.telefon, ''), coalesce(c.adres, ''), coalesce(c.bakiye, 0), c.grup_id, coalesce(c.grup_adi, ''), coalesce(c.tip, 'Müşteri'), p_hedef_yil)
      returning id into hedef_cari;
      insert into public.cari_devirleri (kaynak_cari_id, hedef_cari_id, kaynak_yil, hedef_yil, kaynak_bakiye)
      values (c.id, hedef_cari, p_kaynak_yil, p_hedef_yil, coalesce(c.bakiye, 0));
      cari_sayisi := cari_sayisi + 1;
    end if;
  end loop;
  for s in select * from public.stoklar where yil = p_kaynak_yil order by id loop
    hedef_stok := null;
    select hedef_stok_id into hedef_stok from public.stok_devirleri where kaynak_stok_id = s.id and kaynak_yil = p_kaynak_yil and hedef_yil = p_hedef_yil;
    if hedef_stok is null then
      insert into public.stoklar (urun_adi, urun_grubu, miktar, merkez_miktar, arac_miktar, name, category, center_stock, vehicle_stock, alis_fiyati, satis_fiyati, birim, favori, yil)
      values (coalesce(s.urun_adi, s.name, ''), coalesce(s.urun_grubu, s.category, ''), coalesce(s.miktar, 0), coalesce(s.merkez_miktar, s.center_stock, 0), coalesce(s.arac_miktar, s.vehicle_stock, 0), coalesce(s.name, s.urun_adi, ''), coalesce(s.category, s.urun_grubu, ''), coalesce(s.center_stock, s.merkez_miktar, 0), coalesce(s.vehicle_stock, s.arac_miktar, 0), coalesce(s.alis_fiyati, 0), coalesce(s.satis_fiyati, 0), coalesce(s.birim, 'ADET'), coalesce(s.favori, false), p_hedef_yil)
      returning id into hedef_stok;
      insert into public.stok_devirleri (kaynak_stok_id, hedef_stok_id, kaynak_yil, hedef_yil) values (s.id, hedef_stok, p_kaynak_yil, p_hedef_yil);
      stok_sayisi := stok_sayisi + 1;
    end if;
  end loop;
  return jsonb_build_object('kaynak_yil', p_kaynak_yil, 'hedef_yil', p_hedef_yil, 'cari_sayisi', cari_sayisi, 'stok_sayisi', stok_sayisi, 'tekrar_calistirildi', (cari_sayisi = 0 and stok_sayisi = 0));
end;
$$;
grant execute on function public.devret_yil(integer, integer) to anon, authenticated;
alter table public.cari_devirleri enable row level security;
alter table public.stok_devirleri enable row level security;
drop policy if exists "anon read write cari devirleri" on public.cari_devirleri;
drop policy if exists "anon read write stok devirleri" on public.stok_devirleri;
create policy "anon read write cari devirleri" on public.cari_devirleri for all to anon using (true) with check (true);
create policy "anon read write stok devirleri" on public.stok_devirleri for all to anon using (true) with check (true);
