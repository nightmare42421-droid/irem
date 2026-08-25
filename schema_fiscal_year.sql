-- Mali yıl ve devir bakiyesi desteği
-- Aynı kaynak/hedef yıl çifti ikinci kez çalıştırılırsa mevcut devir tekrar üretilmez.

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
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  c record;
  s record;
  hedef_cari uuid;
  hedef_stok uuid;
  cari_sayisi integer := 0;
  stok_sayisi integer := 0;
begin
  if p_kaynak_yil = p_hedef_yil then
    raise exception 'Kaynak ve hedef mali yıl aynı olamaz';
  end if;
  if p_kaynak_yil < 2000 or p_kaynak_yil > 2100 or p_hedef_yil < 2000 or p_hedef_yil > 2100 then
    raise exception 'Geçersiz mali yıl';
  end if;

  for c in select * from public.cariler where yil = p_kaynak_yil order by id loop
    hedef_cari := null;
    select hedef_cari_id into hedef_cari
      from public.cari_devirleri
     where kaynak_cari_id = c.id and kaynak_yil = p_kaynak_yil and hedef_yil = p_hedef_yil;

    if hedef_cari is null then
      insert into public.cariler
        (ad, telefon, adres, bakiye, grup_id, grup_adi, tip, yil)
      values
        (coalesce(c.ad, ''), coalesce(c.telefon, ''), coalesce(c.adres, ''), coalesce(c.bakiye, 0),
         c.grup_id, coalesce(c.grup_adi, ''), coalesce(c.tip, 'Müşteri'), p_hedef_yil)
      returning id into hedef_cari;

      insert into public.cari_devirleri
        (kaynak_cari_id, hedef_cari_id, kaynak_yil, hedef_yil, kaynak_bakiye)
      values
        (c.id, hedef_cari, p_kaynak_yil, p_hedef_yil, coalesce(c.bakiye, 0));
      cari_sayisi := cari_sayisi + 1;
    end if;
  end loop;

  for s in select * from public.stoklar where yil = p_kaynak_yil order by id loop
    hedef_stok := null;
    select hedef_stok_id into hedef_stok
      from public.stok_devirleri
     where kaynak_stok_id = s.id and kaynak_yil = p_kaynak_yil and hedef_yil = p_hedef_yil;

    if hedef_stok is null then
      insert into public.stoklar
        (urun_adi, urun_grubu, miktar, merkez_miktar, arac_miktar, name, category,
         center_stock, vehicle_stock, alis_fiyati, satis_fiyati, birim, favori, yil)
      values
        (coalesce(s.urun_adi, s.name, ''), coalesce(s.urun_grubu, s.category, ''), coalesce(s.miktar, 0),
         coalesce(s.merkez_miktar, s.center_stock, 0), coalesce(s.arac_miktar, s.vehicle_stock, 0),
         coalesce(s.name, s.urun_adi, ''), coalesce(s.category, s.urun_grubu, ''),
         coalesce(s.center_stock, s.merkez_miktar, 0), coalesce(s.vehicle_stock, s.arac_miktar, 0),
         coalesce(s.alis_fiyati, 0), coalesce(s.satis_fiyati, 0), coalesce(s.birim, 'ADET'),
         coalesce(s.favori, false), p_hedef_yil)
      returning id into hedef_stok;

      insert into public.stok_devirleri
        (kaynak_stok_id, hedef_stok_id, kaynak_yil, hedef_yil)
      values
        (s.id, hedef_stok, p_kaynak_yil, p_hedef_yil);
      stok_sayisi := stok_sayisi + 1;
    end if;
  end loop;

  return jsonb_build_object(
    'kaynak_yil', p_kaynak_yil,
    'hedef_yil', p_hedef_yil,
    'cari_sayisi', cari_sayisi,
    'stok_sayisi', stok_sayisi,
    'tekrar_calistirildi', (cari_sayisi = 0 and stok_sayisi = 0)
  );
end;
$$;

grant execute on function public.devret_yil(integer, integer) to anon, authenticated;

alter table public.cari_devirleri enable row level security;
alter table public.stok_devirleri enable row level security;
drop policy if exists "anon read write cari devirleri" on public.cari_devirleri;
drop policy if exists "anon read write stok devirleri" on public.stok_devirleri;
create policy "anon read write cari devirleri" on public.cari_devirleri for all to anon using (true) with check (true);
create policy "anon read write stok devirleri" on public.stok_devirleri for all to anon using (true) with check (true);
