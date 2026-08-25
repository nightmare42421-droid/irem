-- Cari bakiye ve rapor bütünlüğü düzeltmesi
-- Supabase SQL Editor'da bir kez çalıştırılmalıdır.

create or replace function public.rebuild_cari_bakiye(p_cari_id uuid, p_yil integer)
returns void language plpgsql as $$
begin
  update public.cariler c
     set bakiye = coalesce((
       select sum(
         (case when t.islem_turu in ('TAHSİLAT', 'TAHSILAT', 'ALACAK') then -t.tutar else t.tutar end) -
         (case when t.odeme_turu ~ '^[0-9]+(\.[0-9]+)?$' then cast(t.odeme_turu as numeric) else 0 end)
       )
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
         sum(
           (case when t.islem_turu in ('TAHSİLAT', 'TAHSILAT', 'ALACAK') then -t.tutar else t.tutar end) -
           (case when t.odeme_turu ~ '^[0-9]+(\.[0-9]+)?$' then cast(t.odeme_turu as numeric) else 0 end)
         ) as bakiye
  from public.tahsilatlar t
  where coalesce(t.silindi, false) = false
  group by t.cari_id, t.yil
) h on h.cari_id = c.id and h.yil = c.yil;

grant execute on function public.rebuild_cari_bakiye(uuid, integer) to anon, authenticated;
