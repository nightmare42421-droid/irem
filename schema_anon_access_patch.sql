-- Bu uygulama şu anda kullanıcı girişi kullanmadığı için publishable key ile anon erişim sağlar.
-- Üretimde kullanıcı girişi eklendiğinde bu politikalar authenticated kapsamına daraltılmalıdır.
do $$
declare
  t text;
begin
  foreach t in array array['cariler','stoklar','satislar','satis_detay','alimlar','alim_detay','tahsilatlar','cek_senetler','teklifler','teklif_detay','cari_gruplari','urun_gruplari','stok_transferleri']
  loop
    execute format('drop policy if exists "anon read write %s" on public.%I', t, t);
    execute format('create policy "anon read write %s" on public.%I for all to anon using (true) with check (true)', t, t);
  end loop;
end $$;
