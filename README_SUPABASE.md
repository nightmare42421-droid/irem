# Takip Projesi — Supabase sürümü

Bu sürüm, mevcut Android ekran akışlarını ve görsel kaynaklarını koruyarak veri erişimini Supabase PostgreSQL’e taşır. Firebase, Google Services ve çift yazma bağımlılıkları projeden çıkarılmıştır. Veri erişimi `SupabaseClientProvider`, `SupabaseRepository` ve `SupabaseDataStore` üzerinden yürütülür.

## Kurulum sırası

Önce `supabase_schema.sql` dosyasının tamamını Supabase Dashboard içindeki **SQL Editor** bölümünde çalıştırın. Betik; yıl tabanlı tabloları, stok hareket trigger’larını, rapor view/RPC yapılarını ve temel RLS politikalarını oluşturur. Ardından `SupabaseClient.kt` içindeki Supabase URL ve publishable/anon anahtarını kendi projenizin bilgileriyle kontrol edin.

Android Studio’da projeyi açıp Gradle senkronizasyonunu tamamladıktan sonra `app:assembleDebug` göreviyle debug APK oluşturabilirsiniz. Hazır doğrulanmış APK `app/build/outputs/apk/debug/app-debug.apk` konumundadır.

## Veri davranışı

Satış fişi ve satış detayları PostgreSQL’e yazıldığında `trg_satis_detay_stock` trigger’ı stok miktarını otomatik azaltır. Satış detayının silinmesi veya satışın iptali sırasında ilgili miktar otomatik olarak stoğa iade edilir. Android tarafında geçmiş satırların tamamını çekerek stok veya ciro hesaplayan bir işlem bulunmaması hedeflenmiştir; dashboard için `get_dashboard_summary(p_yil)` RPC’si ve raporlar için `v_yil_raporu` view’ı kullanılabilir.

> Uygulama verilerinin izolasyonu `yil` alanı üzerinden yapılır. Yeni mali yıl için istemci tarafındaki aktif yıl değerini güncelleyin; şemadaki varsayılan değer 2026’dır.

## Korunan yetenekler

XML ekranları, ekran akışları, PDF üretimi için Android `PdfDocument`/Canvas kullanımı ve mevcut yazdırma/çevre birimi kaynakları korunmuştur. Tasarım kaynaklarında yeniden tasarım yapılmamıştır.

## Derleme doğrulaması

JDK 17, Android SDK 34 ve Gradle 8.4 ile `assembleDebug` başarıyla tamamlanmıştır. Derleme çıktısı: `app/build/outputs/apk/debug/app-debug.apk`.


## Güncel uygulama bağlantısı

Bu teslim sürümü `https://jhcjgerkymmxlgmfwbis.supabase.co` projesine bağlanır. Uygulama kaynaklarında eski `products`, `categories` ve `cari_hareketler` çağrıları kaldırılmış; bunların karşılıkları sırasıyla `stoklar`, `urun_gruplari` ve `tahsilatlar` olarak düzenlenmiştir. Cari, stok, satış, alım, teklif ve çek/senet modelleri PostgreSQL’in snake_case kolonlarıyla uyumludur; PostgreSQL `timestamptz` ve `numeric` değerleri için Android serializer’ları eklenmiştir.

Uygulama şu an oturum açma ekranı olmadan publishable key ile çalıştığı için `schema_anon_access_patch.sql` içinde gerekli anon okuma/yazma politikaları bulunmaktadır. Bu yapı tek kullanıcılı veya güvenilir ağ içi kullanım için işlevseldir; uygulama dağıtıma açılacaksa Supabase Auth eklenmeli ve anon yazma politikaları kaldırılarak yalnızca `authenticated` kapsamı kullanılmalıdır.

Güncellenmiş yardımcı şema dosyaları `schema_app_compat_patch.sql` ve `schema_anon_access_patch.sql`, kategori seed dosyası ise `seed_urun_gruplari.sql` olarak repository’ye eklenmiştir.


## Mali yıl ve devir kullanımı

Ana menüdeki **Aktif Mali Yıl** seçicisi uygulamanın yıl kapsamını belirler. Cari, stok, satış, alım, tahsilat, çek/senet, teklif ve stok transferi kayıtları seçili `yil` değeriyle okunur ve yazılır; cari grupları ile ürün grupları ise ortak tanım listesi olarak tutulur. Böylece 2026 kayıtları aktif yıl 2027 seçildiğinde listelenmez.

Bir yılın açılışını oluşturmak için Raporlar ekranındaki **Yıl sonu devri** bölümünden hedef yılı seçip **DEVRET** düğmesine basın. `devret_yil(kaynak_yil, hedef_yil)` RPC’si cari bakiyelerini ve stok miktarlarını hedef yılın yeni kayıtlarına kopyalar, işlemi `cari_devirleri` ve `stok_devirleri` tablolarına kaydeder ve aynı kaynak/hedef çifti tekrar çalıştırılırsa kayıtları çoğaltmaz. Devir işlemi otomatik değildir; yanlışlıkla 2026 bakiyesinin 2027’ye geçmesi bu nedenle engellenmiştir.
