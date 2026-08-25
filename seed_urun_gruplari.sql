begin;
insert into public.urun_gruplari (id, ad, yil) values('5cab878e-6e8c-4228-b4c9-4b98222e4493', 'DEPO REKORU', 2026),
('3512b90c-576b-4c55-a42d-934949decb3d', 'TORK KELEPÇE', 2026),
('7fdf736b-fbde-49b0-b45b-f257575da9f0', 'PVC VANA', 2026),
('1e8b3ed9-2a53-4755-a3bb-1986075ea799', 'ERBİ KELEPÇE', 2026),
('dd3e3fc9-97fc-48cf-879a-d75314607d17', 'DAMLAMA', 2026),
('7a812287-c6bb-4407-aa4c-ee2ff4238d58', 'SULAMA MALZEMELERİ', 2026),
('46ad2a6b-f63c-4918-b772-e31865dfd75f', 'GENEL', 2026),
('bd85e816-d4ee-4112-8f02-8322c6dc6b5b', 'İREM İMALAT', 2026),
('3ee8b449-a6fc-4662-a6a2-1920d9a5923e', 'İDEAL KELEPÇE', 2026)
on conflict (ad, yil) do nothing;
commit;
